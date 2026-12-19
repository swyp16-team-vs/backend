## 13-95 — 목록 카드와 상세 상단의 판결 비율 통일
연관 이슈 #96
PR #97

## 요구사항
- 공개 목록과 내 사연 목록 카드에 상세 상단과 같은 10점 기준 판결 비율을 표시한다.
- 기존 응답 필드 result.aCount, result.bCount에 A와 B의 몫을 담고, voteCount에는 전체 투표 수를 담는다.
- 결과가 비공개인 카드와 투표가 0건인 카드는 result: null을 반환한다.

## 문제 상황과 원인
4명이 A 기준으로 7, 7, 2, 1점을 제출한 사연에서 목록에는 50:50, 상세 상단에는 4:6이 표시됐다. 
목록은 5점 초과·미만을 집계해 A편 2명, B편 2명을 반환했다. 
상세 상단은 점수 합계 17을 투표 수 4로 나누고 반올림해 A의 몫을 4로 계산했다. 
목록 응답의 편별 인원수만으로는 이 평균을 구할 수 없었다.

## 설계 판단 
JudgmentRatio.from(scoreSum, totalVotes)에서 A를 평균 점수의 반올림 값으로, B를 10 - A로 계산한다. 투표 제출, 결과 재조회, 목록 카드가 이 함수를 공유한다.
상세는 그래프를 위해 이미 조회한 점수별 득표 분포에서 점수 합계를 구한다. 목록은 기존 일괄 조회 쿼리에서 사연별 COUNT(*)와 SUM(decision_value)만 가져온다. 중립인 5점도 투표 수와 점수 합계에 포함한다.
변경 파일
| 파일 | 변경 내용 |
|---|---|
| `poll/JudgmentRatio.java` | 10점 기준 A·B 비율 계산을 담당한다. |
| `vote/dto/response/HumanResultResponse.java` | 정도형은 점수 합계, 양자택일형은 A 득표 수 × 10을 공통 함수에 전달한다. |
| `vote/service/PollVoteQueryService.java`, `poll/VoteTally.java` | 목록 조회에 필요한 전체 투표 수와 점수 합계를 사연별로 반환한다. |
| `poll/dto/response/PollCardResult.java` | 0표이면 `null`을 반환하고, 투표가 있으면 계산 결과를 `aCount`, `bCount`에 담는다. |
| `PollCardResponse.java`, `MyPollCardResponse.java` | 공개 목록과 내 사연 목록에 같은 카드 결과를 사용한다. 공개 목록은 기존 비공개 조건을 유지한다. |

 
