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
| `backend/infra/opentofu/environment` | 운영/개발 별도 지정 |
| `backend/infra/k3s/` | Kubernetes 설정 |
| `backend/infra/scripts/` | 인프라 스크립트 |
| `backend/.github/workflows/` | GitHub Actions |

## [infra] OpenTofu

- HCL 표준 문법과 `tofu fmt` 포맷 준수
- 변수에 `type`, `description`을 명시하고 환경별 설정값은 변수로 관리
- 반복되는 값은 `variables` 또는 `locals`로 관리
- State, Plan 및 민감정보 파일은 Git에서 제외
- 개발 Root Module은 Local State를 사용하고 `backend.tf` 및 S3 Remote State를 구성하지 않음
- dev와 main 브랜치는 환경별 설정 및 Local State를 분리
- Local State는 저장소 밖의 안전한 위치에 별도 백업
- `.terraform.lock.hcl` 및 민감정보가 없는 Example 변수 파일은 Git으로 추적
- GitHub Actions에서 OpenTofu를 자동 실행하지 않음

## [infra] 인증 및 State 관리

- 개발 환경은 로컬 AWS CLI SSO 인증으로 OpenTofu 실행
- AWS Provider는 AWS CLI 인증 체인을 사용하며 Profile, Access Key 및 인증정보를 코드에 하드코딩하지 않음
- 개발과 운영은 각각 `dev`, `prod` Local Workspace를 사용해 State를 분리
- State·Plan은 민감정보를 포함할 수 있으므로 Git에 커밋하지 않고 안전하게 백업

## [infra] DNS

- 개발 및 운영 DNS는 Cloudflare 콘솔에서 직접 관리
- DNS Record와 Proxy 설정은 콘솔에서 관리하며 OpenTofu에 선언하지 않음
- OpenTofu Cloudflare Provider를 사용하지 않음

## [infra] AWS

- AWS 서울 리전(`ap-northeast-2`) 사용 및 개발·운영 환경 분리
- EC2, ECR, MySQL RDS 등 AWS 리소스는 OpenTofu로 관리
- IAM 최소 권한 원칙 준수, Security Group은 필요한 통신만 허용
- 불필요한 Public Access를 제한하고 민감정보는 Parameter Store 등 승인된 저장소에서 관리
- 초기 인프라는 비용 효율적인 최소 구성으로 시작하고 필요에 따라 확장

## [infra] Kubernetes

- k3s 기반으로 구성하며 운영 초기에는 Single Node, 필요에 따라 Worker Node 확장
- Kubernetes 리소스는 선언적 YAML로 관리하고 Rolling Update 기반 배포
- Health Check와 Resource Requests/Limits 고려
- 민감정보를 Manifest에 직접 작성하지 않고 Parameter Store와 External Secrets Operator(ESO)로 관리

## [infra] CI/CD 및 이미지 관리

- GitHub Actions 사용. OpenTofu 자동 실행 및 AWS OIDC 구성은 현재 작업 범위에서 제외
- `dev` 브랜치는 개발 환경, `main` 브랜치는 운영 환경과 연계
- 개발 환경에서 검증된 이미지를 재빌드하지 않고 Digest를 유지해 운영 환경으로 승격
- 이미지 승격 도구는 Skopeo 사용, ECR에는 Immutable Tag 정책 적용
- 이미지 태그는 개발 `dev-YYYYMMDD-shortsha`, 운영 `prod-YYYYMMDD-shortsha` 형식
- ECR Lifecycle Policy는 개발 이미지 10개, 운영 이미지 20개 보관
- 승격 시 Commit SHA, Image Tag, Image Digest, 테스트 성공 여부 확인
- Hotfix는 `backend/CONVENTIONS.md`의 브랜치 전략과 이미지 검증 정책 준수

## [infra] 로그 및 모니터링

- Fluent Bit과 CloudWatch Logs로 로그를 수집하고 CloudWatch로 모니터링 및 장애 알림
- 애플리케이션 로그와 웹 서버(Nginx) Access Log를 분리
- 애플리케이션 로그는 14일, 웹 서버(Nginx) Access Log는 90일 보관
- 로그에 인증정보와 민감정보를 노출하지 않음

## [infra] 협업

- 기능 브랜치는 `feat/{이슈번호}-infra-{작업명}`, Hotfix 브랜치는 `hotfix/{이슈번호}-infra-{작업명}` 형식
- 커밋은 `backend/CONVENTIONS.md`의 type 목록을 사용해 `type(#이슈번호): (infra) 설명` 형식
- 공통 Issue, PR, 병합 및 리뷰 규칙은 `backend/AGENTS.md`, `backend/CONVENTIONS.md`를 따름
