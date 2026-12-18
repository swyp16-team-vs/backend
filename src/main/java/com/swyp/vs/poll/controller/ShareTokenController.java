package com.swyp.vs.poll.controller;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.auth.VisitorContext;
import com.swyp.vs.common.ratelimit.RateLimited;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.poll.dto.response.ShareTokenResponse;
import com.swyp.vs.poll.service.ShareTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 공개 API. Authorization 헤더가 있으면 검증해서 회원으로 기록하고, 없으면 기기로만 기록한다.
 * visitor_id 쿠키가 없으면 방문자 필터가 새로 발급한 기기로 기록한다.
 */
@RestController
@RequestMapping("/api/v1/polls")
@RequiredArgsConstructor
public class ShareTokenController {

    private final ShareTokenService shareTokenService;

    @PostMapping("/{slug}/share-tokens")
    @RateLimited("share-token")
    public ApiResponse<ShareTokenResponse> issue(
            @PathVariable String slug,
            @LoginUser(optional = true) AuthenticatedMember member,
            @RequestAttribute(VisitorContext.ATTRIBUTE) VisitorContext visitor) {
        Long memberId = member == null ? null : member.memberId();
        return ApiResponse.of(shareTokenService.issue(slug, memberId, visitor.deviceId()));
    }
}
