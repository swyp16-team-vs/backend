package com.swyp.vs.poll.controller;

import com.swyp.vs.common.response.ApiResponse;
import com.swyp.vs.poll.Viewer;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.dto.response.NextPollResponse;
import com.swyp.vs.poll.dto.response.PollCardResponse;
import com.swyp.vs.poll.dto.response.PollDetailResponse;
import com.swyp.vs.poll.dto.response.PollPage;
import com.swyp.vs.poll.dto.response.PollPreviewResponse;
import com.swyp.vs.poll.service.PollBrowseService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** 모두 공개 API다. 인증 연동 전까지 모든 조회자를 익명으로 본다. */
@RestController
@RequestMapping("/api/v1/polls")
@RequiredArgsConstructor
public class PollController {

    private final PollBrowseService pollBrowseService;

    @GetMapping
    public ApiResponse<List<PollCardResponse>> getPolls(
            @RequestParam(required = false) Set<Category> category,
            @RequestParam(defaultValue = "false") boolean openOnly,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "10") @Min(1) @Max(20) int size) {
        PollPage page = pollBrowseService.getPolls(
                category == null ? Set.of() : category, openOnly, cursor, size, Viewer.anonymous());
        return ApiResponse.of(page.items(), page.meta());
    }

    @GetMapping("/{slug}")
    public ApiResponse<PollDetailResponse> getPoll(@PathVariable String slug) {
        return ApiResponse.of(pollBrowseService.getPoll(slug, Viewer.anonymous()));
    }

    @GetMapping("/{slug}/next")
    public ApiResponse<NextPollResponse> getNextPoll(@PathVariable String slug) {
        return ApiResponse.of(
                pollBrowseService.findNext(slug, Viewer.anonymous()).orElse(null));
    }

    @GetMapping("/{slug}/preview")
    public ApiResponse<PollPreviewResponse> getPreview(@PathVariable String slug) {
        return ApiResponse.of(pollBrowseService.getPreview(slug));
    }
}
