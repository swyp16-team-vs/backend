# 13-109 — jwt 설정을 JwtProperties 로 통합

GitHub 이슈 # , 브랜치 `refactor/13-109-jwt-properties`

## 요구사항

- 현재: jwt 설정만 @Value 로 바인딩, 검증하고 있다. (JwtAccessTokenIssuer)
- [x] jwt 설정도 다른 auth 설정처럼 @Validated 를 통해 검증 및 주입한다.
- [x] JwtProperties 에서 설정 바인딩, 검증 -> JwtAccessTokenIssuer

## 결정 사항
- 검증 규칙은 현재 생성자에 있는 Secret 필수 여부, Base64 형식, 디코딩 후 최소 32바이트, Issuer 필수 여부, Access Token TTL 양수 여부만 적용한다.
- 검증 책임은 JwtProperties로 옮기고, JwtAccessTokenIssuer는 encoder와 decoder 구성 및 토큰 처리를 담당한다.

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `src/main/java/com/swyp/vs/auth/config/JwtProperties.java` | `auth.jwt` 바인딩과 기존 검증 규칙 추가 |
| `src/main/java/com/swyp/vs/auth/service/jwt/JwtAccessTokenIssuer.java` | `JwtProperties` 생성자 주입, 설정 검증 코드 제거, issuer와 TTL 필드 유지 |
| `src/test/java/com/swyp/vs/auth/config/AuthConfigurationTest.java` | `JwtProperties` 등록 및 JWT 설정 검증 테스트 보완 |

## 진행 상황

- [x] JwtProperties 추가
- [x] JwtAccessTokenIssuer 주입 방식

