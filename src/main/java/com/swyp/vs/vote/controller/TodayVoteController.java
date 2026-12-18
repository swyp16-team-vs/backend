package com.swyp.vs.vote.controller;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.vote.dto.response.TodayVoteResponse;
import com.swyp.vs.vote.service.TodayVoteQueryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class TodayVoteController {
    private final TodayVoteQueryService service;

    @GetMapping("/api/v1/votes/today")
    public ApiResponse<TodayVoteResponse> getToday(@LoginUser(optional = true) AuthenticatedMember member) {
        return ApiResponse.of(service.getToday());
    }
}
