package com.swyp.vs.vote.dto.response;

import com.swyp.vs.vote.repository.OtherOpinionRepository.OpinionPreview;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

public record OtherOpinionResponse(
        String publicId, String side, String nickname, String body, OffsetDateTime createdAt) {

    public static OtherOpinionResponse from(OpinionPreview opinion) {

        Long number = opinion.getJurorNumber();
        return new OtherOpinionResponse(
                opinion.getOpinionId(),
                opinion.getSide(),
                number == null ? opinion.getNickname() : "배심원" + number,
                opinion.getBody(),
                opinion.getCreatedAt()
                        .toInstant(ZoneOffset.UTC)
                        .atZone(ZoneId.of("Asia/Seoul"))
                        .toOffsetDateTime());
    }
}
