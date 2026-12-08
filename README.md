# 몇대몇 Backend

사람과 AI가 A/B 사연을 판결하는 모바일 웹 서비스 "몇대몇"의 백엔드 저장소.

## 기술 스택

Java 25 · Spring Boot 4.1.3 · Gradle (Kotlin DSL) · MySQL 8.4 · Spring Data JPA · Flyway

## 사전 준비

- JDK 25
- 실행 중인 Docker

## 실행

1. 저장소를 clone 한다.
2. `.env.example`을 복사해 `.env`를 만든다. 소셜 로그인 등 외부 연동을 확인할 때만 값을 채운다.
3. 애플리케이션을 실행한다. DB는 자동으로 기동되므로 `docker compose up`은 필요 없다.

```bash
./gradlew bootRun
```

Windows PowerShell에서는 `.\gradlew.bat bootRun`.

- Swagger UI: http://localhost:8080/swagger-ui/index.html

## 커밋 검사 설정

clone 후 한 번 실행한다. 커밋 메시지 형식(`feat(#12): 설명`)을 검사한다.

```bash
git config core.hooksPath .githooks
```

## 테스트와 포맷

```bash
./gradlew test            # 테스트 (Docker 필요)
./gradlew spotlessApply   # 포맷 적용
./gradlew spotlessCheck   # 포맷 검사
```

## 문서

| 문서 | 내용 |
| --- | --- |
| [CONVENTIONS.md](CONVENTIONS.md) | 아키텍처, 데이터, API, 보안, 협업, 코드, 테스트 규칙 |
| [docs/adr/](docs/adr/) | 설계 결정 기록 |
| [AGENTS.md](AGENTS.md) | AI 코딩 도구용 지침 |

API 명세는 팀 Notion에서 관리한다.
