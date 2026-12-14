# 13-51 — DB 스키마와 사연 도메인 기반

## 요구사항

- [x] Flyway 마이그레이션 (ERD 전체, member·auth 포함)
- [x] 사연, 이유 선택지, AI 판결 엔티티와 Enum, Repository
- [x] `PollQuery` 공개 인터페이스
- [x] Repository, 엔티티 테스트 (Testcontainers MySQL)

## 전체 플랜

1. ERD(`docs/erd/vs.dbml`) 그대로 `V1`~`V9` 마이그레이션 작성 (도메인별, seed 없음)
2. poll `domain/`: `Poll`, `ReasonOption`, `AiVerdict`, Enum, 랜덤 식별자 (정적 팩토리, 글자 수 검증). 상태 전이는 후속 티켓
3. poll Repository, `PollQuery.findBySlug` → `PollSummary`
4. 테스트, `./gradlew spotlessApply build`

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `src/main/resources/db/migration/V1__` ~ `V9__` | 전체 스키마 |
| `src/main/java/com/swyp/vs/poll/**` | 엔티티, Enum, Repository, `PollQuery` |
| `src/test/java/com/swyp/vs/poll/**` | 엔티티, Repository, PollQuery 테스트 |

## 진행 상황

- [x] 마이그레이션
- [x] poll 엔티티, Enum
- [x] Repository, `PollQuery`
- [x] 테스트와 빌드

## 진행 로그

| 시각 | 내용 |
|------|------|
| 2026-12-12 | 티켓 시작, 브랜치 `feat/37-db-schema` 생성, 계획 승인 |
| 2026-12-12 | 마이그레이션 V1~V9(27개 테이블), poll 도메인, 테스트 작성. spotlessApply, build 통과 |
| 2026-12-12 | ERD는 #36 반영분을 팀원이 수정하기로 함. 그 전까지 마이그레이션 push 보류 |
| 2026-12-13 | main(#36) 위로 rebase, #41의 ERD 반영(withdrawal_guard), Flyway off 제거, build 통과 |
| 2026-12-13 | push, main PR #43 생성 (dev push 보류) |
| 2026-12-13 | 리뷰 반영(member.role, server_event 판정 값, point 유일 키), PR #44 병합 |

## 이어받기 안내

- 현재 단계: 완료 (main 병합)
- 다음 할 일: 서버 환경 확인 후 dev 반영(보류), seed 데이터 마이그레이션, 탈퇴 정리 작업(auth)
- 주의사항: 스키마 변경은 V10부터 새 파일로 추가하고 vs.dbml도 함께 수정
- 관련 PR: https://github.com/swyp16-team-vs/backend/pull/44 (병합), https://github.com/swyp16-team-vs/backend/pull/43 (닫음)
