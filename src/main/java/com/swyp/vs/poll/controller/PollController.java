package com.swyp.vs.poll.controller;

import com.swyp.vs.common.auth.VisitorDevice;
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

/** 모두 공개 API다. 공개 조회에는 기기 정보를 전달하고,
 * 공유 미리보기는 방문자와 무관하게 응답한다. */
@RestController
@RequestMapping("/api/v1/polls")
@RequiredArgsConstructor
public class PollController {

    private final PollBrowseService pollBrowseService;

    @GetMapping
    public ApiResponse<List<PollCardResponse>> getPolls(
            @VisitorDevice Long deviceId,
            @RequestParam(required = false) Set<Category> category,
            @RequestParam(defaultValue = "false") boolean openOnly,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "10") @Min(1) @Max(20) int size) {

        PollPage page = pollBrowseService.getPolls(
                category == null ? Set.of() : category, openOnly, cursor, size, new Viewer(null, deviceId));
        return ApiResponse.of(page.items(), page.meta());
    }

    @GetMapping("/{slug}")
    public ApiResponse<PollDetailResponse> getPoll(@PathVariable String slug, @VisitorDevice Long deviceId) {
        return ApiResponse.of(pollBrowseService.getPoll(slug, new Viewer(null, deviceId)));
    }

    @GetMapping("/{slug}/next")
    public ApiResponse<NextPollResponse> getNextPoll(@PathVariable String slug, @VisitorDevice Long deviceId) {
        return ApiResponse.of(
                pollBrowseService.findNext(slug, new Viewer(null, deviceId)).orElse(null));
    }

    @GetMapping("/{slug}/preview")
    public ApiResponse<PollPreviewResponse> getPreview(@PathVariable String slug) {
        return ApiResponse.of(pollBrowseService.getPreview(slug));
    }
}
