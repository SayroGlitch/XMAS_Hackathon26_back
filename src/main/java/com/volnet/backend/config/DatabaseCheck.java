package com.volnet.backend.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Explicit, one-shot verification after Flyway and Hibernate have started. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "volnet.database-check", havingValue = "true")
public class DatabaseCheck implements ApplicationRunner {
    private final JdbcTemplate jdbc;

    @Override
    public void run(ApplicationArguments args) {
        var row = jdbc.queryForMap(
                "SELECT DB_NAME() AS DatabaseName, SYSUTCDATETIME() AS ServerTime");
        log.info("SQL connection verified. Database {} at {} UTC",
                row.get("DatabaseName"), row.get("ServerTime"));
    }
}
