# 컨벤션

인프라 환경의 결정 사항을 관리한다.

- 공통 규칙: [backend/AGENTS.md](../AGENTS.md), [backend/CONVENTIONS.md](../CONVENTIONS.md)
- 인프라 전용 규칙: [backend/infra/AGENTS.md](AGENTS.md), [backend/infra/CONVENTIONS.md](CONVENTIONS.md)
- 실제 인프라 코드: `backend/infra/` 하위

## [infra] 디렉터리 관리

| 경로 | 용도 |
| --- | --- |
| `backend/infra/opentofu/` | OpenTofu 코드 |
| `backend/infra/opentofu/common` | 운영/개발 공통 |
| `backend/infra/opentofu/environments` | DEV(dev 브랜치)/PROD(main 브랜치) 환경별 AWS 리소스 |
| `backend/infra/k3s/` | Kubernetes 설정 |
| `backend/infra/scripts/` | 인프라 스크립트 |
| `backend/infra/nginx/` | NAT/Nginx EC2 설치·설정 자동화 스크립트와 템플릿 |
| `backend/.github/workflows/` | GitHub Actions |

## [infra] OpenTofu

- HCL 표준 문법과 `tofu fmt` 포맷 준수
- 변수에 `type`, `description`을 명시하고 환경별 설정값은 변수로 관리
- 반복되는 값은 `variables` 또는 `locals`로 관리
- State, Plan 및 민감정보 파일은 Git에서 제외
- Common과 environments Root Module은 Local Backend를 사용하고 S3 Remote Backend를 구성하지 않음
- `dev` 브랜치는 기존 DEV 전용 설정, `main` 브랜치는 PROD 전용 설정을 관리
- Common State와 환경 Workspace State를 분리하고 환경 모듈은 Common State를 읽기 전용으로 참조
- Local State는 저장소 밖의 안전한 위치에 별도 백업
- `.terraform.lock.hcl` 및 민감정보가 없는 Example 변수 파일은 Git으로 추적
- GitHub Actions에서 OpenTofu를 자동 실행하지 않음

## [infra] Workspace 및 환경 분리

- `infra/opentofu/common`은 공용 VPC, Internet Gateway, SNS, Budget, GitHub OIDC 및 공용 접근 구성을 관리
- `infra/opentofu/environments`는 현재 checkout의 환경 전용 리소스만 관리하며 Common 리소스를 중복 생성하지 않음
- 환경 모듈은 `terraform_remote_state.common`으로 `../common/terraform.tfstate`의 Output을 읽음. Common 리소스의 소유권은 Common State에 둠
- `dev`와 `prod` Workspace는 서로 다른 Local State를 사용하고, 환경 적용 전에 Workspace와 tfvars를 함께 확인
- PROD Root Module은 `local.environment = "prod"`와 Workspace Guard를 유지하며 `prod` 이외 Workspace의 Plan/Apply를 허용하지 않음
- `default` Workspace를 환경 배포에 사용하지 않음
- 예상 State 위치:

  | Root Module / Workspace | Local State |
  | --- | --- |
  | Common / `default` | `infra/opentofu/common/terraform.tfstate` |
  | environments / `dev` | `infra/opentofu/environments/terraform.tfstate.d/dev/terraform.tfstate` |
  | environments / `prod` | `infra/opentofu/environments/terraform.tfstate.d/prod/terraform.tfstate` |

- 환경 적용은 해당 Root Module 디렉터리에서 수행하고 `tofu workspace show`, `-var-file`, AWS 계정·리전을 확인
- 실제 `dev.tfvars`, `prod.tfvars`, State 및 Plan은 로컬 전용으로 관리하고 Git에 추가하지 않음. 실제 tfvars를 Example 파일로 복사하지 않음
- Workspace 변경, State 이동·복사·Import·수정은 별도 승인과 백업 없이 수행하지 않음

## [infra] 인증 및 State 관리

- 개발 환경은 로컬 AWS CLI SSO 인증으로 OpenTofu 실행
- AWS Provider는 AWS CLI 인증 체인을 사용하며 Profile, Access Key 및 인증정보를 코드에 하드코딩하지 않음
- 개발과 운영은 각각 `dev`, `prod` Local Workspace를 사용해 State를 분리
- State·Plan은 민감정보를 포함할 수 있으므로 Git에 커밋하지 않고 안전하게 백업

## [infra] DNS

- 개발 및 운영 DNS는 Cloudflare 콘솔에서 직접 관리
- DNS Record와 Proxy 설정은 콘솔에서 관리하며 OpenTofu에 선언하지 않음

## [infra] AWS

