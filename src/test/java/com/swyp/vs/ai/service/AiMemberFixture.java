package com.swyp.vs.ai.service;

import org.springframework.jdbc.core.JdbcTemplate;

/** AI 서비스 테스트가 함께 쓰는 회원 한 명 */
public final class AiMemberFixture {

    public static final long ID = 9001L;

    private AiMemberFixture() {}

    public static void create(JdbcTemplate jdbc) {
        jdbc.update("insert into image_asset (id, object_key, content_type, size_bytes) values (?, 'a', 'b', 1)", ID);
        jdbc.update(
                "insert into level (id, level_number, name, short_name, min_points, image_id) values (?, 7, 'a', 'a', 9001, ?)",
                ID,
                ID);
        jdbc.update("insert into device (id, visitor_cookie_digest) values (?, unhex(sha2('ai', 256)))", ID);
        jdbc.update(
                "insert into member (id, kakao_subject, nickname, device_id, level_id, image_id) values (?, 'ai', 'ai', ?, ?, ?)",
                ID,
                ID,
                ID,
                ID);
    }

    public static void delete(JdbcTemplate jdbc) {
        // ai_call은 회원 삭제를 따라 지워진다.
        jdbc.update("delete from member where id = ?", ID);
        jdbc.update("delete from device where id = ?", ID);
        jdbc.update("delete from level where id = ?", ID);
        jdbc.update("delete from image_asset where id = ?", ID);
    }
}
