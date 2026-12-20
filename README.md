# VOLNET backend

Java 21, Spring Boot 4.2.1, Maven Wrapper and Azure SQL Database. The application uses an existing database. The Docker image contains only the JRE and executable JAR.

## Start on Windows

1. Install JDK 21 and Azure CLI. Run `az login` using a Microsoft Entra identity with access to the database. Check the firewall and database permissions in [Azure SQL setup](docs/AZURE_SQL_SETUP.md).
2. Fill in the ignored repository-root `.env` or set IntelliJ environment variables. On a fresh checkout copy `.env.example` only if `.env` is missing. For development set DB_HOST to the Azure SQL hostname, DB_NAME to VolnetDB, and JWT_SECRET to a private random value. Leave DB_USERNAME and DB_PASSWORD empty for CLI authentication.
3. In PowerShell run

```powershell
$env:SPRING_PROFILES_ACTIVE = 'dev'
$env:AZURE_TOKEN_CREDENTIALS = 'AzureCliCredential'
.\mvnw.cmd spring-boot:run
```

The dev profile imports `.env` as Java properties. The repository's external `config/application.yml` selects dev as the default when launched from the project root. It is excluded from the JAR and Docker image. Explicit profiles take precedence. Environment variables override imported values. Flyway applies pending migrations before Hibernate validates mappings. For the first connection to a shared database, inspect its schema and migration history before starting.

In IntelliJ open **Run → Edit Configurations → BackendApplication**. Set the working directory to `$PROJECT_DIR$`, select **Active profiles** `dev` or set `SPRING_PROFILES_ACTIVE=dev` in Environment variables, and set `AZURE_TOKEN_CREDENTIALS=AzureCliCredential`. If the log mentions fallback to `dev`, the repository default has loaded. Fallback to `default` indicates a missing profile and usually a different working directory. Stop any existing Maven run on 8080 before launching another instance.

Visit the [preview](http://localhost:8080/), [liveness](http://localhost:8080/actuator/health/liveness), [health](http://localhost:8080/actuator/health) and [development Swagger](http://localhost:8080/swagger-ui.html). Render can continue using `/livez`. The public health checks do not query SQL. Enable a one-time database check with `--volnet.database-check=true` as an application argument.

## Build and test

Run `.\mvnw.cmd clean compile`, `.\mvnw.cmd test` and `.\mvnw.cmd clean package`. On Linux use `./mvnw` in place of `.\mvnw.cmd`. The test profile uses isolated H2. Docker enables additional SQL Server Testcontainers workflows. No Azure credentials or production configuration are needed to build the image.

## Render web service

Use the Docker runtime, repository root as context, `./Dockerfile` and health path `/livez`. Leave the start command unset. Render supplies PORT. Set SPRING_PROFILES_ACTIVE=prod, DB_HOST, DB_NAME, DB_USERNAME (Entra application client ID), DB_PASSWORD (client secret value), JWT_SECRET and CORS_ALLOWED_ORIGINS. Leave SERVER_PORT unset. Use a dedicated runtime identity and set SPRING_FLYWAY_ENABLED=false after the separate migration step. Never use the interactive administrator for deployment.

The image uses Java 21, Serial GC and a 55% heap ceiling to reserve native memory. Allow the service's outbound addresses through the Azure SQL firewall before startup. A paused database can delay startup while Flyway or Hibernate connects. See [Render and Azure instructions](docs/AZURE_SQL_SETUP.md) for the complete procedure. Local Docker Compose is independent of Render.

## Project guides

- [Release checklist and demo rehearsal](docs/RELEASE.md)

- [API](docs/API.md) and [Expo integration](docs/FRONTEND_INTEGRATION.md)
- [Schema](docs/DATABASE.md), [relationships](docs/ERD.md) and [business rules](docs/BUSINESS_RULES.md)
- [OpenAPI](docs/openapi.json) and [Postman collection](docs/postman/Volnet.postman_collection.json)
- [Local development and testing](docs/SETUP.md)
