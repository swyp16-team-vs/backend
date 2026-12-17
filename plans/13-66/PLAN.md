# 13-66 — 사연 신고와 자동 숨김 API (#69)

## 요구사항

- [x] `POST /api/v1/reports` (공개, 토큰이 있으면 로그인 신고. 무효, 만료 토큰은 401)
- [x] `targetType`과 `reason` 조합 검증 (400 `COMMON_VALIDATION_FAILED`)
- [x] `POLL`만 처리. `OPINION`은 투표 구현 전까지 404 `REPORT_TARGET_NOT_FOUND`
- [x] 새 신고는 공개 상태 사연만 (없음, 삭제, 숨김, 검수 대기는 404 `REPORT_TARGET_NOT_FOUND`). 이미 접수한 신고는 상태와 관계없이 200
- [x] visitor_id 쿠키가 없으면 400 (#63 병합 전 임시)
- [x] 같은 기기, 같은 회원의 반복 신고는 저장하지 않고 처음 접수 결과를 200으로 반환. 새 접수는 201
- [x] 진행 중인 검토(review)가 없으면 생성
- [x] 마지막 운영자 결정 이후 신고 3건 이상이면 `HIDDEN` (사유 무관)
- [x] 로그인 사용자의 `RIGHTS_VIOLATION` 신고는 즉시 `HIDDEN`
- [x] 동시 신고에도 숨김은 한 번만 (사연 행 잠금 + UNIQUE), 동시성 테스트
- [x] 커밋 뒤 Slack 알림: 접수(즉시 숨김은 우선), 자동 숨김(사유별 건수). 본문 미포함, 실패해도 신고 성공
- [x] 순간 요청 제한 `report` 규칙 (수치 미정, 임시값)

## 전체 플랜

1. 선택적 로그인 인증 cherry-pick (`fedccd3`, #67과 같은 변경)
2. poll, moderation 공개 인터페이스
   - poll 루트: 행 잠금 조회(id, 공개 여부), 숨김 (`Poll.hide()`)
   - moderation 루트: 진행 중 검토가 없을 때만 생성, 대상의 마지막 운영자 결정 시각 조회
   - `Review`에 `decidedAt` 읽기 전용 매핑
3. report 모듈과 신고 API + 동시성 테스트
4. 커밋 뒤 Slack 알림

모듈 의존: `report` → `poll`, `report` → `moderation`. 스키마 변경 없음 (V7에 테이블 있음).
처리 순서(한 트랜잭션): 사연 행 잠금 → 기존 신고 확인(기기, 회원) → 공개 상태 확인 → 저장 → 검토 생성 → 마지막 결정 이후 건수 → 숨김 → 알림 이벤트.

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `auth/controller/LoginUserArgumentResolver.java`, `common/auth/LoginUser.java` | 선택적 인증 (cherry-pick) |
| `poll/PollModeration.java` (신규), `poll/domain/Poll.java`, `poll/service/*` | 잠금 조회, 숨김 |
| `moderation/ModerationQuery.java`, `moderation/domain/Review.java`, `moderation/repository/ReviewRepository.java`, `moderation/service/ModerationService.java` | 신고 검토 생성, 마지막 결정 시각 |
| `report/**` (신규) | 엔티티, 저장소, 서비스, 컨트롤러, DTO, 에러 코드, 알림 리스너 |
| `common/ratelimit/RateLimitProperties.java` | `report` 규칙 |
| 테스트 | 도메인, 서비스, 컨트롤러, 동시성 |

## 진행 상황

- [x] 선택적 로그인 인증 cherry-pick
- [x] poll, moderation 공개 인터페이스
- [x] report 모듈과 신고 API + 동시성 테스트
- [x] 커밋 뒤 Slack 알림

## 진행 로그

| 시각 | 내용 |
|------|------|
| 2026-12-18 | 이슈 #69 생성, `feat/69-report` 분기, `fedccd3` cherry-pick |
| 2026-12-18 | 결정: 쿠키 없음 400 임시, OPINION 404, 모듈 경계 제안대로, PR 1개 커밋 4개 |
| 2026-12-18 | `bd4f646` poll, moderation 공개 인터페이스 |
| 2026-12-18 | 명세 충돌 해소: 이미 접수한 신고는 대상 상태와 관계없이 200 (재시도 멱등). 명세 수정은 사용자가 반영 |
| 2026-12-18 | `a88c0b0` 신고 API + 동시성 테스트 (10건 동시: 3건 접수, 7건 404, 숨김 1회) |
| 2026-12-18 | `b487615` 커밋 뒤 Slack 알림. 전체 빌드 통과, `feat/69-report` push |
| 2026-12-18 | 첫 전체 빌드에서 무관한 테스트 13건 DB 연결 거부. 단독 실행과 재빌드는 통과, 환경 문제로 판단 |
| 2026-12-18 | CONVENTIONS에 신고, 검토 위치와 규칙 반영 |

## 이어받기 안내

- 현재 단계: 구현 완료, 브랜치 push. PR 미생성
- 다음 할 일: #68 병합 후 main rebase(`8ee5e92` cherry-pick 커밋 정리 확인), 빌드 후 PR. dev 통합은 하지 않음 (충돌 위험)
- 주의사항: `review` 대상 조회 인덱스는 EXPLAIN 후 판단. `report` 요청 제한 수치는 임시값
- 관련 PR: 미생성 (#68 병합 대기)
