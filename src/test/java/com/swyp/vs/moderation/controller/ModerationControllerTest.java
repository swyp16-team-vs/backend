package com.swyp.vs.moderation.controller;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.swyp.vs.common.exception.GlobalExceptionHandler;
import com.swyp.vs.moderation.service.ModerationService;
import com.swyp.vs.moderation.service.ModerationService.FieldResult;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class ModerationControllerTest {

    private static final String URL = "/api/v1/moderation/text-checks";

    @Mock
    private ModerationService service;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ModerationController(service))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 필드별_결과와_전체_판정을_돌려준다() throws Exception {
        when(service.check(anyList()))
                .thenReturn(List.of(
                        new FieldResult("title", false, false),
                        new FieldResult("body", false, true),
                        new FieldResult("optionA", true, false)));

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("""
                                {"texts": [
                                  {"field": "title", "text": "점심"},
                                  {"field": "body", "text": "010-1234-5678"},
                                  {"field": "optionA", "text": "x"}
                                ]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.passed").value(false))
                .andExpect(jsonPath("$.data.privacyWarning").value(true))
                .andExpect(jsonPath("$.data.results[0].field").value("title"))
                .andExpect(jsonPath("$.data.results[1].privacyWarning").value(true))
                .andExpect(jsonPath("$.data.results[2].profanityDetected").value(true));
    }

    @Test
    void 욕설이_없으면_passed는_true다() throws Exception {
        when(service.check(anyList())).thenReturn(List.of(new FieldResult("title", false, false)));

        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texts\": [{\"field\": \"title\", \"text\": \"점심\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.passed").value(true))
                .andExpect(jsonPath("$.data.privacyWarning").value(false));
    }

    @Test
    void texts가_비어_있으면_400() throws Exception {
        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content("{\"texts\": []}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[0].field").value("texts"));
    }

    @Test
    void 열한_개를_보내면_400() throws Exception {
        String item = "{\"field\": \"f\", \"text\": \"t\"}";
        String body = "{\"texts\": [" + String.join(",", java.util.Collections.nCopies(11, item)) + "]}";

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("COMMON_VALIDATION_FAILED"));
    }

    @Test
    void 문장이_비어_있으면_해당_필드를_알린다() throws Exception {
        mockMvc.perform(post(URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"texts\": [{\"field\": \"title\", \"text\": \"\"}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("texts[0].text"));
    }

    @Test
    void 문장이_3000자를_넘으면_400() throws Exception {
        String body = "{\"texts\": [{\"field\": \"body\", \"text\": \"" + "가".repeat(3001) + "\"}]}";

        mockMvc.perform(post(URL).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("texts[0].text"));
    }
}
