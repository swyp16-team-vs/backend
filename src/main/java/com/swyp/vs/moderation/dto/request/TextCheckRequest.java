package com.swyp.vs.moderation.dto.request;

import com.swyp.vs.common.validation.CodePoints;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 검사할 문장이 로그에 남지 않도록 toString을 가린다. */
public record TextCheckRequest(
        @NotNull @Size(min = 1, max = 10, message = "1개 이상 10개 이하로 보내 주세요.")
        List<@NotNull @Valid Item> texts) {

    @Override
    public String toString() {
        return "TextCheckRequest[]";
    }

    public record Item(
            @NotNull @CodePoints(min = 1, max = 50) String field,
            @NotNull @CodePoints(min = 1, max = 3000) String text) {

        @Override
        public String toString() {
            return "Item[]";
        }
    }
}
