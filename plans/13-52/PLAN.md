# 13-52 — 사연 탐색, 공유 API

## 요구사항

- [x] `GET /api/v1/polls`
- [x] `GET /api/v1/polls/{slug}`
- [x] `GET /api/v1/polls/{slug}/next`
- [x] `GET /api/v1/polls/{slug}/preview`
- [x] 투표 데이터는 우선 stub

## 전체 플랜

1. `PollVoteReader`, `Viewer`를 poll 루트에 두고 stub 구현 (vote → poll 단방향)
2. 테스트 작성 (서비스, 컨트롤러)
3. `PollBrowseService`, `PollController`, DTO, `PollErrorCode`, Repository 쿼리
4. 타입 오류에도 `errors` 응답, CONVENTIONS 2장 갱신, `spotlessApply build`

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `src/main/java/com/swyp/vs/poll/**` | 컨트롤러, 서비스, DTO, 예외, 쿼리, stub |
| `common/exception/GlobalExceptionHandler.java` | `handleTypeMismatch` |
| `CONVENTIONS.md` | `{Domain}...Reader` 규칙 |

## 진행 상황

- [x] 테스트
- [x] API 구현
- [x] 빌드

## 진행 로그

| 시각 | 내용 |
|------|------|
| 2026-12-13 | 이슈 #39 생성, `feat/37-db-schema` 위에 `feat/39-poll-browse` 분기, 계획 승인 |
| 2026-12-13 | 조회 API 4개와 테스트 작성, spotlessApply, build 통과 |
| 2026-12-14 | main 위로 rebase, build 통과, push, dev 병합 |
| 2026-12-14 | 상세, 미리보기 컨트롤러 테스트 추가, main PR #45 생성 |
| 2026-12-15 | main PR #45 병합, `vs:done` |

## 이어받기 안내

- 현재 단계: 완료 (main PR #45 병합, 2026-12-15)
- 다음 할 일: 인증 연동 후속 이슈
- 주의사항: 조회자는 항상 익명. vote 구현 때 `EmptyPollVoteReader` 삭제
- 관련 PR: https://github.com/swyp16-team-vs/backend/pull/45
