package com.swyp.vs.member.controller;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.member.dto.request.ChangeNicknameRequest;
import com.swyp.vs.member.dto.request.ChangeProfileImageRequest;
import com.swyp.vs.member.dto.response.*;
import com.swyp.vs.member.service.MemberService;
import com.swyp.vs.member.service.NicknameService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/members")
public class MemberController {
    private final NicknameService nicknameService;
    private final MemberService memberService;
    /**
     * 로그인한 회원에게 랜덤 닉네임 후보를 발급한다.
     */
    @GetMapping("/me/nickname-candidates")
    public ResponseEntity<ApiResponse<IssueNicknameCandidateResponse>> getNicknameCandidate(
            @LoginUser AuthenticatedMember member) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(nicknameService.issueNicknameCandidate()));
    }
    /**
     * 로그인한 회원의 닉네임을 변경한다.
     */
    @PatchMapping("/me/nickname")
    public ApiResponse<ChangeNicknameResponse> changeNickname(
            @LoginUser(requireOrigin = true) AuthenticatedMember member,
            @Valid @RequestBody ChangeNicknameRequest request) {
        return ApiResponse.of(nicknameService.changeNickname(member.memberId(), request));
    }

    /**
     * 내 정보를 조회합니다.
     */
    @GetMapping("/me")
    public ResponseEntity<ApiResponse<MemberProfileResponse>> getMyProfile(@LoginUser AuthenticatedMember member) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(memberService.getMyProfile(member.memberId())));
    }

    /**
     * 내 프로필 이미지를 변경합니다.
     */
    @PatchMapping("/me")
    public ApiResponse<ChangeProfileImageResponse> changeProfileImage(
            @LoginUser(requireOrigin = true) AuthenticatedMember member,
            @Valid @RequestBody ChangeProfileImageRequest request) {

        return ApiResponse.of(memberService.changeProfileImage(member.memberId(), request));
    }

    @GetMapping("/me/poll-counts")
    public ResponseEntity<ApiResponse<MyPollCountResponse>> getMyPollCount(@LoginUser AuthenticatedMember member) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(ApiResponse.of(memberService.getMyPollCount(member.memberId())));
    }
}
