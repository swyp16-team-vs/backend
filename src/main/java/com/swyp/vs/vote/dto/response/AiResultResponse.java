package com.swyp.vs.vote.dto.response;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AiResultResponse(Integer score, String side, String body) {
    // 양자택일 -> A=10 B=0 -> SIDE
    // 정도형 0~10 -> SCORE
    public static AiResultResponse from(String judgeType, int decisionValue, String body) {
        return switch (judgeType) {
            case "SCALE" -> {
                if (decisionValue < 0 || decisionValue > 10) {
                    throw new IllegalArgumentException("정도형 AI 판결값은 0~10이어야 합니다.");
                }
                yield new AiResultResponse(decisionValue, null, body);
            }
            case "BINARY" -> {
                String side = switch (decisionValue) {
                    case 10 -> "A";
                    case 0 -> "B";
                    default -> throw new IllegalArgumentException("양자택일형 AI 판결값은 0 또는 10이어야 합니다.");
                };
                yield new AiResultResponse(null, side, body);
            }
            default -> throw new IllegalArgumentException("지원하지 않는 사연 유형: " + judgeType);
        };
    }
}
