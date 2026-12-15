package com.swyp.vs.poll.controller;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.poll.dto.response.AiVerdictRetryResponse;
import com.swyp.vs.poll.service.AiVerdictRetryService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/polls")
@RequiredArgsConstructor
public class AiVerdictRetryController {

    private final AiVerdictRetryService retryService;

    @PostMapping("/{slug}/ai-verdict/retries")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ApiResponse<AiVerdictRetryResponse> retry(@LoginUser AuthenticatedMember member, @PathVariable String slug) {
        return ApiResponse.of(retryService.retry(member.memberId(), slug));
    }
}
