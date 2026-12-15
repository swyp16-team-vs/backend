package com.swyp.vs.ai;

/** 다른 도메인이 외부 AI를 호출하는 통로. 입력의 개인정보 형식은 구현이 마스킹해 보낸다. */
public interface AiTextClient {

    /** 스키마를 따르는 JSON 문자열을 돌려준다. 실패하면 {@link AiCallException}을 던진다. */
    String generateJson(AiPrompt prompt);

    /** 결과에 함께 저장할 모델명 */
    String model();
}
