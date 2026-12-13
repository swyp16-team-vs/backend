package com.swyp.vs.member.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangeNicknameRequest(
        @NotBlank(message = "닉네임을 입력해주세요") @Size(max = 81, message = "닉네임은 81자 이하여야 합니다.")
        String nickname) {}
