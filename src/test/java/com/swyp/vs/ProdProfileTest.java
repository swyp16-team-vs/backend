package com.swyp.vs;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("prod")
class ProdProfileTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void prod에서는_API_문서를_닫는다() throws Exception {
        mockMvc.perform(get("/api/v3/api-docs")).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/swagger-ui.html")).andExpect(status().isNotFound());
    }
}
