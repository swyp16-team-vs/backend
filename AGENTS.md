# AGENTS.md

몇대몇: 사람과 AI가 A/B 사연을 판결하는 모바일 웹의 백엔드. 프론트엔드는 별도 저장소.
Java 25, Spring Boot 4.1.3, Gradle(Kotlin DSL), MySQL 8.4, JPA, Flyway.

## 명령

```bash
./gradlew bootRun         # 실행 (Docker 필요)
./gradlew test            # 테스트 (Docker 필요)
./gradlew spotlessApply   # 포맷 적용
./gradlew build           # 빌드, 테스트, 검사
```

작업을 마치기 전에 `spotlessApply`와 `build`를 실행한다. 실행하지 못했으면 그렇게 보고한다.

## 문서

| 내용 | 위치 |
| --- | --- |
| 결정 사항 전체 (작업 전에 관련 장을 읽는다) | `CONVENTIONS.md` |
| 설계 결정 기록 | `docs/adr/` |
| ERD (DBML) | `docs/erd/` |
| API 명세 | 팀 Notion |
| 기획 문서 (PRD, 기능명세) | 저장소 밖 팀 공유 문서 |

저장소 밖의 문서를 읽을 수 없으면 내용을 추측하지 말고 필요한 부분을 요청한다.
명세가 없거나 서로 충돌하면 임의로 정하지 말고 질문한다.

## 핵심 규칙

- 도메인 우선 패키지: `{domain}/{controller,service,repository,domain,dto,exception}`
- 다른 도메인은 모듈 루트의 `{Domain}Query`, `{Domain}Event`로만 접근. 순환 의존 금지
- Controller는 Repository를 호출하지 않음. `common`은 도메인을 참조하지 않음
- 용어는 `poll`, `vote`, `aiVerdict` 등으로 통일. `post`, `story`, `judgment` 금지
- DTO는 record, 응답은 `static from(entity)`
- 성공은 `ApiResponse<T>`, 실패는 `ProblemDetail` + `code`
- `findXxx`는 Optional, `getXxx`는 없으면 예외
- 연관관계는 `LAZY`, Service는 `@Transactional(readOnly = true)` + 쓰기만 `@Transactional`
- Lombok은 `@Getter`, `@RequiredArgsConstructor`, `@NoArgsConstructor(PROTECTED)`만
- 시각은 UTC 저장, 일자 경계는 KST. 시간은 `Clock` 주입
- DB 테스트는 Testcontainers MySQL, 테스트 이름은 한글

## 하지 말 것

| 금지 | 대신 |
| --- | --- |
| Entity에 setter | 의미 있는 메서드 (`hide()`, `delete()`) |
| URL, 응답에 사연 id 노출 | slug + 인가, 공개 상태 검증 |
| 본문, 자유 입력, 토큰, IP, AI 요청/응답 로그 | 기록하지 않거나 마스킹 |
| 비밀값, `.env`, 실제 사연 데이터 커밋 | `.env.example`에 키 이름만 |
| CI를 통과시키려 테스트 삭제, 완화 | 원인 수정. 기대값을 바꾸면 이유 설명 |
| ERD, API 계약 승인 전에 엔티티, Controller 작성 | 승인 후 구현 |
| MVP 범위 밖 기능 선구현 | 요청된 범위만 |
| 이미 병합된 Flyway 파일 수정 | 새 버전 파일 추가 |

## 동시성 기능

인증 토큰 회전, 투표 1표, 포인트 상한, 출석, 공유 보상, 신고 누적, 사연 수정과 첫 투표는
방어 방식(UNIQUE, 잠금, 원자적 갱신)을 사람이 결정한다. 결정 없이 구현하지 말고 먼저 확인한다.
동시성 테스트를 함께 작성한다.

## 협업

- `feat/*`는 `main`에서 분기. 브랜치명 `feat/12-login`, 커밋 `feat(#12): 설명`
- `feat` → `dev`는 직접 push (통합 확인용). `feat` → `main`은 PR 필수 (리뷰 승인 필수)
- `main` 직접 push 금지
- 이 저장소는 공개 저장소
