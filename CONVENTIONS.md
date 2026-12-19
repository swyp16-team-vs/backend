# 컨벤션

몇대몇 백엔드의 결정 사항. 코드가 바뀌면 같은 PR에서 이 문서도 수정한다.
결정의 배경이 필요한 항목은 [docs/adr/](docs/adr/)에 남긴다.

## 1. 기술 스택

| 구분 | 선택 |
| --- | --- |
| 언어, 프레임워크 | Java 25, Spring Boot 4.1.3 |
| 빌드 | Gradle 9.x (Kotlin DSL) |
| DB | MySQL 8.4 |
| ORM, 마이그레이션 | Spring Data JPA (Hibernate 7), Flyway (MySQL 모듈 포함) |
| API 문서 | springdoc-openapi 3.x |
| 구조 검증 | Spring Modulith, ArchUnit |
| 포맷 | Spotless (palantir-java-format) |
| 테스트 | JUnit 5, AssertJ, Testcontainers, Jacoco |

- MVP에서 쓰지 않음: QueryDSL, 캐시, Redis, 메시지 큐, 실시간 통신(SSE, WebSocket)
- AI 판결 대기는 클라이언트 폴링

## 2. 아키텍처

- 단일 Gradle 모듈의 모듈러 모놀리스, 도메인 우선 패키지, 도메인 안은 계층형
- 클라이언트는 모바일 웹, 통신은 REST
- 핵심 처리는 같은 트랜잭션에서 직접 호출, 부가 처리만 Spring 이벤트
- MVP 범위 밖 기능은 엔티티, 컬럼, API를 미리 만들지 않음

### 패키지

```text
com.swyp.vs
├─ common/                 # response, exception, entity, config (도메인 로직 금지)
└─ {domain}/
   ├─ {Domain}Query.java   # 다른 도메인에 공개하는 인터페이스 (필요할 때만)
   ├─ {Domain}Event.java   # 다른 도메인에 공개하는 이벤트 (필요할 때만)
   ├─ controller/
   ├─ service/
   ├─ repository/
   ├─ domain/              # 엔티티, Enum, 도메인 규칙
   ├─ dto/request/
   ├─ dto/response/
   └─ exception/           # {Domain}ErrorCode
```

필요 없는 하위 패키지는 만들지 않는다.

### 도메인

| 도메인 | 범위 |
| --- | --- |
| `member` | 회원, 랜덤 닉네임, 가입 동의, 탈퇴 |
| `auth` | 로그인, 토큰, 비회원 식별 |
| `poll` | 사연, 이유 선택지, AI 판결 결과, 사연 수정, 공유 토큰, 다음 사연 |
| `vote` | 투표, 패스, 기타 의견, 결과 집계 |
| `ai` | 외부 AI 호출, 호출 기록과 상한 |
| `moderation` | 텍스트 검사 (개인정보 형식, 욕설, 의미 없는 내용, 금지 주제), 운영자 검토 대상(`review`) 기록 |
| `report` | 신고, 누적 숨김 판단 |
| `reward` | 포인트, 레벨, 뱃지, 출석 |
| `activity` | 서버 이벤트 기록, 지표 |
| `admin` | 운영자 검토 API (목록, 조치). `review`는 `moderation`, 신고 건수는 `report`의 공개 인터페이스로 읽음 |

마이페이지는 별도 도메인 없이 `member`, `reward`, `poll` API를 호출한다.

### 의존성 규칙

| 번호 | 규칙 | 검증 |
| --- | --- | --- |
| 1 | Controller에서 Repository 호출 금지 | ArchUnit |
| 2 | 다른 도메인은 모듈 루트의 공개 인터페이스, 이벤트로만 접근 | Modulith |
| 3 | 도메인 간 순환 의존 금지 | Modulith |
| 4 | `common`은 도메인을 참조하지 않음 | ArchUnit |
| 5 | `admin`은 공개 인터페이스만 호출, 다른 도메인의 `admin` 참조 금지 | ArchUnit |

순환이 생기는 조회는 필요한 쪽 모듈 루트에 `{Domain}...Reader` 인터페이스를 두고 상대 도메인이 구현한다 (`PollVoteReader`는 vote가 구현).

계층 규칙도 ArchUnit으로 검증한다.

### 용어

코드, API, DB에서 같은 용어를 쓴다. `post`, `story`, `judgment` 같은 동의어는 쓰지 않는다.

