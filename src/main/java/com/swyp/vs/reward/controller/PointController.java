package com.swyp.vs.reward.controller;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.reward.dto.response.ClaimedPointToastsResponse;
import com.swyp.vs.reward.service.PointToastService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/rewards/me/points")
public class PointController {

    private final PointToastService pointToastService;

    /** 아직 띄우지 않은 적립 토스트를 적립마다 한 번만 수령한다. */
    @PostMapping("/toasts/claim")
    public ResponseEntity<ApiResponse<ClaimedPointToastsResponse>> claimToasts(@LoginUser AuthenticatedMember member) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(pointToastService.claimToasts(member.memberId())));
    }
}
