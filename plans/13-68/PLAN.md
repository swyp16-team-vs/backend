# 13-68 — AI 판결 입력에서 이유 선택지 제외 (#64)

- 브랜치: `feat/64-ai-verdict-input`

## 요구사항

- [x] AI 판결 입력을 재생성 조건(제목, 판결 방식, A/B, 설명)과 맞춘다. 이유 선택지와 서버가 붙이는 "기타"는 판결 입력에서 뺀다
- [x] 이유 선택지만 수정해도 판결과 어긋나지 않게 한다
- [x] 판결 프롬프트 버전 갱신

## 전체 플랜

1. `VerdictPrompts` 입력 JSON에서 `reasons` 제거, `VERSION`을 `verdict-v2`로 올림
2. `VerdictJob`에서 `reasons` 필드와 `Reason` record 제거
3. `AiVerdictService.toJob`에서 이유 선택지 조회 제거, 쓰지 않게 된 `ReasonOptionRepository` 의존 제거
4. 테스트: 프롬프트 버전 기대값 갱신, 판결 입력에 이유 선택지가 없음을 검증하는 테스트 추가

판결 입력은 모든 경로가 `AiVerdictService.toJob` → `VerdictPrompts.of` 하나로 만들어진다 (최초 등록, 수정 후 재생성, 수동 재시도, 스케줄러 복구, 자동 재시도). 그래서 모든 판결에서 이유 선택지가 빠진다.

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `poll/service/VerdictPrompts.java` | 입력에서 reasons 제거, VERSION `verdict-v2` |
| `poll/service/VerdictJob.java` | reasons 필드, Reason record 제거 |
| `poll/service/AiVerdictService.java` | 이유 조회와 ReasonOptionRepository 의존 제거 |
| `test/.../AiVerdictGeneratorTest.java` | 버전 기대값 갱신, 입력 키 검증 테스트 추가 |

## 진행 상황

- [x] 판결 입력에서 이유 선택지 제외
- [x] 프롬프트 버전 갱신
- [x] 테스트 갱신과 추가

## 진행 로그

| 시각 | 내용 |
|------|------|
| 2026-12-18 | main 최신화, 브랜치 생성, 계획 작성 |
| 2026-12-18 | 구현과 테스트 작성 |
| 2026-12-18 | `./gradlew build` 통과 |

## 이어받기 안내

- 현재 단계: 구현 완료
- 주의사항: DB 스키마, API 변경 없음. 이미 저장된 판결의 prompt_version은 `verdict-v1` 그대로 둔다