| 코드 | 의미 | 코드 | 의미 |
| --- | --- | --- | --- |
| `poll` | 사연 | `option` | A/B 선택지 |
| `category` | 카테고리 | `reasonOption` | 이유 선택지 |
| `vote` | 사람 판결 | `otherOpinion` | 기타 의견 |
| `pass` | 패스 | `author` | 글쓴이 |
| `aiVerdict` | AI 판결 | `voter` | 배심원 |
| `voteResult` | 판결 결과 | `shareToken` | 공유 토큰 (`?ref=`) |
| `judgeType` | 판결 방식 | `attendance` | 출석 |
| `expiresAt` | 판결 기한 | `point`, `level`, `badge` | 포인트, 레벨, 뱃지 |
| `report` | 신고 | | |

### Enum 값

- 카테고리: 우정, 연애, 가족, 학교, 직장, 일상
- 판결 방식: 양자택일(A/B), 정도(0~10)
- 판결 기한: 3시간, 6시간, 12시간, 24시간, 3일, 일주일
- 투표 조작 수단: 스와이프, 버튼, 슬라이더

## 3. 데이터

- 스키마는 Flyway로 관리, 운영은 `ddl-auto: validate`
- 마이그레이션 파일은 도메인 단위로 나눔 (`V4__create_poll.sql`)
- 마이그레이션은 하위 호환으로 작성 (컬럼 삭제, 이름 변경은 다음 배포로 분리)
- PK는 BIGINT auto-increment (내부 참조용)
- 사연의 외부 식별자는 `SecureRandom` slug. URL, 응답에 사연 id 노출 금지
- slug는 권한 수단이 아님. 인가와 공개 상태를 항상 검증
- 테이블, 컬럼은 snake_case 단수, 문자셋 `utf8mb4`, FK 제약 사용
- 감사 컬럼 `created_at`, `updated_at` (JPA Auditing)
- 시각은 UTC 저장. 하루 상한, 출석, 지표는 KST 00:00 기준 (주는 월~일)
- 인덱스는 PK, UNIQUE, FK로 시작하고 `EXPLAIN` 확인 후 추가
- ERD는 DBML로 `docs/erd/vs.dbml`에서 관리

### 글자 수 (검증 기준, 초과 시 400)

컬럼은 ERD대로 둔다 (제목, 선택지 `varchar(255)`, 설명 `text`). 아래 값은 요청 DTO와 엔티티 생성에서 검증한다.
설명을 입력하지 않으면 빈 문자열로 저장한다.

| 항목 | 최소 | 최대 |
| --- | --- | --- |
| 제목 | 2 | 100 |
| A, B 선택지 | 1 | 100 |
| 이유 선택지 | 1 | 100 |
| 설명 (선택) | - | 3,000 |
| 기타 의견 | 10 | 1,000 |

### UNIQUE 제약

| 대상 | 키 |
| --- | --- |
| 투표 | (사연, 계정), (사연, 기기 식별값) |
| 패스 | (사연, 기기 식별값) |
| 기타 의견 작성자 닉네임 | (사연, 작성자) |
| 출석 | (계정, 날짜) |
| 신고 | (대상, 기기 식별값) |
| 포인트 | (이벤트 id, 적립 사유) |
| 공유 토큰 | (공유자, 사연) |

### 삭제와 보관

- 사연은 status 기반 소프트 삭제, 30일 뒤 배치로 파기. 연결 데이터는 즉시 비노출 후 함께 파기
- 상태는 목적별로 분리: 삭제와 임시조치(`HIDDEN`)는 별개, 검수 대기는 `PENDING`
- 기한 만료는 상태값이 아닌 `expires_at`으로 판단
- 투표는 사연이 살아 있는 동안 삭제하지 않음. 삭제된 사연에는 신규 투표 거절 (행 잠금 미적용)
- 파기 기간은 설정값으로 두고 기준 시각을 컬럼으로 저장

| 데이터 | 보관 (출시 전 법률 검토) |
| --- | --- |
| 삭제한 사연과 연결 데이터 | 30일 |
| 탈퇴 계정 개인정보 | 즉시 파기, 부정 이용 방지 식별값만 30일 |
| 임시조치, 신고, 제재 기록 | 1년 |
| 접속 기록 (client IP) | 3개월 (인프라에서 수집) |
| 서버 이벤트 | 탈퇴 시 계정 연결 해제 후 유지 |
| 패스 기록 | 사연 마감 시 정리 |

## 4. API

