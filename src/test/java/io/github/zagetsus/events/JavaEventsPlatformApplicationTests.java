package io.github.zagetsus.events;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class JavaEventsPlatformApplicationTests {

    @Autowired
    private JdbcClient jdbcClient;

    @Test
    void contextLoads() {}

    @Test
    void shouldApplyEventsMigration() {
        var exists = jdbcClient
                .sql("SELECT to_regclass('public.events') IS NOT NULL")
                .query(Boolean.class)
                .single();

        assertTrue(exists);
    }
}
