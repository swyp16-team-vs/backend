package com.swyp.vs.vote.controller;

import static com.swyp.vs.vote.exception.VoteErrorCode.VOTE_VOTER_KEY_REQUIRED;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.auth.VisitorContext;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.common.ratelimit.RateLimited;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.vote.dto.request.SubmitVoteRequest;
import com.swyp.vs.vote.dto.response.VoteResultResponse;
import com.swyp.vs.vote.service.VoteSubmissionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/polls/{slug}/votes")
public class VoteController {

    private final VoteSubmissionService voteSubmissionService;

    @PostMapping
    @RateLimited("vote")
    public ResponseEntity<ApiResponse<VoteResultResponse>> submit(
            @PathVariable("slug") String slug,
            @LoginUser(optional = true, requireOrigin = true) AuthenticatedMember member,
            @RequestAttribute(VisitorContext.ATTRIBUTE) VisitorContext visitor,
            @Valid @RequestBody SubmitVoteRequest request) {

        // 처음 발급한 쿠키가 브라우저를 거쳐 돌아오기 전까지 투표 저장을 시작하지 않는다.
        if (!visitor.hadValidCookie()) {
            throw new BusinessException(VOTE_VOTER_KEY_REQUIRED);
        }
        VoteResultResponse result = voteSubmissionService.submit(slug, member, visitor.deviceId(), request);

        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(result));
    }
}