- API 명세는 팀 Notion에서 관리, 구현된 API는 Swagger UI로 확인 (prod에서는 닫음)
- 모든 경로는 `/api/v1`로 시작, 복수 명사 + kebab-case (`/api/v1/polls/{slug}/votes`)
- 엔드포인트마다 `공개` / `로그인` / `ADMIN` 명시
- JSON은 camelCase, 날짜는 ISO-8601 UTC

### 응답

- 성공: `ApiResponse<T>` = `{ data, meta? }`
- 실패: HTTP 상태 + `ProblemDetail` + `code`, `errors`
- 검증 실패: 400 + `errors: [{ field, message }]`
- 에러 코드: `DOMAIN_REASON`, 공통은 `COMMON_` 접두사. `ErrorCode` enum에 `HttpStatus` 포함
- 비공개, 삭제, 숨김, 검수 대기 리소스는 404. 삭제와 숨김은 `code`로 구분 (`POLL_DELETED`, `POLL_HIDDEN`)
- 클라이언트가 다시 조회하지 않도록 행동 결과를 응답에 포함

### 목록

- 피드와 기타 의견은 cursor (피드 cursor는 마지막 사연의 slug), 내 사연은 offset
- 피드: 카테고리 필터, "판결 가능한 사연만" 필터, 최신순 고정. 마감 사연도 표시
- 기타 의견: 최신순 3개 후 더보기
- 다음 사연: 서버가 1건 선정
  - 같은 카테고리 최신순, 다 보면 다른 카테고리
  - 제외: 현재, 마감, 이미 투표한, 본인 사연
  - 패스한 사연은 맨 뒤, 없으면 빈 결과

## 5. 인증, 보안

### 인증과 인가

- 카카오 로그인(Spring OAuth2 Client) 후 자체 JWT 필터로 API 인증
- 로그인 필요: 사연 등록, AI 이유 생성, 내 사연, 마이페이지. 열람, 투표, 패스, 신고는 불필요
- access 토큰은 `Authorization` 헤더, refresh 토큰은 HttpOnly 쿠키
- refresh는 회전, 재사용 탐지 시 회원 전체 폐기, DB에 해시로 저장. 로그아웃은 현재 기기만 폐기
- RBAC(`USER` / `ADMIN`) + Service에서 소유자 검증. 로그인 사용자는 `@LoginUser`로 주입
- `ADMIN`은 DB에서 수동 부여

### 비회원 식별과 투표 권한

- 서버 발급 `visitor_id` 쿠키를 투표, 패스, 신고, 본인 기기 판단에 공통 사용. DB에는 해시(`visitor_cookie_digest`)만 저장
- 로그인은 계정당 1표, 비로그인은 기기당 1표. 로그인해도 이 기기로 투표한 사연은 차단
- 로그인 시 익명 투표는 계정에 연결하지 않음 (예외: 7장 소급)
- 글쓴이는 자기 사연에 투표 불가. 기한 내에만 투표, 변경과 취소 불가. 이유는 선택, 복수 가능

### 결과 열람 (서버가 응답에서 제외)

- 글쓴이는 등록 직후부터, 배심원은 투표했거나 기한이 지난 사연만 열람
- 투표 전, 패스한 사연에는 투표 결과와 AI 판결을 넣지 않음
- 글쓴이가 고른 편은 어느 응답에도 넣지 않음. OG 미리보기에도 결과 미포함

### 가입과 탈퇴

- 계정은 `(provider, provider_id)`로 식별, 이메일 미수집
- 필수 동의 3개(만 14세 이상, 이용약관, 개인정보) 후 계정 생성. 동의 항목과 시각 저장
- 닉네임은 서버가 중복 없이 랜덤 생성, 다시 뽑기만 가능
- 탈퇴는 확인 문구 입력. 카카오 연결 해제 API는 DB 트랜잭션 밖에서 호출하고 성공 후 정리
- 카카오 연결 해제 웹훅도 탈퇴 처리 (어드민 키 검증, 3초 안에 200)
- 탈퇴 정리
  - 삭제: 토큰, 개인정보, 본인 사연과 그에 달린 데이터, 남긴 기타 의견, 뱃지
  - 계정 연결만 해제: 남의 사연에 남긴 투표, 서버 이벤트, 포인트
  - 즉시 재가입 가능, 30일 안에 재가입하면 처음 보너스 없음

### 입력 검사

