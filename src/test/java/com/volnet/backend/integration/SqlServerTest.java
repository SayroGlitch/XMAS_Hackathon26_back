package com.volnet.backend.integration;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.testcontainers.junit.jupiter.*;
import org.testcontainers.mssqlserver.MSSQLServerContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@TestPropertySource(
        properties = "spring.flyway.locations=classpath:db/migration,classpath:db/sqlserver")
class SqlServerTest extends WorkflowTest {
    @Container @ServiceConnection
    static final MSSQLServerContainer SQL =
            new MSSQLServerContainer("mcr.microsoft.com/mssql/server:2022-latest").acceptLicense();
}
