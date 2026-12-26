# AGENTS.md

인프라 코드와 배포 환경을 관리한다.

- 공통 규칙: `backend/AGENTS.md`, `backend/CONVENTIONS.md`
- 인프라 전용 규칙: `backend/infra/AGENTS.md`, `backend/infra/CONVENTIONS.md`
- 실제 인프라 코드: `backend/infra/` 하위

## [infra] 기술 스택

AWS (서울 리전), OpenTofu, k3s, EC2, ECR, MySQL RDS, GitHub Actions, Parameter Store, External Secrets Operator, Fluent Bit, CloudWatch Logs 및 CloudWatch, Cloudflare DNS.



backend/
└── infra/
    ├── AGENTS.md
    ├── CONVENTIONS.md
    ├── opentofu/
    ├── k8s/
    └── scripts/

## [infra] 명령어

실제 작업 대상 Root Module 경로에서 실행한다.
단 dev 브랜치는 workspace가 dev, main 브랜치는 workspace가 prod, common 디렉터리는 공통이므로 workspace는 default 이다.

```bash
tofu fmt -recursive
tofu fmt -check -recursive
tofu init
# 작업 대상에 맞는 Workspace 선택 후 확인
tofu workspace show
tofu validate
tofu plan
```
최초 구축 시에만 `tofu workspace new <workspace명>`을 사용한다.
인프라 전용 변경, 즉 infra 하위 디렉터리 수정 시 Gradle `spotlessApply`, `build`를 실행하지 않는다.

## [infra] 핵심 규칙

- OpenTofu 코드는 `backend/infra/opentofu/`, Kubernetes 설정은 `backend/infra/k3s/`, 인프라 스크립트는 `backend/infra/scripts/`에서 관리
- AWS 리소스는 OpenTofu, Kubernetes 리소스는 선언적 YAML로 관리
- 개발과 운영 환경을 분리하고 기존 아키텍처, 비용 효율성, 최소 권한을 고려
- 작업 전 영향 범위를 확인하고 요청된 인프라 범위만 변경
- 상세 규칙은 `backend/infra/CONVENTIONS.md`를 따름

## [infra] 인증 및 State

- 개발 환경은 로컬 AWS CLI SSO 인증으로 실행하고 Profile 및 인증정보를 코드에 고정하지 않음
- OpenTofu는 Local Backend를 사용하며 S3 Remote Backend는 구성하지 않음
- 환경별 설정과 State를 분리하고 State 파일은 저장소 밖 안전한 위치에 백업
- GitHub Actions에서 OpenTofu를 자동 실행하지 않음
- State, Plan 및 민감정보 파일은 Git 추적 대상에서 제외

## [infra] DNS

- 개발·운영 DNS는 Cloudflare 콘솔에서 직접 관리

## [infra] 금지 사항

- 민감정보와 AWS 인증정보 하드코딩, State·Plan·실제 환경변수·개인키·kubeconfig 커밋 금지
- 승인 없는 `tofu apply`, `destroy`, `import`, State 변경 및 AWS·Kubernetes 리소스 변경 금지
- 승인 없는 Git commit, push, merge 금지
- 확인되지 않은 리소스 정보와 설정값 임의 작성 금지
- 작업 범위 밖 백엔드 코드, `backend/AGENTS.md`, `backend/CONVENTIONS.md`, Git Hook 및 GitHub Actions 수정 금지
- Cloudflare DNS Record 및 Proxy 설정을 OpenTofu로 관리 금지

## [infra] 변경 작업

- 변경 전 영향 범위와 환경별 변경 사항을 확인
- 코드 변경 후 `validate` 등 검증 수행
- 실제 적용 전 `plan` 결과와 삭제·교체·비용·보안 영향을 확인
- 위험한 변경은 사용자 승인 후 수행하고 실행하지 못한 검증은 보고

## [infra] 협업

- 공통 브랜치, PR, 리뷰 및 커밋 정책은 `backend/AGENTS.md`, `backend/CONVENTIONS.md`를 참조
- 인프라 코드는 `backend/infra/` 하위에서 관리
- 인프라 작업 브랜치는 `feat/{이슈번호}-infra-{작업명}` 형식 사용
- 인프라 브랜치와 커밋 규칙은 `backend/infra/CONVENTIONS.md`의 `[infra] 협업` 절을 따름