- 대상: 사연, 이유 선택지, 기타 의견. 등록과 제출 시점에 1회
- 개인정보 형식: 경고만 하고 허용. 욕설, 혐오 표현: 400으로 거절
- 의미 없는 내용: 사연 최종 등록 시 AI 검사
- 검사 자체가 실패하면 허용 후 운영자 검토 대상으로 표시
- 순수 텍스트만 저장, 출력 이스케이프는 프론트
- 금지 주제 검사는 후순위, `moderation`에 구현

### 신고와 운영자 검토

- 로그인 없이 신고, 사유는 선택형. 같은 기기, 같은 회원의 같은 대상 반복 신고는 1회
- 반복 신고는 대상 상태와 관계없이 처음 접수 결과를 200으로 돌려줌 (재시도 멱등). 새 신고만 비공개 대상이면 404
- 마지막 운영자 결정 이후 3회 누적 시 자동 숨김 (사연, 기타 의견 각각, 사유 무관)
- 동시 신고는 대상 행 잠금으로 순서대로 처리, 결정 전 검토는 대상당 하나
- 권리침해: 로그인 사용자 신고는 즉시 비공개 + 우선 알림, 비로그인은 3회 규칙 + 우선 검토
- 운영자는 복원 / 비공개 유지 / 삭제 처리
- 신고 접수 시 Slack 알림

### 보안 설정

- CORS는 `local`, `dev`만 origin 명시 + `allowCredentials`. `*`, `allowedOriginPatterns("*")` 금지
- 순간 요청 제한(로그인, 투표, 신고, 작성)은 Bucket4j
- 하루 상한(사연 5건, AI 이유 생성 15회, 포인트)은 DB로 계산
- `server.forward-headers-strategy` 설정 (리버스 프록시 환경)

### 비밀값과 개인정보

- 비밀값은 환경변수로만 읽음. 로컬은 `.env`(커밋 금지), 키 이름은 `.env.example`에 추가
- 소셜 로그인 키 없이도 로컬에서 기동되도록 기본값 제공
- 토큰, 사연 본문은 로그 금지, 개인 식별 정보는 마스킹

## 6. 외부 AI

- OpenAI GPT-6 Luna. 모델명은 설정값
- 로그인 사용자만 호출

| 호출 | 방식 | 실패 시 |
| --- | --- | --- |
| 이유 선택지 생성 | 동기 | 직접 작성으로 전환 |
| 의미 없는 내용 검사 | 동기 | 등록 허용, 운영자 검토 기록 |
| AI 판결 | 비동기 (등록, 내용 수정 후) | 1회 재시도 후 `FAILED` |

- 타임아웃 10초. 동기 호출은 재시도 없음
- 재시도 대상: 타임아웃, 429(한도 소진 제외), 5xx
- AI가 실패해도 사연은 등록되고 사람 판결은 진행
- AI 판결 상태 `PENDING` / `READY` / `FAILED`를 DB에 저장, 스케줄러는 중단된 `PENDING`만 재처리
- 응답 형식과 개수가 다르면 실패 처리
  - 이유: 양자택일은 A, B 각 3개, 정도형은 6개. "기타"는 서버가 추가 (양자택일은 A, B에 각 1행, 정도형은 COMMON 1행. 쪽별 최대 개수에서 제외)
  - 판결: A/B 또는 0~10 + 요약 2~3줄
- 이유 생성은 계정당 하루 15회 (재생성 포함), 호출 기록을 DB에 저장. 월 사용 한도 설정
- 사연 수정은 첫 투표 전에만 가능
  - 제목, 판결 방식, 선택지, 설명 변경: 재검사, 확정한 이유 목록을 같은 요청으로 받아 교체, AI 판결 재생성
  - 카테고리, 기한만 변경: 바로 저장
- 본문만 전송, 계정 ID와 닉네임 미전송, 개인 식별 형식은 마스킹
- 요청, 응답 본문 로그 금지 (HTTP 클라이언트 디버그 로그 포함). 모델명과 프롬프트 버전 저장

## 7. 투표, 이벤트, 보상

### 투표

- 조작 수단과 관계없이 같은 값으로 저장, 수단만 함께 기록
- 패스는 투표로 세지 않고 기기 기준으로 기록, 결과 비공개, 포인트 없음
- 기타 의견은 사연별 랜덤 닉네임(계정 닉네임과 별개) + 고른 편만 표시. 공감, 답글 없음
- 정도형: 6~10 A쪽, 5 중립, 0~4 B쪽. 표시는 평균, 분포, 비율
- 다수/소수는 A쪽과 B쪽 표 수 비교(5점 제외), 같으면 "팽팽"

### 이벤트와 지표

