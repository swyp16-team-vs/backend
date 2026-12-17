package com.swyp.vs.moderation.controller;

import com.swyp.vs.common.ratelimit.RateLimited;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.moderation.dto.request.TextCheckRequest;
import com.swyp.vs.moderation.dto.response.TextCheckResponse;
import com.swyp.vs.moderation.service.ModerationService;
import com.swyp.vs.moderation.service.ModerationService.FieldText;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 공개 API. 비용이 드는 AI 검사는 하지 않고 욕설과 개인정보 형식만 확인한다. */
@RestController
@RequestMapping("/api/v1/moderation")
@RequiredArgsConstructor
public class ModerationController {

    private final ModerationService moderationService;

    @PostMapping("/text-checks")
    @RateLimited("text-check")
    public ApiResponse<TextCheckResponse> check(@Valid @RequestBody TextCheckRequest request) {
        var texts = request.texts().stream()
                .map(item -> new FieldText(item.field(), item.text()))
                .toList();
        return ApiResponse.of(TextCheckResponse.from(moderationService.check(texts)));
    }
}
