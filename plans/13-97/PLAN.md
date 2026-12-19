# 13-97 — 테스트 컨테이너 공유로 빌드 시간, 안정성 개선

GitHub 이슈 #93, 브랜치 `feat/93-shared-testcontainers`

## 요구사항

- [x] `TestcontainersConfiguration`을 정적 싱글톤 컨테이너로 변경
- [x] 공유 DB에서 고정 id, 전역 집계 테스트의 간섭 확인과 데이터 분리 (기대값 완화 없이)
- [x] ~(선택) 자주 쓰는 `@MockitoBean` 조합을 공통 기반 클래스로 모아 컨텍스트 수 축소~ 범위에서 제외
- [x] `./gradlew test --profile --rerun-tasks` 재측정, 이슈 #93 기준값과 비교
- [x] `./gradlew build` 통과

## 전체 플랜

1. 싱글톤 컨테이너: static 컨테이너는 빈으로 등록하지 않고 `JdbcConnectionDetails` 빈으로 접속 정보만 제공. 컨테이너 빈은 `destroyMethod`와 무관하게 Boot가 컨텍스트 종료 시 close함. `max_connections=500`
2. 테스트 스케줄링 끄기: `vs.scheduling.enabled`(기본 true)로 `SchedulingConfig` 조건부, 테스트에서 false. `WithdrawalRestartRecoveryTest`의 재기동 앱만 true
3. `@DirtiesContext` 3개 클래스(`WithdrawalMysqlTest`, `NicknameConcurrencyTest`, `RefreshTokenConcurrencyTest`): `@DirtiesContext` 제거, `@BeforeEach`/`@AfterEach`에서 `DatabaseCleaner.clean`. 시드 테이블(`level`, `nickname_word`, `flyway_schema_history`)을 뺀 전체 삭제. 전역 `COUNT(*)` 검증 때문에 자기 데이터 삭제만으로는 부족
4. 나머지 간섭 점검: 롤백 안 되는 고정 id, 소유자 필터 없는 전역 조회, 정리 없이 커밋하는 테스트. 기대값 완화 없이 데이터 분리
5. 측정: 다른 빌드가 없는 상태에서 `./gradlew test --profile --rerun-tasks`, #93 기준값과 비교
6. `spotlessApply`, `build`

범위 밖: `@MockitoBean` 조합 공통화 (측정 후 별도 결정)

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `src/test/java/com/swyp/vs/TestcontainersConfiguration.java` | static 컨테이너 공유, `JdbcConnectionDetails` 제공, `max_connections=500` |
| `src/test/java/com/swyp/vs/DatabaseCleaner.java` | 시드 테이블을 뺀 전체 삭제 헬퍼 (신규) |
| `src/main/java/com/swyp/vs/common/config/SchedulingConfig.java` | `vs.scheduling.enabled` 조건 |
| `src/test/resources/application.properties` | `vs.scheduling.enabled=false`, `spring.test.database.replace=none` |
| `src/test/java/com/swyp/vs/auth/service/WithdrawalRestartRecoveryTest.java` | 재기동 앱만 스케줄링 켜기 |
| `WithdrawalMysqlTest`, `NicknameConcurrencyTest`, `RefreshTokenConcurrencyTest` | `@DirtiesContext` 제거, 테스트 전후 DB 정리 |
| `PollBrowseServiceTest`, `ModerationReviewTest`, `AiVerdictRecoveryTest`, `PollCreateServiceTest` | 전역 목록, 건수 검증 전 DB 정리 |
| `CONVENTIONS.md` | 11장에 공유 DB 테스트 규칙 추가 |

## 진행 상황

- [x] 컨테이너를 JVM 전체에서 공유
- [x] 테스트에서 스케줄링 끄기
- [x] `@DirtiesContext` 3개 클래스의 데이터 분리
- [x] 전역 목록, 건수를 검증하는 테스트의 간섭 정리
- [x] 전후 측정과 build

## 진행 로그

| 시각 | 내용 |
|------|------|
| 2026-12-19 | 티켓, 이슈 확인. main 최신화 후 브랜치 생성 |
| 2026-12-19 | 컨테이너 공유, 스케줄링 끄기, `@DirtiesContext` 3개 클래스 정리 작성 (미검증). 컨테이너는 빈 대신 `JdbcConnectionDetails`로, 데이터 분리는 자기 데이터 삭제 대신 시드 제외 전체 삭제로 변경 |
| 2026-12-20 | 1차 실행: @DataJpaTest 6개 클래스 50개 실패 (내장 DB 교체). `spring.test.database.replace=none`으로 해결 후 전체 통과 |
| 2026-12-20 | 간섭 점검: 전역 조회 검증 4개 클래스(PollBrowse, ModerationReview, AiVerdictRecovery, PollCreate)에 시작 전 정리 추가. TodayVote(2030년 고정 시각), 고정 id 9001 픽스처(각 클래스 정리 있음)는 유지 |
| 2026-12-20 | build 통과, dev 통합(dev 변경 테스트 4개 통과), main PR #98 생성 |

## 이어받기 안내

- 현재 단계: 구현 완료, 테스트 588개 통과, build 통과, PR 리뷰 대기
- 측정: `:test` 18분 34초 → 4분 1초, 준비 889초 → 102초, 본문 206초 → 135초 (`--profile --rerun-tasks`, JUnit XML 기준). 이슈 #93 댓글과 PR 본문에 기록함
- 다음 할 일: PR 리뷰 대응. `@MockitoBean` 공통화는 범위 밖
- 주의사항: 고정 id나 전체 건수, 전체 목록을 검증하는 테스트를 추가하면 `DatabaseCleaner.clean`을 호출해야 함 (CONVENTIONS.md 11장)
- 관련 PR: https://github.com/swyp16-team-vs/backend/pull/98
