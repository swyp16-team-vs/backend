# /vs:save $ARGUMENTS

현재 작업을 커밋한다. 푸시하지 않는다.

## 입력

- `$ARGUMENTS`: (선택) 커밋 메시지. 없으면 변경 내용에서 자동 생성

## 절차

1. `./gradlew spotlessApply`를 실행한다
2. `git status`로 변경 파일을 확인한다
3. 관련 파일만 `git add`한다. `.env`, 비밀값, 로그 파일은 제외
4. 커밋 메시지 형식: `type(#이슈번호): 설명`
   - type: feat, fix, docs, refactor, test, style, chore, ci
   - 이슈번호는 GitHub 이슈, 없으면 티켓 ID
5. 커밋한다
6. `.claude/docs/{TICKET}/PLAN.md`가 있으면 완료한 항목의 `[ ]`를 `[x]`로 바꾸고 진행 로그에 기록한다

## 주의

- `main`, `dev` 브랜치에서는 실행하지 않는다
- spotlessApply가 실패하면 원인을 수정한 뒤 다시 시도한다
