# 13-83 — 포인트 원장, 레벨, 출석

## 요구사항

- [x] 원장 적립 통로: 근거 이벤트(server_event)와 적립 사유별 포인트 행, 수치는 설정값
- [x] 레벨: 누적 포인트로 승급, 내려가지 않음
- [x] 출석: KST 날짜별 첫 인증 요청 +2, 자동 처리만 (별도 API 없음)
- [x] 가입 첫날 첫 출석 +30 합산(+32), 재가입 제한 회원은 +2
- [x] 연속 7일째 +15 한 번, 같은 연속의 14일째 없음, 끊긴 뒤 새 7일이면 다시
- [x] 가입 시 프로필 캐릭터 `img_profile`(1~9) 선택 입력, 없으면 1

## 전체 플랜

1. reward 원장: `PointAction`, `RewardProperties`, `PointLedger`, `Point`에 `now` 주입
2. activity: `ServerEvent.attended`, `ServerEventLog.recordAttendance`
3. reward 출석: `Attendance`, `AttendanceRepository`(존재 확인, INSERT IGNORE, 최근 7일), `AttendanceService implements AttendanceRecorder`
4. member 레벨: `PointsAccruedEvent` 리스너, 조건부 UPDATE로 올리기만
5. auth 연결: resolver 인증 성공 후 `attendToday`(예외는 로그만), 가입 트랜잭션에서 `attendOnSignup`
6. 가입 캐릭터: `KakaoSignupRequest.img_profile`, 서비스 검증, `registerKakaoMember` 파라미터
7. 테스트: 출석 규칙, 동시성, 레벨, resolver 예외, 가입 캐릭터

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `reward/AttendanceRecorder.java` | 출석 처리 공개 인터페이스 (신규) |
| `reward/PointsAccruedEvent.java` | 적립 후 누적 포인트 이벤트 (신규) |
| `reward/domain/{Point,PointAction,Attendance}.java` | `now` 주입, 적립 사유, 출석 엔티티 |
| `reward/service/{PointLedger,AttendanceService,RewardProperties}.java` | 적립, 출석, 수치 설정 (신규) |
| `reward/repository/AttendanceRepository.java` | 존재 확인, INSERT IGNORE, 최근 출석일 (신규) |
| `activity/ServerEventLog.java`, `activity/domain/ServerEvent.java`, `activity/service/ServerEventService.java` | 출석 이벤트 기록 |
| `member/service/LevelPromotionListener.java`, `member/repository/MemberRepository.java` | 레벨 승급 |
| `member/MemberQuery.java`, `member/service/MemberService.java` | 가입 캐릭터 파라미터 |
| `auth/controller/LoginUserArgumentResolver.java` | 자동 출석 호출 |
| `auth/service/KakaoAuthService.java`, `auth/dto/request/KakaoSignupRequest.java` | 가입일 출석, `img_profile` |
| `application.yaml` | `reward.points` 기본값 |

## 진행 상황

- [x] 원장 적립 통로와 서버 이벤트
- [x] 출석 서비스
- [x] 레벨 승급
- [x] auth 연결과 가입 캐릭터
- [x] 테스트
- [x] spotlessApply, build
- [x] 레벨 2~7 시드 (`V15__seed_levels.sql`), AI 테스트 픽스처가 Lv.7을 직접 넣던 부분은 시드된 Lv.1 사용으로 변경

## 진행 로그

| 시각 | 내용 |
|------|------|
| 2026-12-19 | 계획 승인, 구현 시작 |
| 2026-12-19 | 구현 완료. 동시성 테스트에서 데드락 발견: 대기 중인 출석 INSERT가 FK 검사로 회원 행 S 잠금 보유, 승자의 레벨 UPDATE(X 잠금)와 충돌. 레벨이 오를 때만 UPDATE하도록 수정 |
| 2026-12-19 | 레벨 2~7 시드 추가, 전체 build 통과 |

## 이어받기 안내

- 현재 단계: 구현 완료
- 다음 할 일: 후속은 리워드 2번 티켓(사연, 투표 포인트)
- 주의사항: reward는 auth, member를 참조하지 않음(Modulith 검사). 첫 출석 +30은 가입 트랜잭션에서만 지급. 레벨업 순간의 동시 출석은 여전히 데드락 가능(희생자는 무의미한 대기 요청이며 resolver가 로그만 남김)
- 관련 PR: #91