- 서버 판단에 쓰는 기록은 DB, 화면 분석은 GA(클라이언트 전송, 수집 API 없음)
- 서버 이벤트는 원본과 같은 트랜잭션에 기록, 재전송은 1건으로 처리
- 사연이 삭제돼도 판정할 수 있게 필요한 값(카테고리, 시각, 고른 편, AI 판결값 등)을 이벤트에 저장
- 본문, 자유 입력, IP, 토큰은 기록 금지

### 보상 (수치는 설정값으로 관리)

- 포인트는 원장 방식. 기존 이력은 수정하지 않고, 계정에 연결된 투표에만 지급
- 처음 보너스(사연 +50, 판결 +30, 출석 +30)는 계정당 1회
- 사연 등록 포인트 +20, 하루 2건까지
- 판결 +5, 하루 10건 이후 +2, 하루 30건까지
- 상한 초과 시 적립 없이 안내. 동시 요청으로 넘지 않게 처리
- 사연 삭제 시 등록 포인트만 마이너스 행으로 회수
- 레벨은 누적 포인트 7단계, 내려가지 않음
- 뱃지(26종)는 이름, 힌트, 아이콘은 데이터, 조건은 코드. 로그인 계정 기준, 이벤트로 판정
  - 식별자는 시드에서 고정한 정수 id. 프론트가 id로 이미지를 매핑하고, 응답은 `{badgeId, name}`
  - 같은 뱃지는 (회원, 뱃지) PK와 INSERT IGNORE로 한 번만 지급
- 다수, 소수, AI, 균형 감각 뱃지는 마감 후 배치(10표 이상), 재실행해도 중복 지급 금지
- 연속 판결: 30분 이내 간격 5건, 방문당 1회
- 출석: 그날 로그인 상태의 첫 요청, 하루 1회
- 전문 읽고 판결 +2: 클라이언트의 `readFull`을 저장
- 공유 보상
  - 링크 복사 시 (공유자, 사연)당 랜덤 토큰 1개 발급, 비로그인 공유자는 익명 토큰
  - 토큰으로 들어온 투표마다 글쓴이 +2, 사연당 최대 +20
  - 글쓴이 기기의 투표, 공유자 본인의 투표는 제외
- 비로그인 첫 투표 후 30분 안에 로그인하면 계정당 1회 연결하고 소급 적립

## 8. 협업

- 브랜치: `main`(배포), `dev`(통합 확인), `feat/*`, `hotfix/*`
  - `feat/*`는 `main`에서 분기, 이름은 `feat/12-login`
  - `hotfix/*`는 `main`에서 분기해 `main` 병합 후 `dev`에도 반영
- 커밋: `type(#이슈번호): 설명` (`feat(#12): 카카오 로그인 추가`)
  - type: `feat`, `fix`, `docs`, `refactor`, `test`, `style`, `chore`, `ci`
  - `.githooks/commit-msg`가 로컬에서 형식을 검사. PR 제목(Squash 커밋 메시지)도 같은 형식
- 이슈 유형: 기능 개발(`feature`), 버그 수정(`bug`), 환경 설정(`chore`)
- 병합 흐름:
  - `feat` → `dev`: 직접 push 또는 merge (통합 확인용, PR 불필요). 사전 차단이 없으므로 push 전 로컬 `./gradlew build` 필수, CI는 push 후 실행
  - `feat` → `main`: **PR 필수, 리뷰 승인 필수**. Squash merge
  - `main` → `dev`: main 머지 후 dev에 반영 (싱크)
- 빌드, 테스트, `spotlessCheck` 통과 필수. `main` 직접 push 금지
- 1 이슈 = 1 PR = 1~2일 분량. 큰 기능은 하위 이슈로 분할. PR 본문에 `closes #12`
- 문제 해결 기록(원인, 해결, 검증)은 해당 이슈와 PR에 남기고, 설계에 영향을 주면 ADR 작성

### ERD, API 계약

- 담당자 승인 후 구현 시작. AI 도구가 만든 초안도 동일
- 기존 사용처가 깨지는 변경(삭제, 이름, 타입, URL, 제약, 관계)은 담당자(API는 FE 포함)와 먼저 합의
- 하위 호환 변경(선택 필드, nullable 컬럼, 인덱스)은 구현 PR에서 함께 수정하고 PR 설명에 명시

### 동시성 기능

- 대상: refresh 회전과 재사용 탐지, 투표 1표, 포인트와 하루 상한, 출석, 공유 보상 상한, 신고 3회 누적, 사연 수정과 첫 투표
- UNIQUE, 잠금, 원자적 갱신 중 방어 방식을 사람이 설계하고 PR에 기록
- 동시성 테스트가 없으면 병합하지 않음

