package com.swyp.vs.vote.dto.request;

import com.swyp.vs.vote.domain.InputMode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// 투표 제출 시 요청 DTO
public record SubmitVoteRequest(
        @NotNull InputMode inputMethod,

        @Pattern(regexp = "A|B") // A 혹은 B 만
        String side,

        @Min(0) @Max(10) Integer score,

        // 이유 선택지들
        List<@NotNull @Size(min = 22, max = 22) String> reasonPublicIds,

        // 직접 쓴 기타 의견
        @Size(min = 10, max = 1000) String otherOpinion,

        @NotNull Boolean fullRead, // 보상

        String ref // 토큰
        ) {
    public SubmitVoteRequest {
        reasonPublicIds =
                reasonPublicIds == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(reasonPublicIds));

        if (otherOpinion != null) {
            otherOpinion = otherOpinion.strip();
        }
    }
}
