# SQL Server database

See [setup](SETUP.md) and [relationships](ERD.md). Flyway runs V1 and V1.1 from db/migration and the SQL Server filtered indexes V2 from db/sqlserver. Hibernate validates the Account mapping on startup. All other relations are managed by Flyway and accessed using parameterized Spring JDBC projections. The JPA transaction manager shares the application datasource with JDBC. There are no cascading deletes.

Users carry authentication and a version for optimistic concurrency. Memberships carry organization-local roles, bans and chances. A volunteer profile may have no membership. Event applications hold position preference and link one or more availability windows. Assignments preserve inactive history. Unique constraints protect attendance, ratings, incidents and badges. The SQL Server active-assignment and non-null membership indexes exclude historical and unregistered records respectively.

All actual times use UTC datetime2, converted at the JDBC boundary. Event zones are IANA names. NVARCHAR stores multilingual text. Import batches retain digests and per-row original field arrays for organizer review. Treat the database, backups and reports as sensitive. The single write_guard row serializes competing scheduling mutations across processes. This favors correctness at hackathon traffic levels and limits write throughput.

Use organization IDs, membership IDs, profile IDs, user IDs, assignment IDs and external shift codes as distinct identifiers. Schedule versions retain JSON previews and publication snapshots. Audit logs identify decisions, actors and targets. Notifications are in-app records.

Trial rejection or deletion disables credentials, revokes sessions, removes account contact data and profile names, clears trial text and detaches unattended assignments. Historical work and anonymous scores remain. Review free text, imports, backups and retention periods before using real registrations. There is no automatic retention job.
