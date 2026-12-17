package com.swyp.vs.member.dto.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record ChangeProfileImageRequest(
        @JsonProperty("img_profile") @NotNull @Min(1) @Max(9)
        Integer imgProfile) {}
