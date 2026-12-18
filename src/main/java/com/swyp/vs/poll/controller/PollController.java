package com.swyp.vs.poll.controller;

import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.auth.VisitorDevice;
import com.swyp.vs.common.ratelimit.RateLimited;
import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.poll.Viewer;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.dto.request.CreatePollRequest;
import com.swyp.vs.poll.dto.response.CreatePollResponse;
import com.swyp.vs.poll.dto.response.NextPollResponse;
import com.swyp.vs.poll.dto.response.PollCardResponse;
import com.swyp.vs.poll.dto.response.PollDetailResponse;
import com.swyp.vs.poll.dto.response.PollPage;
import com.swyp.vs.poll.dto.response.PollPreviewResponse;
import com.swyp.vs.poll.service.PollBrowseService;
import com.swyp.vs.poll.service.PollCreateService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 조회는 공개 API이고 인증 연동 전까지 모든 조회자를 익명으로 본다. 등록은 로그인이 필요하다. */
/** 모두 공개 API다. 공개 조회에는 기기 정보를 전달하고,
 * 공유 미리보기는 방문자와 무관하게 응답한다. */
@RestController
@RequestMapping("/api/v1/polls")
@RequiredArgsConstructor
public class PollController {

    private final PollBrowseService pollBrowseService;
    private final PollCreateService pollCreateService;

    /** 로그인. 같은 Idempotency-Key로 다시 보내면 기존 사연을 같은 201로 돌려준다. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RateLimited("poll-create")
    public ApiResponse<CreatePollResponse> createPoll(
            @LoginUser AuthenticatedMember member,
            @VisitorDevice Long visitorDeviceId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreatePollRequest request) {
        return ApiResponse.of(pollCreateService
                .create(member.memberId(), visitorDeviceId, idempotencyKey, request)
                .response());
    }

    @GetMapping
    public ApiResponse<List<PollCardResponse>> getPolls(
            @LoginUser(optional = true) AuthenticatedMember member,
            @VisitorDevice Long deviceId,
            @RequestParam(required = false) Set<Category> category,
            @RequestParam(defaultValue = "false") boolean openOnly,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "10") @Min(1) @Max(20) int size) {

        PollPage page = pollBrowseService.getPolls(
                category == null ? Set.of() : category, openOnly, cursor, size, viewer(member, deviceId));
        return ApiResponse.of(page.items(), page.meta());
    }

    @GetMapping("/{slug}")
    public ApiResponse<PollDetailResponse> getPoll(
            @PathVariable String slug,
            @LoginUser(optional = true) AuthenticatedMember member,
            @VisitorDevice Long deviceId) {
        return ApiResponse.of(pollBrowseService.getPoll(slug, viewer(member, deviceId)));
    }

    @GetMapping("/{slug}/next")
    public ApiResponse<NextPollResponse> getNextPoll(
            @PathVariable String slug,
            @LoginUser(optional = true) AuthenticatedMember member,
            @VisitorDevice Long deviceId) {
        return ApiResponse.of(
                pollBrowseService.findNext(slug, viewer(member, deviceId)).orElse(null));
    }

    @GetMapping("/{slug}/preview")
    public ApiResponse<PollPreviewResponse> getPreview(@PathVariable String slug) {
        return ApiResponse.of(pollBrowseService.getPreview(slug));
    }

    /** 로그인하지 않았으면 회원 없이 기기로만 조회자를 식별한다. */
    private static Viewer viewer(AuthenticatedMember member, Long deviceId) {
        return new Viewer(member == null ? null : member.memberId(), deviceId);
    }
}
