# Azure SQL setup for VOLNET

## 1. Identify the existing database

In the Azure portal open SQL databases → VolnetDB → Overview. Copy the fully qualified server name into DB_HOST without a protocol, port or database suffix after the hostname. Use DB_NAME=VolnetDB and TCP 1433. The existing logical server accepts Microsoft Entra authentication only. Keep encryption on and certificate validation enabled. The application sets both explicitly.

## 2. Permit the developer connection

Open the logical server → Networking → Public access. With selected networks enabled, add your current client IPv4 address as both endpoints of one firewall rule and save. Recheck after changing VPN or network. Restrict outbound connectivity to the necessary destinations. Avoid blanket Azure-services or Internet-wide rules. See [Microsoft firewall guidance](https://learn.microsoft.com/en-us/azure/azure-sql/database/firewall-configure).

## 3. Verify in SSMS before migration

Connect to the copied server name with Microsoft Entra MFA and select VolnetDB in connection properties. Require encryption and leave Trust server certificate unchecked. Use the authorized identity in the correct tenant. Check the target and existing objects first.

```sql
SELECT DB_NAME() AS DatabaseName, SYSUTCDATETIME() AS ServerTime;
SELECT TOP (100) SCHEMA_NAME(schema_id) AS schema_name, name
FROM sys.tables WHERE is_ms_shipped = 0 ORDER BY name;
SELECT OBJECT_ID(N'dbo.flyway_schema_history') AS history_id;
```

If history exists, inspect it with the query below. If existing business tables have no history, stop and reconcile them before first migration. Never baseline automatically, clean, overwrite an applied script or reset the cloud database.

## 4. Choose the credentials

The [Microsoft JDBC driver](https://learn.microsoft.com/en-us/sql/connect/jdbc/connecting-using-azure-active-directory-authentication) supports the two modes used here.

| Profile | Authentication | Credentials |
|---|---|---|
| dev | ActiveDirectoryDefault | Run `az login` locally and set AZURE_TOKEN_CREDENTIALS=AzureCliCredential in the actual process environment. JDBC receives empty username and password. |
| prod | ActiveDirectoryServicePrincipal | DB_USERNAME is the application/client ID. DB_PASSWORD is the client secret **value**. SQL passwords and a personal Microsoft password cannot authenticate to this server. |
| test | isolated database | Uses the dedicated test configuration. Never point this profile at shared infrastructure. |

Azure CLI must be visible on the Java process PATH. Restart IntelliJ after installing the CLI. Select the correct tenant during login. The Azure SDK reads AZURE_TOKEN_CREDENTIALS from the OS environment, independently of Spring's properties import. Do not copy tokens from the CLI into a file.

## 5. Supply local settings

Use IntelliJ Run → Edit Configurations → BackendApplication → Environment variables. Set SPRING_PROFILES_ACTIVE=dev and AZURE_TOKEN_CREDENTIALS=AzureCliCredential there. Set the remaining values there or edit the ignored file `.env` beside pom.xml. On a new checkout create it from `.env.example` only if it does not exist.

```dotenv
DB_HOST=your-server.database.windows.net
DB_NAME=VolnetDB
DB_PORT=1433
DB_USERNAME=
DB_PASSWORD=
JWT_SECRET=
PORT=8080
CORS_ALLOWED_ORIGINS=http://localhost:8081
APP_TIME_ZONE=Europe/Chisinau
```

Replace the example hostname and fill JWT_SECRET with at least 32 random bytes encoded as a long secret string. For example, generate 32 bytes with a password manager and encode them as 64 hexadecimal characters. Keep the same value across restarts. Leave VOLNET_SEED_PASSWORD empty on shared databases.

The [Spring configuration import](https://docs.spring.io/spring-boot/reference/features/external-config.html) is optional and dev-only. Use plain UTF-8 KEY=value lines with no shell quotes or export prefix. Choose the active profile in the launcher, since it determines whether the file is read. System environment values win over imported values. Never commit this file. Production reads environment variables without a file.

## 6. Start and check

```powershell
az login
$env:SPRING_PROFILES_ACTIVE = 'dev'
$env:AZURE_TOKEN_CREDENTIALS = 'AzureCliCredential'
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.arguments=--volnet.database-check=true"
```

The optional check runs the read-only DB_NAME and SYSUTCDATETIME query once after startup and logs its result locally. Omit the Maven argument for normal use. No public endpoint exposes the connection or server. Both GET /livez and GET /actuator/health return `{"status":"UP"}` when healthy. The first reads Spring availability in memory. Database and mail contributors are disabled for routine health checks. Other actuator paths are denied.

## 7. Flyway and permissions

Flyway reads db/migration and db/sqlserver. The existing versions are 1 (schema), 1.1 (trial fields) and 2 (filtered indexes). Check the stored result in SSMS.

```sql
SELECT installed_rank, version, description, success, installed_on
FROM dbo.flyway_schema_history ORDER BY installed_rank;
```

Use the dbo default schema for both identities. For a future migration run a separate controlled release with an approved migration principal, SPRING_PROFILES_ACTIVE=prod and SPRING_FLYWAY_ENABLED=true. The principal needs the permissions required by the reviewed scripts, including creating tables, altering and referencing the target schema, and writing Flyway history. Always validate the target first. Start the normal web service with the limited runtime identity and SPRING_FLYWAY_ENABLED=false. Hibernate validates mapped tables either way. Do not grant the runtime identity db_owner or administrative server roles.

Have the Entra administrator authorize existing dedicated identities in VolnetDB. The following example is for administrator review, never part of startup. Use unique Entra display names. Resolving identities can require directory permissions on the logical server identity.

```sql
CREATE USER [volnet-runtime] FROM EXTERNAL PROVIDER WITH DEFAULT_SCHEMA = dbo;
CREATE USER [volnet-migration] FROM EXTERNAL PROVIDER WITH DEFAULT_SCHEMA = dbo;
GRANT CREATE TABLE TO [volnet-migration];
GRANT ALTER, REFERENCES, SELECT, INSERT, UPDATE, DELETE ON SCHEMA::dbo TO [volnet-migration];
```

Grant the runtime identity only the actions used by the application on its tables. For example grant SELECT, INSERT and UPDATE on dbo.users, SELECT and UPDATE on dbo.write_guard, and INSERT on dbo.audit_logs. Review repository and JDBC access for the remaining tables before deployment. In a dedicated VOLNET schema an administrator may choose schema-scoped application DML with explicit exclusion of migration history. Never grant write access to Flyway history to the runtime identity. Use a separate account or release environment for future DDL. See [contained Entra users](https://learn.microsoft.com/en-us/azure/azure-sql/database/authentication-aad-configure).

## 8. Prepare Render

1. Select a Docker [web service](https://render.com/docs/web-services) with this backend as root, Dockerfile path ./Dockerfile and build context . Leave the command override empty. The builder uses Maven Wrapper and Java 21 without connecting to SQL. The runtime contains the JRE and JAR only. Do not use the development Compose stack.
2. In Environment configure SPRING_PROFILES_ACTIVE=prod, DB_HOST, DB_NAME=VolnetDB, DB_PORT=1433, DB_USERNAME and DB_PASSWORD as the Entra runtime credentials above, JWT_SECRET and the actual CORS_ALLOWED_ORIGINS. Use Render's secret settings. Set SPRING_FLYWAY_ENABLED=false for the provisioned schema after migration verification. Do not configure SERVER_PORT. Render supplies PORT. The default fallback is 8080.
3. Optional settings are JWT_ACCESS_EXPIRATION=PT15M, JWT_REFRESH_EXPIRATION=P14D and APP_TIME_ZONE=Europe/Chisinau. Configure SMTP separately if needed. Keep dev seeding off. Never put database credentials into EXPO_PUBLIC variables.
4. In the service's Connect menu obtain the [outbound IP ranges](https://render.com/docs/outbound-ip-addresses). Add each approved outbound IPv4 range to the Azure server firewall using the matching first and last address. The developer's rule alone does not cover Render. Recheck after a region change. Restrict privileges since outbound ranges can be shared.
5. Use [HTTP health checks](https://render.com/docs/health-checks) on /livez. The Java process uses Serial GC, exits on out-of-memory and limits the heap to 55% of container memory. Monitor memory under representative load. Do not add SQL pings.

## 9. Serverless behavior and troubleshooting

Hikari permits five connections, keeps zero idle by default, retires unused connections after roughly a minute and disables keepalive. Pool acquisition can wait 90 seconds. JDBC login timeout is 60 seconds. Flyway retries initial connections five times. Startup, migrations and Hibernate validation can wake the database. After startup a first database operation may have to wait for resume. Do not replay non-idempotent writes after an ambiguous timeout. Check persisted state before retrying.

Ordinary [serverless idle pause](https://learn.microsoft.com/en-us/azure/azure-sql/database/serverless-tier-overview) depends on eligibility, inactivity and active sessions, including open SSMS sessions. The [free offer's AutoPause](https://learn.microsoft.com/en-us/azure/azure-sql/database/free-offer) at monthly allowance exhaustion is separate. A login cannot restore an exhausted allowance. Check remaining quota in Azure and avoid switching to paid overage inadvertently.

| Symptom | Action |
|---|---|
| Login failed for token-identified principal | Check tenant, database, contained Entra user, permissions, expiry and client ID versus secret value. |
| DefaultAzureCredential unavailable | Check CLI installation, PATH, login and AZURE_TOKEN_CREDENTIALS in the process environment. |
| Firewall denial or timeout | Verify server FQDN, current outbound IP, TCP 1433 connectivity and resume state. |
| Certificate validation error | Use the fully qualified Azure hostname and a current JVM trust store. Fix certificate interception or the trust chain. Keep validation enabled. |
| Flyway fails, checksum differs or Hibernate reports a missing table | Check schema, DB_NAME, migration permissions and history. Restore the original applied migration in source and add a forward migration when needed. |
| Healthy service but failed business calls | Liveness intentionally ignores SQL. Check Azure status and run the one-shot SQL check or the read-only SSMS query. |