### CodeRabbit

- 보조 리뷰이며 필수 체크가 아님
- `main` 대상 PR이 열리면 자동 리뷰 (Draft는 Ready 전환 시). 설정은 `.coderabbit.yaml`
- push마다 재리뷰하지 않음. 수정 사항을 모아 push한 뒤 `@coderabbitai review` 댓글로 재검토
- 지적은 검증 후 반영, 반영하지 않으면 PR에 사유 기록

## 9. 공통 기반

도메인 작업 전에 먼저 병합한다.

- `ApiResponse<T>`, `BusinessException(ErrorCode)` + `@RestControllerAdvice`
- `BaseEntity` (`@MappedSuperclass`, `createdAt`, `updatedAt`)
- 프로파일 `local` / `dev` / `prod`
- 로그는 stdout, 로컬은 텍스트, `dev`, `prod`는 JSON. 추적 ID는 Micrometer Tracing
- 로그 레벨: ERROR 알림 대상(Slack), WARN 비즈니스 예외, INFO 요청 요약
- `compose.yaml`(MySQL 8.4) + `spring-boot-docker-compose`
- Swagger UI는 `/api/swagger-ui.html`, JWT 인증 버튼 포함, `prod`에서 비활성
- Actuator는 `/actuator/health`만 외부 노출, liveness, readiness는 내부용

## 10. 코드

- DTO는 record, 이름은 동사 중심 (`CreatePollRequest`, `CastVoteRequest`)
- 변환은 응답 DTO의 `static from(entity)`
- `findXxx`는 Optional, `getXxx`는 없으면 예외
- Entity: setter 금지, 상태 변경은 의미 있는 메서드(`hide()`, `delete()`), 생성은 정적 팩토리
- 연관관계는 단방향 기본, 모두 `LAZY`
- Service는 `@Transactional(readOnly = true)`, 쓰기 메서드만 `@Transactional`
- Lombok은 `@Getter`, `@RequiredArgsConstructor`, `@NoArgsConstructor(access = PROTECTED)`만
- 포맷은 `spotlessApply`. 정적 분석(SonarCloud)은 MVP 이후

## 11. 테스트

| 대상 | 방식 |
| --- | --- |
| 도메인 로직 | JUnit 5 + AssertJ 단위 테스트, Mock 최소화 |
| Repository | `@DataJpaTest`, 커스텀 쿼리만 |
| Controller | `@WebMvcTest` |
| E2E | 핵심 시나리오만 `@SpringBootTest` (소셜 로그인, 외부 AI 제외) |

- DB가 필요한 테스트는 Testcontainers MySQL 8.4 (H2 사용 안 함)
- 모든 테스트가 `TestcontainersConfiguration`의 MySQL 컨테이너 하나와 DB를 공유한다
  - 테스트가 만든 데이터는 직접 지우거나 `@Transactional` 롤백으로 정리해 다른 테스트에 남기지 않는다
  - 고정 id를 넣거나 테이블 전체 건수, 전체 목록을 검증하면 `@BeforeEach`에서 `DatabaseCleaner.clean`을 호출한다. 시드 테이블(`level`, `nickname_word`, `badge`)은 지우지 않는다
  - 새 DB를 얻으려고 `@DirtiesContext`를 쓰지 않는다
  - 테스트에서는 스케줄링이 꺼져 있다(`vs.scheduling.enabled=false`). 스케줄 메서드는 테스트에서 직접 호출한다
- Mock 빈은 `@MockitoBean`
- 메서드명은 한글 + `ReplaceUnderscores`
- 시간은 `Clock` 주입
- 우선 대상: 정도형 집계, 다수/소수/팽팽, 포인트 상한, 다음 사연 순서, 결과 열람 권한
- 동시성 테스트 필수: 중복 투표, 보상 중복, 포인트 상한, 사연 하루 5건, AI 하루 15회, 공유 보상 상한, 출석, 신고 3회, 수정과 첫 투표 순서
- 커버리지는 Jacoco 측정부터, 안정되면 70% 게이트

## 미정

- 형태소 분석 라이브러리
- 신고 직후 신고자 화면 가림: 클라이언트 / 서버
- OpenAI Moderation API 사용 여부
- 일부 지표의 조회 위치
- 공유 링크 OG 처리 방식 (프론트 호스팅에 따라 결정)
