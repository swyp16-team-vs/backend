package com.swyp.vs.poll.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.auth.controller.LoginUserArgumentResolver;
import com.swyp.vs.auth.service.VisitorDevices;
import com.swyp.vs.common.auth.AuthenticatedMember;
import com.swyp.vs.common.auth.LoginUser;
import com.swyp.vs.common.exception.BusinessException;
import com.swyp.vs.poll.Viewer;
import com.swyp.vs.poll.domain.Category;
import com.swyp.vs.poll.domain.JudgeType;
import com.swyp.vs.poll.domain.Side;
import com.swyp.vs.poll.domain.ViewerState;
import com.swyp.vs.poll.dto.response.PollCardResponse;
import com.swyp.vs.poll.dto.response.PollDetailResponse;
import com.swyp.vs.poll.dto.response.PollListMeta;
import com.swyp.vs.poll.dto.response.PollPage;
import com.swyp.vs.poll.dto.response.PollPreviewResponse;
import com.swyp.vs.poll.exception.PollErrorCode;
import com.swyp.vs.poll.service.PollBrowseService;
import com.swyp.vs.poll.service.PollCreateService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PollController.class)
class PollControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PollBrowseService service;

    @MockitoBean
    private PollCreateService pollCreateService;

    @MockitoBean
    private LoginUserArgumentResolver loginUserArgumentResolver;

    @MockitoBean
    private VisitorDevices visitors;

    @BeforeEach
    void 방문_기기_준비() {
        given(visitors.findOrCreate(any())).willReturn(17L);
        given(loginUserArgumentResolver.supportsParameter(argThat(p -> p.hasParameterAnnotation(LoginUser.class))))
                .willReturn(true);
    }

    @Test
    void 목록은_data와_meta를_응답하고_사연_id를_담지_않는다() throws Exception {
        var card = new PollCardResponse(
                "slug",
                "제목",
                Category.DAILY,
                JudgeType.BINARY,
                0,
                Instant.parse("2026-12-14T00:00:00Z"),
                false,
                ViewerState.VOTABLE,
                null);
        given(service.getPolls(Set.of(Category.DAILY, Category.LOVE), true, null, 10, new Viewer(null, 17L)))
                .willReturn(new PollPage(List.of(card), new PollListMeta(null, false, 1, Map.of(Category.DAILY, 1L))));

        mockMvc.perform(get("/api/v1/polls").param("category", "DAILY", "LOVE").param("openOnly", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].slug").value("slug"))
                .andExpect(jsonPath("$.data[0].id").doesNotExist())
                .andExpect(jsonPath("$.data[0].result").isEmpty())
                .andExpect(jsonPath("$.meta.nextCursor").isEmpty())
                .andExpect(jsonPath("$.meta.categoryCounts.DAILY").value(1));
    }

    @ParameterizedTest
    @CsvSource({"size,0", "size,21", "size,abc", "category,ABC", "openOnly,maybe"})
    void 쿼리가_올바르지_않으면_필드_오류를_응답한다(String name, String value) throws Exception {
        mockMvc.perform(get("/api/v1/polls").param(name, value))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value(name));
    }

    @Test
    void 로그인하면_목록_상세_다음_사연에_회원을_조회자로_넘긴다() throws Exception {
        given(loginUserArgumentResolver.resolveArgument(any(), any(), any(), any()))
                .willReturn(new AuthenticatedMember(5L, 9L));
        given(service.getPolls(any(), any(Boolean.class), any(), any(Integer.class), any()))
                .willReturn(new PollPage(List.of(), new PollListMeta(null, false, 0, Map.of())));
        given(service.findNext(any(), any())).willReturn(Optional.empty());
        var member = new Viewer(5L, 17L);

        mockMvc.perform(get("/api/v1/polls")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/polls/slug")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/polls/slug/next")).andExpect(status().isOk());

        verify(service).getPolls(Set.of(), false, null, 10, member);
        verify(service).getPoll("slug", member);
        verify(service).findNext("slug", member);
    }

    @Test
    void 다음_사연이_없으면_data가_null이다() throws Exception {
        given(service.findNext(any(), any())).willReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/polls/slug/next"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void 상세는_선택지와_조회자_상태를_응답하고_내부_id를_담지_않는다() throws Exception {
        var detail = new PollDetailResponse(
                "slug",
                "제목",
                Category.DAILY,
                JudgeType.BINARY,
                "A안",
                "B안",
                "본문",
                Instant.parse("2026-12-14T00:00:00Z"),
                Instant.parse("2026-12-15T00:00:00Z"),
                false,
                3,
                ViewerState.VOTABLE,
                List.of(new PollDetailResponse.Reason("publicId", Side.values()[0], "이유")));
        given(service.getPoll("slug", new Viewer(null, 17L))).willReturn(detail);

        mockMvc.perform(get("/api/v1/polls/slug"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.slug").value("slug"))
                .andExpect(jsonPath("$.data.id").doesNotExist())
                .andExpect(jsonPath("$.data.voteCount").value(3))
                .andExpect(jsonPath("$.data.viewerState").value("VOTABLE"))
                .andExpect(jsonPath("$.data.reasonOptions[0].publicId").value("publicId"))
                .andExpect(jsonPath("$.data.reasonOptions[0].id").doesNotExist());
    }

    @Test
    void 미리보기는_조회자와_무관한_필드만_응답한다() throws Exception {
        var preview = new PollPreviewResponse(
                "slug", "제목", Category.DAILY, "A안", "B안", "본문", Instant.parse("2026-12-15T00:00:00Z"), false);
        given(service.getPreview("slug")).willReturn(preview);

        mockMvc.perform(get("/api/v1/polls/slug/preview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.slug").value("slug"))
                .andExpect(jsonPath("$.data.id").doesNotExist())
                .andExpect(jsonPath("$.data.viewerState").doesNotExist())
                .andExpect(jsonPath("$.data.voteCount").doesNotExist());
    }

    @ParameterizedTest
    @EnumSource(
            value = PollErrorCode.class,
            names = {"POLL_NOT_FOUND", "POLL_DELETED", "POLL_HIDDEN"})
    void 볼_수_없는_사연은_상세와_미리보기에서_404와_code를_응답한다(PollErrorCode errorCode) throws Exception {
        given(service.getPoll(any(), any())).willThrow(new BusinessException(errorCode));
        given(service.getPreview(any())).willThrow(new BusinessException(errorCode));

        for (String path : List.of("/api/v1/polls/slug", "/api/v1/polls/slug/preview")) {
            mockMvc.perform(get(path))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(errorCode.name()));
        }
    }
}
