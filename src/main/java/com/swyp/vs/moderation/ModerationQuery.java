package com.swyp.vs.moderation;

import java.util.List;

/** 다른 도메인이 입력 검사를 요청하는 통로 */
public interface ModerationQuery {

    /**
     * 사연 등록 전 검사. 욕설과 혐오 표현이면 {@code BusinessException}을 던진다.
     *
     * @param reasonBodies 글쓴이가 확정한 이유 선택지 문구 (순서가 오류 필드 이름에 쓰인다)
     */
    RegistrationCheck checkForRegistration(StoryText story, List<String> reasonBodies);

    /** 본문이 로그에 남지 않도록 toString을 가린다. */
    record StoryText(String title, String optionA, String optionB, String body) {

        @Override
        public String toString() {
            return "StoryText[]";
        }
    }

    record RegistrationCheck(boolean privacyWarning) {}
}