- AWS 서울 리전(`ap-northeast-2`) 사용 및 개발·운영 환경 분리
- EC2, ECR, MySQL RDS 등 AWS 리소스는 OpenTofu로 관리
- IAM 최소 권한 원칙 준수, Security Group은 필요한 통신만 허용
- 불필요한 Public Access를 제한하고 민감정보는 Parameter Store 등 승인된 저장소에서 관리
- 초기 인프라는 비용 효율적인 최소 구성으로 시작하고 필요에 따라 확장
- PROD는 기존 Common VPC, Internet Gateway을 참조하고 DEV 네트워크·보안 그룹·State를 재사용하거나 수정하지 않음
- PROD Subnet, Route Table, Association, Security Group, NAT EC2 및 EIP는 PROD 환경 전용으로 선언
- PROD Public Route는 Common IGW로, Private 기본 경로는 PROD NAT Instance ENI로 연결. DB Subnet Route Table에는 인터넷 기본 경로를 두지 않음
- PROD RDS는 MySQL Single-AZ, 비공개 접근, DB Subnet Group과 PROD k3s Security Group을 사용
- RDS 저장 데이터 암호화는 `storage_encrypted = true`로 최초 생성부터 활성화하고 AWS 관리형 RDS KMS Key를 사용
- Master Password는 RDS 관리형 Secrets Manager로 관리. 애플리케이션 DB 자격 증명은 `/swypvs/prod/rds/` Parameter Store 경로에 별도 등록하고 코드·tfvars·State·Output에 실제 비밀번호를 저장하지 않음
- 현재 초기 구축 코드의 RDS `deletion_protection`은 테스트 Destroy를 위해 `false`, `skip_final_snapshot`은 `true`임. 출시 전 삭제 보호를 활성화하고, Destroy는 데이터와 백업이 제거될 수 있음을 별도 확인
- PROD Log Group은 애플리케이션별 Backend/Frontend와 RDS Error Log를 사용하며 보관 기간은 14일
- PROD CloudWatch Alarm은 `enable_cloudwatch_alarms`로 제어. 초기 구축·테스트에서는 `false`, 출시 운영 준비 시 재활성화 여부를 명시적으로 검토
- `developer_cloudwatch_logs_readonly` 정책은 PROD 애플리케이션 로그 조회용 정책이며 DEV 인프라 리소스가 아님. 실제 IAM 사용자·그룹 연결은 별도 권한 검토 후 수행

## [infra] Kubernetes(k3s)

- k3s 기반으로 구성하며 운영 초기에는 Single Node, 필요에 따라 Worker Node 확장
- Kubernetes 리소스는 선언적 YAML로 관리하고 Rolling Update 기반 배포
- Health Check와 Resource Requests/Limits 고려
- 민감정보를 Manifest에 직접 작성하지 않고 Parameter Store와 External Secrets Operator(ESO)로 관리

## [infra] CI/CD 및 이미지 관리

- GitHub Actions는 애플리케이션 빌드·이미지 게시·배포에 사용하며 OpenTofu 자동 실행은 구성하지 않음
- `dev` 브랜치는 개발 환경, `main` 브랜치는 운영 환경과 연계
- DEV와 PROD는 별도 ECR Repository 및 환경별 빌드를 사용. DEV 이미지를 PROD로 승격하는 방식은 현재 정책에서 사용하지 않음
- Common의 GitHub OIDC Provider를 재사용하고 환경별 IAM Role을 분리. PROD Trust Policy는 `main` 브랜치와 승인된 Repository 식별자를 제한 조건으로 사용
- ECR Repository에는 Immutable Tag 및 Push 시 이미지 스캔을 적용
- 이미지 태그는 개발 `dev-YYYYMMDD-shortsha`, 운영 `prod-YYYYMMDD-shortsha` 형식
- ECR Lifecycle Policy는 DEV 최근 이미지 10개, PROD 최근 이미지 20개 보관
- 이미지 배포 전 Commit SHA, Image Tag, Image Digest 및 테스트 성공 여부 확인
- 배포 실패는 `kubectl apply` 실패도 포함해 기존 Deployment Revision Rollback 경로로 연결하고, Rollout 및 Health Check 성공을 확인
- Hotfix는 `backend/CONVENTIONS.md`의 브랜치 전략과 이미지 검증 정책 준수

## [infra] 로그 및 모니터링

- Fluent Bit과 CloudWatch Logs로 로그를 수집하고 CloudWatch로 모니터링 및 장애 알림
- 애플리케이션 로그와 웹 서버(Nginx) Access Log를 분리
- CloudWatch 애플리케이션 및 RDS Error Log Group은 14일 보관
- Nginx Access/Error Log는 Logrotate로 매일 회전·압축하고 14일 보관
- 로그에 인증정보와 민감정보를 노출하지 않음

## [infra] 협업

- 기능 브랜치는 `feat/{이슈번호}-infra-{작업명}`, Hotfix 브랜치는 `hotfix/{이슈번호}-infra-{작업명}` 형식
- 커밋은 `backend/CONVENTIONS.md`의 type 목록을 사용해 `type(#이슈번호): (infra) 설명` 형식
- 공통 Issue, PR, 병합 및 리뷰 규칙은 `backend/AGENTS.md`, `backend/CONVENTIONS.md`를 따름
