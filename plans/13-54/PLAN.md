# 13-54 — 사연 등록 API와 텍스트 검사

## 요구사항

- [x] `POST /api/v1/polls`: 사연, 이유 선택지 등록. 하루 5건 상한(KST, 회원 행 잠금), `Idempotency-Key` 멱등 처리
- [x] `POST /api/v1/moderation/text-checks`: 욕설, 혐오 표현 감지와 개인정보 형식 경고 (공개, AI 호출 없음)
- [x] 등록 시 텍스트 검사(F-17): 욕설 거절, 의미 없는 내용(AI) 거절, 개인정보 경고만, AI 실패나 초과 시 허용 후 운영자 검토 기록
- [x] 등록 트랜잭션에서 poll, reason_option, ai_verdict(PENDING), server_event 저장 후 `AiVerdictRequested(pollId)` 발행
- [x] 검토 대상 기록 시 커밋 뒤 Slack 알림 (slug, 사유만)
- [x] 순간 요청 제한 (Bucket4j, 수치는 임시 설정값)
- 제외: F-11(금지 주제, 위험 신호), reward(F-18)는 `null` 고정

## 전체 플랜

1. moderation 모듈: 텍스트 검사 API, `ProfanityDetector`(사전 + 정규화), 개인정보 형식 탐지, 의미 없는 내용 AI 검사(하루 10회, `ai_call` TEXT_CHECK)
2. 검토 대상 기록(`review`)과 Slack 알림(AFTER_COMMIT, 비동기)
3. 멱등 처리: `server_event`(POLL_CREATED, 키, 요청 해시)
4. 등록 서비스와 컨트롤러: 검증, 텍스트 검사(트랜잭션 밖), 쓰기 트랜잭션(회원 행 잠금, 하루 5건), `AiVerdictRequested` 발행
5. Bucket4j 요청 제한
6. 테스트(동시성 포함), spotlessApply, build

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `moderation/**` | 신규 모듈: 텍스트 검사 API, `ProfanityDetector`(사전 + 정규화), `MeaninglessContentChecker`(AI), `Review` 기록, Slack 알림 리스너. `resources/moderation/profanity.txt` 사전 |
| `activity/**` | 신규 모듈: `ServerEventLog`(공개), `ServerEvent` 엔티티. 사연 등록 멱등 키와 요청 해시 기록 |
| `poll/service/PollCreateService`, `PollRegistrar`, `PollController` | 등록 API. 검증, 텍스트 검사(트랜잭션 밖), 쓰기 트랜잭션(회원 행 잠금, 하루 5건, 멱등 재확인) |
| `poll/dto/request/CreatePollRequest`, `poll/dto/response/CreatePollResponse` | DTO |
| `ai/TextCheckAiCalls`, `AiCallService`, `AiCall`, `AiLimitProperties` | 의미 없는 내용 검사의 AI 호출 기록과 하루 10회 상한 |
| `common/ratelimit/**`, `common/config/RateLimitWebMvcConfig` | Bucket4j 순간 요청 제한(`@RateLimited`) |
| `common/notification/**` | `AlertNotifier`, Slack 웹훅 구현 |
| `common/privacy/PiiPatterns`, `ai/service/PiiMasker` | 개인정보 형식 탐지와 마스킹을 공용으로 이동 |
| `common/validation/CodePoints` | `ai` DTO에서 공용으로 이동 |
| `BusinessException`, `GlobalExceptionHandler`, `CommonErrorCode` | 필드 오류(`errors`) 전달, 멱등 키 재사용, 처리 중, 요청 제한 코드 |
| `PollRepository`, `PollErrorCode` | 하루 상한 집계, `POLL_DAILY_LIMIT_EXCEEDED` |
| `build.gradle.kts`, `.env.example`, `application.yaml`, 테스트 `application.properties` | Bucket4j, Slack 웹훅, 요청 제한 설정 |
| 테스트 | `PollCreateServiceTest`(동시성 포함), `TextCheckAiCallsTest`(동시성), `PollCreateControllerTest`, `ModerationControllerTest`, `RateLimitInterceptorTest`, `DictionaryProfanityDetectorTest` |

## 진행 상황

- [x] moderation 모듈 (검사 API, 사전, 개인정보 탐지, AI 검사)
- [x] 검토 대상 기록, Slack 알림
- [x] 멱등 처리
- [x] 등록 서비스, 컨트롤러
- [x] Bucket4j 요청 제한
- [x] 테스트, 동시성 테스트
- [x] spotlessApply, build (통과)

## 진행 로그

| 시각 | 내용 |
|------|------|
| 2026-12-16 | 브랜치 `feat/13-54-poll-create` 생성(main 최신), 13-53 계획 문서 보관 커밋 체리픽 |
| 2026-12-16 | 계획 승인. 욕설은 사전 + 정규화, reward null 고정, Slack과 Bucket4j 포함. 티켓 진행 중으로 변경 |
| 2026-12-16 | 구현 완료. 동시성 테스트(하루 5건, 같은 키 동시 요청, AI 검사 하루 10회), 잠금 제거 시 하루 5건 테스트 실패 확인. spotlessApply와 build 통과 |
| 2026-12-16 | GitHub 이슈 #55 생성, 브랜치명을 `feat/55-poll-create`로 변경. 커밋은 5단계(A~E)로 분할, 전체 변경분은 `backup/13-54-full` |
| 2026-12-16 | A~E 5개 커밋 완료. push 전 |
| 2026-12-16 | `feat/55-poll-create` push, `dev` 병합(`50a72ce`), dev CI 통과. main PR은 아직 생성 전 |
| 2026-12-16 | 작성자 기기를 JWT `deviceId`에서 `visitor_id` 쿠키로 변경(명세 반영). build 통과, dev 위 적용 build 통과. 커밋, dev 재병합 전 |
| 2026-12-17 | 위 변경 커밋(`48d996b`), push, `dev` 병합(`80f0233`), dev CI 통과. main PR 생성 전 |
| 2026-12-17 | PR 59 CodeRabbit 리뷰 7건 반영(`88b49ed`), `dev` 병합(`cc57fea`) |
| 2026-12-17 | 후속: 쿠키 없는 요청 처리, 피드 조회의 기기 식별(투표 여부, 내 사연). visitor_id 발급은 auth 담당 |
| 2026-12-17 | PR #59 병합(`0b37e24`), 계획 문서 보관 |

## 이어받기 안내

- 현재 단계: 완료. PR #59가 main에 병합됨 (`0b37e24`)
- 다음 할 일: 후속 작업. 쿠키 없는 요청 처리, 피드 조회의 기기 식별(투표 여부, 내 사연), visitor_id 발급 필터(auth 담당). 프론트 확인: 개인정보 경고는 재전송에서도 본문으로 재계산, 멱등 키는 회원별로 저장
- 주의사항: 하루 5건 상한은 회원 행 잠금(`lockForSessionChange`)을 쓰기 트랜잭션의 첫 조회로 둔다. AI 호출(10초)은 트랜잭션 밖. 동시성 테스트 필수
- 관련 PR: https://github.com/swyp16-team-vs/backend/pull/59
