# 13-74 — 신고, 피드, 기타 의견 후속 처리 (#77)

- 브랜치: `feat/77-followup-report-feed-opinion`

## 요구사항

- [x] 신고: `visitor_id` 쿠키가 없거나 무효면 400 `REPORT_VISITOR_REQUIRED`
- [x] `ReportService`, `ShareTokenService`의 `deviceId == null` 검사와 #63 임시 처리 제거
- [x] 사연 목록, 상세, 다음 사연 API에 로그인 회원 반영
- [x] 기타 의견 처리
  - [x] 기타 선택과 기타 의견 짝 검증 (위반 시 400 `VOTE_INVALID_REQUEST`)
  - [x] `VOTE_OTHER_OPINION_REJECTED` 422 → 400
  - [x] 투표 제출 시 기타 의견 텍스트 검사 연결
- [x] 기타 의견 신고 (`OPINION`): 3건 누적 숨김, 검토 생성, Slack 알림 + 동시성 테스트
- [x] 사연 등록, 수정 요청의 "기타" 문구 항목 제외
- [x] 사연 수정과 첫 투표 경합 동시성 테스트
- [x] 쓰지 않는 `VisitorQuery` 삭제

제외:
- 방문자 필터의 쿠키 유효성 검사 개선 (`hadValidCookie`는 형식만 검사): #80 범위

## 전체 플랜

1. 신고 쿠키 400, 공유 토큰은 명세대로 쿠키 없으면 필터가 발급한 기기 사용, null 검사 제거
2. 피드 3개 API에 `@LoginUser(optional = true)`, 회원 id를 Viewer에 전달
3. `VisitorQuery` 삭제
4. 사연 등록, 수정 요청 DTO 생성자에서 "기타" 문구 항목 제외
5. 기타 의견 처리: 짝 검증, 거절 400, 텍스트 검사 연결. 검사는 로컬 욕설 검사(AI 미사용)라 사연 행 잠금 전에 한다
6. 기타 의견 신고: vote 모듈 루트 `OpinionModeration`(잠금 조회, 숨김), 신고 흐름을 대상 유형별로 일반화
7. 수정과 첫 투표 경합 테스트: 둘 다 사연 행 `FOR UPDATE`라 운영 코드 변경 없음

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `report/controller/ReportController.java` | 쿠키 없는 신고 400 |
| `report/exception/ReportErrorCode.java` | `REPORT_VISITOR_REQUIRED` |
| `report/service/ReportService.java` | null 검사 제거, 대상 유형별 잠금과 숨김, 기타 의견 신고 |
| `poll/controller/ShareTokenController.java`, `poll/service/ShareTokenService.java` | `VisitorContext` 사용, null 검사 제거 |
| `poll/controller/PollController.java` | 피드 3개 API 로그인 회원 반영 |
| `auth/VisitorQuery.java` | 삭제 |
| `poll/domain/ReasonOption.java` | `OTHER_BODY` 상수 |
| `poll/dto/request/CreatePollRequest.java`, `EditPollRequest.java` | "기타" 항목 제외 |
| `poll/PollQuery.java` | `ReasonOptionSummary.isOther()` |
| `vote/OpinionModeration.java`, `vote/service/OpinionModerationService.java` | 기타 의견 잠금 조회, 숨김 통로 |
| `vote/domain/OtherOpinion.java`, `vote/repository/OtherOpinionRepository.java` | `hide()`, `findByPublicIdForUpdate` |
| `vote/service/VoteSelectionValidator.java` | 기타 짝 검증 |
| `vote/service/VoteSubmissionService.java` | 기타 의견 텍스트 검사 |
| `vote/exception/VoteErrorCode.java` | `VOTE_OTHER_OPINION_REJECTED` 400 |
| `moderation/ModerationQuery.java`, `moderation/service/ModerationService.java` | `containsProfanity` |
| 테스트 | `PollEditVoteRaceTest`, `VoteSelectionValidatorTest`, `VoteOtherOpinionTest` 추가, 신고, 공유 토큰, 피드, 등록, 수정 테스트 갱신 |

## 진행 상황

- [x] 1. 신고 쿠키 400, null 검사 제거
- [x] 2. 피드 회원 반영
- [x] 3. VisitorQuery 삭제
- [x] 4. 기타 문구 필터
- [x] 5. 기타 의견 처리
- [x] 6. 기타 의견 신고
- [x] 7. 수정과 첫 투표 경합 테스트
- [x] 전체 build (테스트 523개 통과)

## 진행 로그

| 시각 | 내용 |
|------|------|
| 2026-12-18 | 브랜치 생성, 계획 작성 |
| 2026-12-18 | 1~7단계 구현, 전체 build 통과, push |

## 이어받기 안내

- 주의사항: 13-75와 `VoteSubmissionService`, `VoteSelectionValidator`, `PollController`가 겹친다. 먼저 병합되는 쪽에 맞춰 rebase한다
- 관련 PR: #83
