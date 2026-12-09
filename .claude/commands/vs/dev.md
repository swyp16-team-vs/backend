# /vs:dev $ARGUMENTS

dev에 통합하고, main으로 PR을 올린다.

## 입력

- `$ARGUMENTS`: (선택) PR 제목 보충 설명

## 절차

1. `./gradlew build`를 실행한다 (테스트, spotlessCheck 포함)
   - 실패하면 원인을 수정하고 `/vs:save`로 커밋한 뒤 다시 시도한다
2. 현재 브랜치를 origin에 push한다
3. `dev` 브랜치에 현재 브랜치를 merge한다 (통합 확인용, PR 불필요)
   - `git checkout dev && git pull origin dev && git merge {브랜치} && git push origin dev`
   - 충돌이 있으면 해결하고 push한다
   - 다시 feat 브랜치로 돌아온다
4. `main` 대상 PR을 만든다:
   - 제목: `type(#이슈번호): 설명` (Squash 커밋 메시지가 됨)
   - 본문: PR 템플릿(`.github/pull_request_template.md`) 사용, `closes #이슈번호` 포함
5. 뤼이도 티켓에 PR 링크를 기록한다
6. `.claude/docs/{TICKET}/PLAN.md` 진행 로그에 PR 생성을 기록한다

## 주의

- 빌드가 통과하지 않으면 PR을 만들지 않는다
- 이미 같은 브랜치의 main PR이 있으면 새로 만들지 않고 push만 한다
- dev merge는 통합 확인용이므로 실패해도 main PR 생성은 진행한다
