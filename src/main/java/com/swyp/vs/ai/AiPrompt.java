package com.swyp.vs.ai;

import java.util.Map;

/**
 * @param instructions 서버가 작성한 지시문. 마스킹하지 않는다.
 * @param input 사용자가 작성한 내용. 마스킹해 보낸다.
 * @param schemaName 응답 형식 이름
 * @param schema 응답이 따라야 하는 JSON Schema
 */
public record AiPrompt(String instructions, String input, String schemaName, Map<String, Object> schema) {

    /** 본문이 로그에 남지 않게 한다. */
    @Override
    public String toString() {
        return "AiPrompt[" + schemaName + "]";
    }
}
