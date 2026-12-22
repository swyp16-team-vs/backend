# 13-103 — 혼합 부하에서 사연 상세 조회와 투표 결과 집계 개선

GitHub 이슈 #109, 브랜치 `test/13-103-load-vote`

## 요구사항

- [x] 로컬의 단일 사연에 60초 동안 초당 방문 80회를 예약한다. 60회는 상세 조회만, 20회는 조회 후 투표까지 수행하며 각 그룹의 신규·재방문 비율은 50:50으로 설정한다.
- [x] 신규·재방문 각각 상세 GET 2,400건이 모두 HTTP 200이고, 신규 방문자의 쿠키 발급률이 100%이며 미시작 방문이 0회인지 확인한다.
- [x] 각 그룹에서 투표 POST 600건이 모두 HTTP 201이고 성공한 POST의 p95가 각각 200ms 이하인지 확인한다. 두 그룹의 성공 응답 합계와 실제 득표 증가량을 대조한다.

## 결정 사항

- 상세 GET은 총득표만 사용하므로 전용 함수 `countVotes(pollId)`에서 `COUNT(*)`만 실행한다. 목록은 점수 합계도 사용하므로 기존 `tally()`를 유지한다.
- 투표 결과는 `GROUP BY decisionValue`로 집계한다. 호출부가 `countsByScore[row.getDecisionValue()] = row.getVoteCount()`로 점수별 위치에 저장하므로 `ORDER BY decisionValue`를 제거한다.
- 사연 행 잠금을 유지하고 `vote(poll_id, decision_value)` 인덱스를 추가한다. 사연을 좁힌 뒤 선택값을 집계하는 쿼리에 맞춘 구성이다. 투표 저장 시 인덱스 항목도 추가되며, 조회 시에는 해당 사연의 표를 계속 센다.

## 변경 파일

| 파일 | 변경 내용 |
|------|----------|
| `poll/PollVoteReader.java`, `vote/service/PollVoteQueryService.java` | 총득표 전용 조회 계약과 구현 추가 |
| `poll/service/PollBrowseService.java` | 상세 응답의 voteCount를 전용 함수로 조회 |
| `vote/repository/VoteRepository.java` | 선택값별 득표 집계에서 정렬 제거 |
| `src/main/resources/db/migration/V20__index_vote_by_poll_and_decision.sql` | 사연 ID·선택값 복합 인덱스 추가 |

Java 경로는 `src/main/java/com/swyp/vs/` 기준이다.

## 진행 상황

- [x] 쿠키 준비와 본 부하 구간을 분리하고 신규·재방문별 요청 수와 지연을 측정했다.
- [x] 시작 득표 23,033표 조건에서 상세 GET의 전체 득표 집계와 사연 잠금 보유 중 실행되는 POST의 선택값별 집계를 확인했다.
- [x] 조회 함수 분리, 정렬 제거, 복합 인덱스 추가 후 같은 시작 득표와 목표 부하로 재측정했다.

## 이어받기 안내

- 현재 단계 — 최종 혼합 부하 1회에서 목표 처리량과 투표 지연 기준을 충족했다.
- 다음 할 일 — 다른 부분에서의 부하테스트 및 최적화를 진행한다.
- 주의사항 — p95 200ms 기준은 성공한 투표 POST에 적용한다. 상세 GET 지연과 Hikari 대기는 관측 지표다. 전후 수치는 세 변경을 함께 적용한 결과로, 개별 변경의 효과는 분리 측정하지 않았다.
- 관련 PR — #111. 연결 이슈 #109.
