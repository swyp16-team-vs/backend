package com.swyp.vs;

import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.testcontainers.mysql.MySQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * 테스트 JVM 전체가 MySQL 컨테이너 하나를 공유한다.
 * 컨테이너를 빈으로 등록하면 컨텍스트가 닫힐 때(@DirtiesContext, 캐시 축출) Spring이 함께 종료하므로
 * 접속 정보만 빈으로 넘긴다. 컨테이너 종료는 JVM 종료 시 Ryuk가 맡는다.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    // 캐시된 컨텍스트마다 커넥션 풀이 남아 있으므로 기본 151개보다 넉넉하게 연다.
    private static final MySQLContainer MYSQL =
            new MySQLContainer(DockerImageName.parse("mysql:8.4")).withCommand("--max_connections=500");

    static {
        MYSQL.start();
    }

    @Bean
    JdbcConnectionDetails mysqlConnectionDetails() {
        return new JdbcConnectionDetails() {

            @Override
            public String getUsername() {
                return MYSQL.getUsername();
            }

            @Override
            public String getPassword() {
                return MYSQL.getPassword();
            }

            @Override
            public String getJdbcUrl() {
                return MYSQL.getJdbcUrl();
            }

            @Override
            public String getDriverClassName() {
                return MYSQL.getDriverClassName();
            }
        };
    }
}
