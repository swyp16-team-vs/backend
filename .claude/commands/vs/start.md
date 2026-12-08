# /vs:start $ARGUMENTS

티켓 작업을 시작한다. 뤼이도 MCP가 연결되어 있으면 티켓을 조회하거나 생성한다.

## 입력

- `$ARGUMENTS`: `{티켓ID} "{요약}"` 또는 `"{요약}"` (새 티켓)
- 예: `/vs:start VS-12 "카카오 로그인 구현"`, `/vs:start "카카오 로그인 구현"`

## 절차

1. AGENTS.md와 CONVENTIONS.md에서 작업 관련 섹션을 읽는다
2. 티켓 처리:
   - 티켓 ID가 있으면 뤼이도에서 조회하여 요구사항을 확인한다
   - 없으면 뤼이도에 새 티켓을 생성한다 (제목: 요약, 설명: 빈 칸)
   - 새 티켓 생성 시 반드시 `project_id`를 지정한다:
     - Backend 저장소: `ypw5uvHfEVgRYY6HsTG7B` (Backend 개발)
     - Frontend 저장소: `JziZ_CCD7G4i0DkMIFsnF` (Frontend 개발)
   - 뤼이도 MCP가 없으면 티켓 ID를 수동으로 받는다
3. GitHub 이슈가 있으면 번호를 확인한다
4. `main` 브랜치 최신을 pull한 뒤 `feat/{이슈번호}-{slug}` 브랜치를 만든다 (이슈 없으면 티켓ID 사용)
5. `.claude/docs/{TICKET}/PLAN.md`를 `.claude/templates/PLAN.md` 기준으로 생성한다
6. plan 모드에 들어가 구현 계획을 세운다
7. 사람이 승인하면 PLAN.md의 모든 섹션을 채우고 뤼이도 티켓을 "진행 중"으로 변경한다
8. 구현을 시작한다

## 주의

- ERD, API 계약이 승인되지 않은 엔티티나 Controller는 만들지 않는다
- 동시성 기능은 방어 방식이 결정된 것만 구현한다
- 명세가 없거나 충돌하면 질문한다
