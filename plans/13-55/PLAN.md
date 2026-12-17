# 13-55 — 내 사연 관리 API

GitHub 이슈 #62, 브랜치 `feat/62-my-poll`

## 요구사항

- [x] `GET /api/v1/members/me/polls` 내 사연 목록 (진행 중, 마감 필터, offset 페이지, 전체 진행 중/마감 건수)
- [x] `GET /api/v1/members/me/polls/{slug}` 내 사연 현황 (AI 판결 상태, 남은 재시도, 수정 가능 여부)
- [x] `DELETE /api/v1/polls/{slug}` 소프트 삭제, 이미 삭제됐으면 204
- [x] `PATCH /api/v1/polls/{slug}` 투표 0건, 마감 전, 공개 상태만. 사연 행 잠금으로 첫 투표와 경합 방지

## 결정 사항

- 인증: 기존 `@LoginUser AuthenticatedMember` 사용. visitor_id 필터 작업과 무관
- 동시성: 수정은 사연 행 `PESSIMISTIC_WRITE` (명세). 잠금 순서는 사연 행, 판결 행
- 삭제도 사연 행 잠금. 잠그지 않으면 진행 중인 수정 내용을 삭제가 덮어씀
- 수정 API의 AI 텍스트 검사는 명세대로 사연 행 잠금 안에서 한다. 첫 투표가 기다리는 경우는 드물고 투표가 실패하지도 않는다. 잠금 밖으로 옮기면 새 오류 코드, 프런트 처리, 명세 수정이 따라온다
- 이유 선택지만 바뀐 경우 판결 재생성 없음 (F-08, 수정 API 명세의 재생성 조건과 일치). 판결 입력에서 이유를 빼는 작업은 13-68, #64로 분리
- 투표 수: `PollVoteReader`(현재 임시 구현은 0건). 실제 투표와의 경합 테스트는 투표 기능(#57) 뒤 후속
- 삭제 시 등록 포인트 회수: 포인트 도메인이 없어 후속
- server_event 판정 값(고른 편, AI 판결값): 컬럼은 ERD, V8에 있음. 투표 이벤트를 기록하는 #57 담당. 이번 범위 아님

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `poll/controller/MyPollController.java` | 내 사연 목록, 현황 |
| `poll/service/MyPollService.java` | 조회 |
| `poll/domain/MyPollStatus.java` | OPEN, CLOSED |
| `poll/dto/response/MyPoll*.java` | 응답 DTO |
| `poll/repository/PollRepository.java` | 내 사연 페이지, 건수 쿼리 |
| `poll/domain/Poll.java` | delete, isDeleted, requireEditable, edit |
| `poll/domain/AiVerdict.java`, `PollEdit`, `PollText` | restartForEdit, 수정 값, 공백 비교 |
| `poll/service/PollDeleteService.java` | 소프트 삭제 |
| `poll/controller/PollManageController.java` | DELETE, PATCH |
| `poll/service/PollEditService.java` | 수정 (잠금, 거절 조건, 텍스트 검사, 이유 선택지 교체, `AiVerdictRequested` 발행) |
| `poll/service/ReasonOptions.java` | 이유 선택지 검증, 생성 (등록과 공용) |
| `poll/dto/request/EditPollRequest.java`, `dto/response/EditPollResponse.java` | 수정 요청, 응답 |
| `moderation/ModerationQuery.java`, `service/ModerationService.java` | `checkForEdit` |
| `common/ratelimit/RateLimitProperties.java` | `poll-edit` 1분 10회 |

## 진행 상황

- [x] 내 사연 목록, 현황 조회
- [x] 사연 삭제
- [x] 수정 도메인
- [x] 수정 API

## 진행 로그

| 시각 | 내용 |
|------|------|
| 2026-12-17 | 이슈 #62, 브랜치 생성, 13-54 계획 문서 체리픽 |
| 2026-12-17 | 내 사연 목록, 현황 조회 커밋 `8448ab6` |
| 2026-12-17 | 사연 삭제 커밋 `a5ab901` |
| 2026-12-17 | 수정 도메인 커밋 `d68dfad` |
| 2026-12-17 | 수정 API 커밋 `b4ebe21` |
| 2026-12-17 | 수정 테스트 비동기 대기 `1f3890b`. dev 통합 `2949fed` (dev의 V13에 맞춰 병합 커밋에서 테스트 회원 생성 SQL 조정). PR 제목, 본문 작성, PR은 사용자가 직접 생성 |
| 2026-12-17 | main(V13 포함) 병합 `04516e1`, 테스트 회원 생성 SQL을 V13 스키마에 맞춤 `b4c8306`. 계획 문서 보관 |

## 이어받기 안내

- 다음 할 일: PR #66 리뷰, 병합
- 후속: 실제 투표와 수정의 경합 테스트(#57 뒤), 삭제 시 등록 포인트 회수(포인트 도메인 뒤), 판결 입력에서 이유 제외(#64)
- 주의사항: AI 텍스트 검사는 명세대로 잠금 안에서 (사용자 결정)
- 관련 PR: #66
