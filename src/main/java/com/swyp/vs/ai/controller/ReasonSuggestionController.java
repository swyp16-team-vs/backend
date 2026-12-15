package com.swyp.vs.ai.controller;

import com.swyp.vs.ai.dto.request.ReasonSuggestionRequest;
import com.swyp.vs.ai.dto.response.ReasonSuggestionResponse;
import com.swyp.vs.ai.service.ReasonSuggestionService;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.response.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/ai")
@RequiredArgsConstructor
public class ReasonSuggestionController {

    private final ReasonSuggestionService reasonSuggestionService;

    @PostMapping("/reason-suggestions")
    public ApiResponse<ReasonSuggestionResponse> suggest(
            @LoginUser AuthenticatedMember member, @Valid @RequestBody ReasonSuggestionRequest request) {
        return ApiResponse.of(reasonSuggestionService.suggest(member.memberId(), request));
    }
}
