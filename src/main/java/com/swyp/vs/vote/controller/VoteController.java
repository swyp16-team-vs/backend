package com.swyp.vs.vote.controller;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.vote.dto.request.SubmitVoteRequest;
import com.swyp.vs.vote.dto.response.VoteResultResponse;
import com.swyp.vs.vote.service.VoteSubmissionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/polls/{slug}/votes")
public class VoteController {

    private final VoteSubmissionService voteSubmissionService;

    @PostMapping
    public ResponseEntity<ApiResponse<VoteResultResponse>> submit(
            @PathVariable("slug") String slug,
            @LoginUser(optional = true, requireOrigin = true) AuthenticatedMember member,
            @CookieValue(name = "visitor_id", required = false) String visitorId,
            @Valid @RequestBody SubmitVoteRequest request) {
        VoteResultResponse result = voteSubmissionService.submit(slug, member, visitorId, request);

        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(result));
    }
}
