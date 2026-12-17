package com.swyp.vs.poll.controller;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.poll.domain.MyPollStatus;
import com.swyp.vs.poll.dto.response.MyPollCardResponse;
import com.swyp.vs.poll.dto.response.MyPollDetailResponse;
import com.swyp.vs.poll.dto.response.MyPollPage;
import com.swyp.vs.poll.service.MyPollService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 로그인. 본인 사연만 조회한다. */
@RestController
@RequestMapping("/api/v1/members/me/polls")
@RequiredArgsConstructor
public class MyPollController {

    private final MyPollService myPollService;

    @GetMapping
    public ApiResponse<List<MyPollCardResponse>> getMyPolls(
            @LoginUser AuthenticatedMember member,
            @RequestParam(required = false) MyPollStatus status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "10") @Min(1) @Max(20) int size) {
        MyPollPage result = myPollService.getMyPolls(member.memberId(), status, page, size);
        return ApiResponse.of(result.items(), result.meta());
    }

    @GetMapping("/{slug}")
    public ApiResponse<MyPollDetailResponse> getMyPoll(
            @LoginUser AuthenticatedMember member, @PathVariable String slug) {
        return ApiResponse.of(myPollService.getMyPoll(member.memberId(), slug));
    }
}
