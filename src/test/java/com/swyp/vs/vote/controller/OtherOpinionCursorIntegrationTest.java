package com.swyp.vs.vote.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.swyp.vs.TestcontainersConfiguration;
import com.swyp.vs.common.id.RandomIds;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=none",
            "auth.frontend-origin=https://app.example.com"
        })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class OtherOpinionCursorIntegrationTest {

    private static final String URL = "/api/v1/polls/{slug}/result/other-opinions";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate db;

    private final String slug = RandomIds.generate();
    private Cookie visitor;

    @BeforeEach
    void 마감된_공개_사연과_조회용_기기를_준비한다() {
        createClosedPoll(slug);

        String cookieValue = RandomIds.generate();
        insertDevice(cookieValue);
        visitor = new Cookie("visitor_id", cookieValue);
    }

    @Test
    void 공개_의견이_없으면_빈_배열과_null_커서를_반환한다() throws Exception {
        page(null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(0))
                .andExpect(jsonPath("$.data.otherOpinions", hasSize(0)))
                .andExpect(jsonPath("$.meta.nextCursor").hasJsonPath())
                .andExpect(jsonPath("$.meta.nextCursor").value(nullValue()))
                .andExpect(jsonPath("$.meta.hasNext").doesNotHaveJsonPath());
    }

    @Test
    void 공개_의견이_정확히_20개면_20개를_반환하고_다음_커서는_null이다() throws Exception {
        insertPublicOpinions(20);

        page(null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(20))
                .andExpect(jsonPath("$.data.otherOpinions", hasSize(20)))
                .andExpect(jsonPath("$.meta.nextCursor").hasJsonPath())
                .andExpect(jsonPath("$.meta.nextCursor").value(nullValue()));
    }

    @Test
    void 같은_시각의_21개_의견을_중복과_누락_없이_두_페이지로_조회한다() throws Exception {
        // 모두 같은 created_at을 가지므로 vote_id가 큰 의견부터 나온다.
        List<String> insertedIds = insertPublicOpinions(21);

        // 가장 나중에 넣은 숨김 의견은 목록, 전체 개수, 커서 계산에서 모두 제외돼야 한다.
        insertOpinion(slug, "HIDDEN");

        ResultActions first = page(null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(21))
                .andExpect(jsonPath("$.data.otherOpinions", hasSize(20)))
                .andExpect(jsonPath("$.meta.hasNext").doesNotHaveJsonPath());

        // 삽입 인덱스 20부터 1까지가 첫 페이지다. 인덱스 0은 두 번째 페이지다.
        for (int i = 0; i < 20; i++) {
            first.andExpect(jsonPath("$.data.otherOpinions[" + i + "].publicId").value(insertedIds.get(20 - i)));
        }
        first.andExpect(jsonPath("$.meta.nextCursor").value(insertedIds.get(1)));

        String firstJson = first.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String nextCursor = JsonPath.read(firstJson, "$.meta.nextCursor");

        page(nextCursor)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(21))
                .andExpect(jsonPath("$.data.otherOpinions", hasSize(1)))
                .andExpect(jsonPath("$.data.otherOpinions[0].publicId").value(insertedIds.get(0)))
                .andExpect(jsonPath("$.meta.nextCursor").hasJsonPath())
                .andExpect(jsonPath("$.meta.nextCursor").value(nullValue()))
                .andExpect(jsonPath("$.meta.hasNext").doesNotHaveJsonPath());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void 빈_커서나_공백_커서는_400을_반환한다(String cursor) throws Exception {
        assertInvalidCursor(cursor);
    }

    @Test
    void 존재하지_않는_커서는_400을_반환한다() throws Exception {
        assertInvalidCursor(RandomIds.generate());
    }

    @Test
    void 다른_사연의_실제_의견을_커서로_보내면_400을_반환한다() throws Exception {
        String otherSlug = RandomIds.generate();
        createClosedPoll(otherSlug);
        String foreignCursor = insertOpinion(otherSlug, "PUBLIC");

        assertInvalidCursor(foreignCursor);
    }

    @Test
    void 직전_페이지의_마지막_의견이_숨겨져도_다음_의견을_조회한다() throws Exception {
        List<String> insertedIds = insertPublicOpinions(21);

        String firstJson = page(null)
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        String cursor = JsonPath.read(firstJson, "$.meta.nextCursor");

        db.update("UPDATE other_opinion SET visibility = 'HIDDEN' WHERE public_id = ?", cursor);

        page(cursor)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(20))
                .andExpect(jsonPath("$.data.otherOpinions", hasSize(1)))
                .andExpect(jsonPath("$.data.otherOpinions[0].publicId").value(insertedIds.get(0)))
                .andExpect(jsonPath("$.meta.nextCursor").value(nullValue()));
    }

    @Test
    void 작성_시각이_다르면_vote_id가_커도_오래된_의견이_뒤에_나온다() throws Exception {
        // 오래된 의견이 뒤에 나와야합니다.
        List<String> sameTimeIds = insertPublicOpinions(21);
        String olderId = insertOpinion(slug, "PUBLIC");
        db.update("""
            UPDATE other_opinion
            SET created_at = created_at - INTERVAL 1 SECOND
            WHERE public_id = ?
            """, olderId);

        String firstJson = page(null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(22))
                .andExpect(jsonPath("$.data.otherOpinions", hasSize(20)))
                .andExpect(jsonPath("$.data.otherOpinions[0].publicId").value(sameTimeIds.get(20)))
                .andExpect(jsonPath("$.meta.nextCursor").value(sameTimeIds.get(1)))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        String cursor = JsonPath.read(firstJson, "$.meta.nextCursor");

        page(cursor)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.otherOpinions", hasSize(2)))
                .andExpect(jsonPath("$.data.otherOpinions[0].publicId").value(sameTimeIds.get(0)))
                .andExpect(jsonPath("$.data.otherOpinions[1].publicId").value(olderId))
                .andExpect(jsonPath("$.meta.nextCursor").value(nullValue()));
    }

    @Test
    void 첫_페이지_조회_후_새_의견이_생겨도_기존_커서에서_이어서_조회한다() throws Exception {
        // 사용자가 첫페이질르 본 뒤 최신 의견이 1개 더 추가된다.
        // 기존 커서로 스크롤하면 원래 남아있던 1개가 나와야하고
        // 바텀시트를 다시 열면 새 의견이 맨 위에 떠야한다.
        List<String> originalIds = insertPublicOpinions(21);

        String firstJson = page(null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(21))
                .andExpect(jsonPath("$.meta.nextCursor").value(originalIds.get(1)))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        String cursor = JsonPath.read(firstJson, "$.meta.nextCursor");

        String newestId = insertOpinion(slug, "PUBLIC");
        db.update("""
            UPDATE other_opinion
            SET created_at = created_at + INTERVAL 1 SECOND
            WHERE public_id = ?
            """, newestId);

        page(cursor)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(22))
                .andExpect(jsonPath("$.data.otherOpinions", hasSize(1)))
                .andExpect(jsonPath("$.data.otherOpinions[0].publicId").value(originalIds.get(0)))
                .andExpect(jsonPath("$.meta.nextCursor").value(nullValue()));

        page(null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.otherOpinions[0].publicId").value(newestId));
    }

    @Test
    void 진행_중인_사연의_미투표자는_잘못된_커서를_보내도_403을_받는다() throws Exception {
        // 열람 권한이 없다면 403을 무조건 받는다.
        db.update("""
            UPDATE poll
            SET expires_at = UTC_TIMESTAMP(6) + INTERVAL 1 DAY
            WHERE slug = ?
            """, slug);

        String unknownCursor = RandomIds.generate();

        page(unknownCursor)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VOTE_RESULT_NOT_AVAILABLE"));
    }

    private ResultActions page(String cursor) throws Exception {
        var request = get(URL, slug).cookie(visitor);
        if (cursor != null) {
            request.param("cursor", cursor);
        }
        return mvc.perform(request);
    }

    private void assertInvalidCursor(String cursor) throws Exception {
        page(cursor)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VOTE_OTHER_OPINIONS_INVALID_QUERY"));
    }

    // 이틀 전에 생성해 하루 전에 마감한 공개 사연 생성.
    private void createClosedPoll(String pollSlug) {
        db.update("""
            INSERT INTO poll
                (slug, title, category, judge_type, option_a, option_b, body,
                 visibility, created_at, expires_at)
            VALUES
                (?, '커서 테스트', 'DAILY', 'BINARY', '가', '나', '본문',
                 'PUBLIC', UTC_TIMESTAMP(6) - INTERVAL 2 DAY,
                 UTC_TIMESTAMP(6) - INTERVAL 1 DAY)
            """, pollSlug);
    }

    private void insertDevice(String cookieValue) {
        db.update("""
                INSERT INTO device (visitor_cookie_digest)
                VALUES (UNHEX(SHA2(?, 256)))
                """, cookieValue);
    }

    private List<String> insertPublicOpinions(int count) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(insertOpinion(slug, "PUBLIC"));
        }
        return ids;
    }

    private String insertOpinion(String pollSlug, String visibility) {
        // 같은 기기는 한 사연에 한 번만 투표할 수 있어 의견마다 별도 기기를 만든다.
        String cookieValue = RandomIds.generate();
        insertDevice(cookieValue);

        db.update("""
                INSERT INTO vote (poll_id, device_id, decision_value, input_mode)
                SELECT p.id, d.id, 10, 'BUTTON'
                FROM poll p
                JOIN device d ON d.visitor_cookie_digest = UNHEX(SHA2(?, 256))
                WHERE p.slug = ?
                """, cookieValue, pollSlug);

        String publicId = RandomIds.generate();
        db.update("""
        INSERT INTO other_opinion
            (
                vote_id,
                public_id,
                device_id,
                body,
                visibility,
                created_at,
                poll_id,
                juror_number
            )
        SELECT v.id,
               ?,
               v.device_id,
               '기타 의견 테스트 본문',
               ?,
               '2026-12-01 09:00:00',
               v.poll_id,
               v.id
        FROM vote v
        JOIN poll p ON p.id = v.poll_id
        JOIN device d ON d.id = v.device_id
        WHERE p.slug = ?
          AND d.visitor_cookie_digest = UNHEX(SHA2(?, 256))
        """, publicId, visibility, pollSlug, cookieValue);
        return publicId;
    }
}
