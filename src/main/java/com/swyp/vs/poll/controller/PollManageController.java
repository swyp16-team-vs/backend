package com.swyp.vs.poll.controller;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.ratelimit.RateLimited;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.poll.dto.request.EditPollRequest;
import com.swyp.vs.poll.dto.response.EditPollResponse;
import com.swyp.vs.poll.service.PollDeleteService;
import com.swyp.vs.poll.service.PollEditService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 글쓴이 본인의 사연 관리. 로그인이 필요하다. */
@RestController
@RequestMapping("/api/v1/polls/{slug}")
@RequiredArgsConstructor
public class PollManageController {

    private final PollEditService pollEditService;
    private final PollDeleteService pollDeleteService;

    /** 보낸 항목만 고친다. 같은 값으로 다시 보내도 revision과 AI 호출이 반복되지 않는다. */
    @PatchMapping
    @RateLimited("poll-edit")
    public ApiResponse<EditPollResponse> editPoll(
            @LoginUser AuthenticatedMember member,
            @PathVariable String slug,
            @Valid @RequestBody EditPollRequest request) {
        return ApiResponse.of(pollEditService.edit(member.memberId(), slug, request));
    }

    /** 이미 삭제된 사연도 204로 응답한다. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePoll(@LoginUser AuthenticatedMember member, @PathVariable String slug) {
        pollDeleteService.delete(member.memberId(), slug);
    }
}
