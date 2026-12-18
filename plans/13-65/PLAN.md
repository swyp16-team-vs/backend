# 13-65 — 공유 토큰 발급 API

GitHub: #67 / 브랜치: `feat/67-share-token`

## 요구사항

- [x] `POST /api/v1/polls/{slug}/share-tokens` (공개, Authorization 있으면 검증 후 회원 기록, 무효/만료 401)
- [x] 사연 없음 404 `POLL_NOT_FOUND`, 삭제 404 `POLL_DELETED`, 숨김/검수 대기 404 `POLL_HIDDEN`
- [x] 공유자 기기(visitor_id) 필수 기록, 로그인이면 회원도 기록 (쿠키 없으면 임시 400)
- [x] 로그인: 회원 기준 조회 → 없으면 기기 기준. 기기 토큰이 비로그인 발급이면 회원 연결. 다른 회원 토큰이면 그대로 반환(연결, 뱃지 없음)
- [x] 비로그인: 기기 기준 조회만
- [x] 없으면 SecureRandom 토큰 저장, 동시 요청은 UNIQUE `(poll, member)`, `(poll, device)`로 하나만
- [x] 응답 `{ token, unlockedBadges: [] }` (리워드 구현 전까지 빈 배열)
- [x] 순간 요청 제한 대상 (수치 미정) (`share-token` 키, 기본값 30회/분)
- `ShareLinkQuery`는 투표 기능(#57)에서 작업 (문제점은 추후 재검토)

## 결정 사항

- 기기 없음(visitor_id 쿠키 없음): 400 반환, #63 병합 후 자연 해소
- 선택적 인증: #57 브랜치(ef3051f)의 `LoginUser.optional()`과 리졸버 변경을 그대로(동일 내용) 가져와 병합 충돌 방지

## 작업 후 재검토

- [ ] 선택적 인증: #57 브랜치와 `LoginUser`, `LoginUserArgumentResolver` 변경이 동일한지, 병합 순서에 따른 충돌 여부 확인
- [ ] 기기 없음 400 처리: #63 병합 후 제거 가능 여부 확인
- [ ] 첫 공유 뱃지: 리워드 구현 시 "새 발급 또는 회원 연결"일 때만 처리하도록 서비스 결과에 구분 추가
- [ ] `ShareLinkQuery` 문제점 (익명 토큰 귀속 제외, 공유자 기기 id 누락, 구체 클래스)

## 전체 플랜

1. #57 브랜치의 선택적 인증 변경을 같은 내용으로 가져와 커밋
2. `ShareLink` 엔티티, `ShareLinkRepository` (회원 연결은 `sharer_member_id IS NULL` 조건부 UPDATE)
3. `ShareTokenService`: TransactionTemplate으로 처리, UNIQUE 위반 시 새 트랜잭션에서 한 번 재처리
4. `ShareTokenController`: `@LoginUser(optional = true)`, `@VisitorDevice`, `@RateLimited("share-token")`
5. 서비스 통합 테스트(동시성 3종 포함), 컨트롤러 테스트

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `common/auth/LoginUser.java` | `optional()` 추가 (#57과 동일) |
| `auth/controller/LoginUserArgumentResolver.java` | 헤더 없으면 비회원(null) 허용 (#57과 동일) |
| `poll/domain/ShareLink.java` | 공유 링크 엔티티, `RandomIds` 토큰 |
| `poll/repository/ShareLinkRepository.java` | 회원, 기기 기준 조회, 조건부 회원 연결 |
| `poll/service/ShareTokenService.java` | 발급, 재사용, 연결, 경합 재처리 |
| `poll/dto/response/ShareTokenResponse.java` | `token`, `unlockedBadges` |
| `poll/controller/ShareTokenController.java` | `POST /api/v1/polls/{slug}/share-tokens` |
| `test/.../ShareTokenServiceTest.java` | 규칙, 상태 404, 동시성 테스트 (커밋 데이터 정리) |
| `test/.../ShareTokenControllerTest.java` | 비로그인, 로그인, 오류 응답 |

## 진행 상황

- [x] 선택적 인증 (fedccd3)
- [x] 공유 토큰 발급 API와 테스트 (9117cf8)
- [ ] 실제 리졸버 경로 통합 테스트 (무효 토큰 401, 쿠키 없음 400) — 선택

## 진행 로그

| 시각 | 내용 |
|------|------|
| 2026-12-17 | 티켓 시작, 이슈 #67, 브랜치 생성 |
| 2026-12-17 | 선택적 인증, 공유 토큰 발급 API 커밋. build 통과 |
| 2026-12-17 | feat 브랜치 push. dev merge는 main과 dev의 #51 변경 충돌(V13, MemberController)로 중단. |
| 2026-12-18 | PR #68 생성. CodeRabbit 리뷰 5건 검토, 필수 아님으로 판단해 미반영 (재시도 중 두 번째 UNIQUE 충돌 시 500은 드문 3중 경합이고 재요청으로 회복) |

## 이어받기 안내

- 현재 단계: 구현 완료, PR #68 리뷰 중 (미병합)
- 다음 할 일: PR #68 병합, "작업 후 재검토" 항목 확인
- 주의사항: `origin/feat/13-62-vote`(#57, #63)에 `poll/ShareLinkQuery`, `@LoginUser(optional)`, VisitorIdFilter가 이미 있음
- 관련 PR: #68
