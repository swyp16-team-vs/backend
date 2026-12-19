package com.swyp.vs.ai.service;

import org.springframework.jdbc.core.JdbcTemplate;

/** AI 서비스 테스트가 함께 쓰는 회원 한 명 */
public final class AiMemberFixture {

    public static final long ID = 9001L;

    private AiMemberFixture() {}

    public static void create(JdbcTemplate jdbc) {
        jdbc.update("insert into device (id, visitor_cookie_digest) values (?, unhex(sha2('ai', 256)))", ID);
        // 레벨 1~7은 마이그레이션 시드로 채워져 있어 새로 넣으면 level_number UNIQUE와 충돌한다.
        jdbc.update(
                "insert into member (id, kakao_subject, nickname, device_id, level_id, img_profile)"
                        + " select ?, 'ai', 'ai', ?, id, 1 from level where level_number = 1",
                ID,
                ID);
    }

    public static void delete(JdbcTemplate jdbc) {
        // ai_call은 회원 삭제를 따라 지워진다.
        jdbc.update("delete from member where id = ?", ID);
        jdbc.update("delete from device where id = ?", ID);
    }
}
