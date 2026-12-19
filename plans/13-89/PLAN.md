# 13-89 — 사연, 투표 포인트

## 요구사항

- [x] 사연 등록: 첫 사연 +50(계정당 1회), 일반 등록 +20(하루 2건까지), 둘 다 충족하면 +70
- [x] 사연 삭제: 해당 사연의 일반 등록 포인트만 -20 회수, 회수해도 그날 +20 한도는 돌아오지 않음
- [x] 판결: 첫 판결 +30에 순번 기본점 합산(최소 +35), 하루 1~10번째 +5, 11~30번째 +2, 31번째부터 기본, 추가 모두 중단
- [x] 추가 보너스: 전문 읽기 +2, 이유 선택 +2, 기타 의견 +3
- [x] 연속 판결 +5: 회원 기준, 인접 간격 30분 이내 정확히 5건째, 자정 무관
- [x] 재가입 제한 회원은 첫 사연, 첫 판결 보너스 없음
- [x] 사연 등록 응답 `reward`(earnedPoints, levelUp, unlockedBadges=[]) 채움
- [x] 동시성: 등록, 투표는 회원 행 잠금(회원 → 사연), 삭제는 사연 잠금, 동시성 테스트

## 전체 플랜

1. reward: `PointAction` 추가, `RewardProperties.poll/vote`, `PointLedger.grant` 반환값, `PointRepository` 조회, `PointRewarder`/`PointRewardService`
2. activity: `ServerEvent.vote_id` 매핑, `voteSubmitted`, `pollDeleted`, `recordPollCreated` id 반환
3. poll: 등록 적립과 응답 reward, `MemberQuery.getLevelNumber`, 삭제 시 사연 잠금 후 회수
4. vote: 로그인 투표 회원 잠금, 근거 이벤트, 순번과 최근 시각 전달
5. 테스트: 사연, 삭제, 투표 포인트, 동시 투표, 동시 삭제, 등록과 투표 동시
6. spotlessApply, build

## 결정

- 포인트는 원본과 같은 트랜잭션에서 적립 (하루 순번 정확성, 재처리 배치 불필요). 명세의 재처리 방식은 따르지 않음
- 첫 보너스, 하루 상한은 회원 행 잠금 아래의 exists/count로 판정 (INSERT IGNORE 키 방식 불필요)
- 잠금 순서: 등록, 투표는 회원 행 → 사연 행. 삭제는 사연 행만 잠그고 회수 INSERT의 FK S 잠금만 회원에 건다(수정이 사연 잠금 뒤 별도 연결로 회원을 잠가, 회원을 먼저 잡으면 감지되지 않는 교착). 탈퇴와 삭제가 동시에 오면 InnoDB가 감지해 한쪽 롤백

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `reward/PointRewarder.java` | 사연, 투표 적립과 회수 공개 인터페이스 (신규) |
| `reward/domain/PointAction.java` | 사연, 투표 사유 |
| `reward/service/{PointRewardService,PointLedger,RewardProperties}.java` | 규칙, 반환값, 수치 |
| `reward/repository/PointRepository.java` | 첫 보너스, 하루 지급 건수, 사연별 지급 조회 |
| `activity/ServerEventLog.java`, `activity/domain/ServerEvent.java`, `activity/service/ServerEventService.java` | 투표, 삭제 이벤트 |
| `poll/service/{PollRegistrar,PollCreateService,PollDeleteService}.java`, `poll/dto/response/CreatePollResponse.java` | 등록 적립, 응답, 회수 |
| `member/MemberQuery.java`, `member/service/MemberService.java` | 레벨 조회 |
| `vote/service/VoteSubmissionService.java`, `vote/repository/VoteRepository.java` | 회원 잠금, 투표 적립 |
| `application.yaml` | `reward.points.poll/vote` |

## 진행 상황

- [x] reward 규칙과 공개 인터페이스
- [x] activity 이벤트
- [x] poll 등록, 삭제
- [x] vote 투표
- [x] 테스트 (`PollPointTest` 10개, `VotePointTest` 9개)
- [x] spotlessApply, build (587개 통과)

## 진행 로그

| 시각 | 내용 |
|------|------|
| 2026-12-19 | 티켓 시작, 이슈 #92, 브랜치 `feat/92-poll-vote-points` |
| 2026-12-19 | 계획 승인, 구현 시작 |
| 2026-12-19 | 구현과 포인트 테스트 완료. 기존 `PollDeleteServiceTest`는 회수 의존을 mock, `PollCreateServiceTest`는 reward 기대값을 70으로 갱신(보상 연결) |
| 2026-12-19 | 전체 build: 585 통과, VoteOtherOpinionTest 2개가 컨테이너 기동 실패로 실패 (원인은 아래) |
| 2026-12-19 | 삭제 잠금을 사연 먼저로 변경(수정과의 감지되지 않는 교착 방지) |
| 2026-12-19 | build 실패 원인: 테스트 컨텍스트마다 MySQL 컨테이너가 떠 Docker 비동기 I/O 한도 초과(25개). 새 테스트가 기존 컨텍스트를 공유하도록 `MutableClockConfig` 분리, mock 필드 정렬(23개로 복귀). 전체 build 통과 |
| 2026-12-19 | 커밋 `1cf9dbf` feat(#92): 사연, 투표 포인트 적립과 삭제 회수 |
| 2026-12-19 | push, dev 통합(13-83 squash 전 커밋과 add/add 충돌, feat 쪽으로 해결, 자동 병합으로 중복된 recordAttendance 제거), main PR #95 생성 |
| 2026-12-19 | 리뷰 반영: 삭제 회수액을 설정값 대신 원장의 실제 지급액으로 변경. 나머지 리뷰 4건(삭제와 탈퇴 교착, streak-count 조회 수, 자기 사연 투표와 수정, 테스트 실제 시계)은 필수가 아니라 미반영 |

## 다음 티켓 대비

- 13-91 공유 유입 +2: 한 트랜잭션에서 회원 행 두 개(투표자, 글쓴이)를 잠가야 하면 member id 오름차순으로, 사연 잠금보다 먼저 잡는다(교차 투표 데드락 방지)
- 13-90 뱃지: `RewardResponse.unlockedBadges`를 채움

## 이어받기 안내

- 현재 단계: 구현 완료, main PR 리뷰 대기 (계획 문서 보관)
- 다음 할 일: 리뷰 반영, 병합 후 /vs:done
- 주의사항: reward는 auth, member, poll, vote를 참조하지 않음. 트랜잭션 안에서 중복 예외를 잡지 않음. 등록, 투표는 회원 → 사연 잠금 순서, 삭제는 사연만 잠금. 테스트 컨텍스트를 새로 만들면 MySQL 컨테이너가 늘어 Docker 비동기 I/O 한도(약 24개)에 걸림. 기존 설정을 재사용할 것
- 관련 PR: #95
