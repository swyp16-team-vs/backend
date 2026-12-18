# 13-76 — 테스트 중 AI 판결 재처리 스케줄러 경합 수정

GitHub 이슈: #81

## 요구사항

- [x] 다른 테스트 컨텍스트의 재처리 스케줄러가 테스트 데이터를 선점해 생기는 간헐 실패를 막는다
- [x] 테스트에서는 재처리 스케줄이 돌지 않게 한다 (초기 지연 추가)

## 전체 플랜

1. `AiVerdictRecovery`의 `@Scheduled`에 `initialDelayString = "${vs.ai.verdict-recovery-delay:PT30S}"` 추가
2. `src/test/resources/application.properties`에 `vs.ai.verdict-recovery-delay=PT1H` 추가
3. `AiVerdictRecoveryTest`의 `@SpringBootTest(properties = ...)` 제거
4. `spotlessApply`, `build`로 확인

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `src/main/java/com/swyp/vs/poll/service/AiVerdictRecovery.java` | `initialDelayString` 추가 |
| `src/test/resources/application.properties` | 재처리 주기 PT1H |
| `src/test/java/com/swyp/vs/poll/service/AiVerdictRecoveryTest.java` | 개별 properties 제거 |

## 진행 상황

- [x] 스케줄 초기 지연 추가
- [x] 테스트 공통 설정 추가
- [x] 테스트 개별 설정 제거
- [x] spotlessApply, build 통과

## 진행 로그

| 시각 | 내용 |
|------|------|
| 2026-12-18 | 티켓, 이슈 확인 |
| 2026-12-18 | 구현, build 통과 |

## 이어받기 안내

- 현재 단계: 구현 완료
- 주의사항: 원인은 가설. 테스트 MySQL이 컨텍스트마다 따로 떠서 다른 컨텍스트가 같은 행을 선점했을 가능성은 낮고, 같은 컨텍스트의 스케줄러가 initialDelay 없이 기동 직후 돌며 테스트와 겹쳤을 가능성이 크다. 수정은 두 경우를 모두 막는다. 운영에서는 첫 재처리가 30초 늦어진다
