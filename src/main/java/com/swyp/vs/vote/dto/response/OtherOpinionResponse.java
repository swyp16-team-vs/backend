package com.swyp.vs.vote.dto.response;

import com.swyp.vs.vote.repository.OtherOpinionRepository.OpinionPreview;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

public record OtherOpinionResponse(String publicId, String side, String nickname, String body, OffsetDateTime createdAt) {

    public static OtherOpinionResponse from(OpinionPreview opinion) {
        return new OtherOpinionResponse(
                opinion.getOpinionId(),
                opinion.getSide(),
                opinion.getNickname(), // 조회 시점의 회원 닉네임, 비회원이면 "비회원" 이 들어온다.
                opinion.getBody(),
                opinion.getCreatedAt()
                .toInstant(ZoneOffset.UTC)
                .atZone(ZoneId.of("Asia/Seoul"))
                .toOffsetDateTime());
    }
}
