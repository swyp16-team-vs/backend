package com.swyp.vs.reward.controller;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.reward.dto.response.ClaimedToastsResponse;
import com.swyp.vs.reward.dto.response.MyBadgesResponse;
import com.swyp.vs.reward.service.BadgeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/rewards/me/badges")
public class BadgeController {

    private final BadgeService badgeService;

    /** 마이페이지 뱃지 컬렉션. 확인, 토스트 상태는 바꾸지 않는다. */
    @GetMapping
    public ResponseEntity<ApiResponse<MyBadgesResponse>> getMyBadges(@LoginUser AuthenticatedMember member) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(badgeService.getMyBadges(member.memberId())));
    }

    /** 뱃지 전체 보기를 누르면 미확인 뱃지를 모두 확인 처리한다. */
    @PostMapping("/seen")
    public ResponseEntity<Void> markAllSeen(@LoginUser AuthenticatedMember member) {
        badgeService.markAllSeen(member.memberId());
        return ResponseEntity.noContent().build();
    }

    /** 획득 토스트 표시권을 뱃지당 한 번만 수령한다. */
    @PostMapping("/toasts/claim")
    public ResponseEntity<ApiResponse<ClaimedToastsResponse>> claimToasts(@LoginUser AuthenticatedMember member) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(badgeService.claimToasts(member.memberId())));
    }
}
