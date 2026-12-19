# Running VOLNET

The repository root is the Maven project. Import pom.xml as a Maven project with JDK 21, select the wrapper in IntelliJ, enable annotation processing for Lombok and MapStruct and run com.volnet.backend.BackendApplication. Use a UTF-8 editor. Do not add credentials to tracked files.

## Local development

Copy .env.example to .env. Generate independent random values for DB_PASSWORD, MSSQL_SA_PASSWORD and JWT_SECRET. The signing key needs at least 32 random bytes, for example the output of `openssl rand -hex 32`. Compose initialization accepts 16–100 password characters from letters, digits and _@%+=.!- with SQL Server password complexity. Use a distinct strong administrator password. The administrator value is for Compose only.

Compose reads .env for substitution. Spring Boot and Maven do not automatically load it. In IntelliJ use Run → Edit Configurations → Environment variables and select the .env file or enter the values individually. For PowerShell and a trusted plain KEY=value file with unquoted values, run from the repository root

```powershell
Get-Content .env | ForEach-Object {
    if ($_ -match '^([A-Z_][A-Z0-9_]*)=(.*)$') {
        [Environment]::SetEnvironmentVariable($Matches[1], $Matches[2], 'Process')
    }
}
.\mvnw.cmd spring-boot:run
```

## SQL Server options

* **Compose** requires Docker with Linux containers, sufficient memory for SQL Server and acceptance of the Microsoft Developer edition terms. Run `docker compose up --build`. The SQL service waits for sqlcmd health, init creates the database and database-scoped application login, then the backend migrates and serves HTTP. The sql-data volume persists across restarts. Changing the .env password will not rotate an existing SQL login. Compose binds SQL to loopback. The API listens on the published SERVER_PORT.
* **Existing SQL Server 2022** requires TCP/IP enabled, a known port (default 1433) and SQL authentication. In SSMS connect to the intended instance, create VolnetDB and a dedicated SQL login mapped to a user with default schema dbo. Grant db_datareader, db_datawriter and db_ddladmin in this development database for Flyway. Alternatively run docker/bootstrap.sql in SQLCMD mode with DB_NAME, DB_USERNAME and DB_PASSWORD supplied as trusted variables. Do not run it against production. Set DB_HOST and DB_PORT to the listener, including for named instances. Verify in SSMS with `SELECT DB_NAME(), SUSER_SNAME();`. Connect from SSMS to localhost,1433 for Compose.

Use DB_TRUST_CERT=true only with a trusted development instance using a self-signed certificate. For production install a valid chain and use DB_TRUST_CERT=false, SPRING_PROFILES_ACTIVE=prod, HTTPS, separate migration credentials and a restricted runtime login. Serve Swagger only in development. Configure SPRING_MAIL_HOST, SPRING_MAIL_PORT, SPRING_MAIL_USERNAME, SPRING_MAIL_PASSWORD and provider TLS settings for recovery. Without SMTP the recovery request returns 503.

## Settings

| Environment | Meaning |
|---|---|
| DB_HOST, DB_PORT, DB_NAME | localhost, 1433, VolnetDB by default |
| DB_USERNAME, DB_PASSWORD | SQL application login |
| JWT_SECRET | Private signing secret |
| JWT_ACCESS_EXPIRATION, JWT_REFRESH_EXPIRATION | ISO durations PT15M and P14D |
| APP_TIME_ZONE | Default Europe/Chisinau |
| SERVER_PORT | 8080 |
| CORS_ALLOWED_ORIGINS | Comma-separated exact Expo Web origins |
| SPRING_PROFILES_ACTIVE | dev or prod. test is reserved for isolated tests |
| VOLNET_SEED_PASSWORD | Optional dev-only password with 12–72 ASCII characters |

With a seed password and the dev profile the first boot creates VOLNET Demo and organizer@example.invalid, coordinator@example.invalid and volunteer@example.invalid. Sign in with the seed value. Assign the coordinator to each event. The seed skips an existing organizer and never resets passwords. Leave the seed empty for a clean registration flow.

## Verification and diagnostics

Run `.\mvnw.cmd clean verify`. The ordinary workflow suite uses H2 in SQL Server mode and synthetic fixtures. With Docker available the same HTTP scenarios also run on SQL Server 2022 through Testcontainers. Check target/surefire-reports for skips. The contract test writes target/openapi.json. Import docs/postman/Volnet.postman_collection.json, set baseUrl, then log in. Store credentials in local Postman variables only.

- [Health](http://localhost:8080/actuator/health)
- [Swagger UI](http://localhost:8080/swagger-ui/index.html)
- [OpenAPI](http://localhost:8080/v3/api-docs)
- [Mobile integration](FRONTEND_INTEGRATION.md)

For port conflicts change DB_PORT or SERVER_PORT. For connection failures verify TCP, instance port, certificate trust and database permissions. For Flyway checksum failures compare the schema history with the original scripts and add a forward migration. Do not erase the volume. For 401 after refresh discard both old tokens. For 403 check the active membership and the specific event assignment.
