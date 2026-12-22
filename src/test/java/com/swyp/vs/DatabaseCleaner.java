package com.swyp.vs;

import java.sql.Statement;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 공유 DB에서 고정 id나 전역 집계에 의존하는 테스트가 빈 DB에서 시작하게 한다.
 * Flyway 시드(레벨, 닉네임 단어, 뱃지)와 이력은 남긴다.
 */
public final class DatabaseCleaner {

    private static final Set<String> KEEP =
            Set.of("flyway_schema_history", "level", "nickname_word", "badge", "nickname_gurard");

    private DatabaseCleaner() {}

    /** 테스트 트랜잭션 안에서 호출하면 삭제도 함께 롤백된다. */
    public static void clean(DataSource dataSource) {
        clean(new JdbcTemplate(dataSource));
    }

    public static void clean(JdbcTemplate jdbc) {
        List<String> tables = jdbc.queryForList("""
                SELECT table_name
                FROM information_schema.tables
                WHERE table_schema = DATABASE()
                  AND table_type = 'BASE TABLE'
                """, String.class);

        // 외래 키 검사 해제는 세션 단위라 같은 커넥션에서 실행한다.
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET FOREIGN_KEY_CHECKS = 0");
                try {
                    for (String table : tables) {
                        if (!KEEP.contains(table)) {
                            statement.executeUpdate("DELETE FROM `" + table + "`");
                        }
                    }
                } finally {
                    statement.execute("SET FOREIGN_KEY_CHECKS = 1");
                }
            }
            return null;
        });
    }
}
