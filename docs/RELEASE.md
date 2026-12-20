# VOLNET handoff

## Local demonstration

The demo credentials are generated per run. Keep .env.demo.local private and outside Git. The registration addresses use example.invalid. Sign into Expo with the organizer for event management, coordinator for attendance and volunteer for personal shifts. The public schedule is visible without signing in.

Use Node 22 or later from the backend root. For an isolated rehearsal start the API on 18085 using the test profile and test classpath. In a separate terminal run the rehearsal once the startup log confirms H2.

```powershell
$env:PORT='18085'
$env:SERVER_ADDRESS='127.0.0.1'
.\mvnw.cmd "-Dspring-boot.run.useTestClasspath=true" "-Dspring-boot.run.profiles=test" spring-boot:run
```

```powershell
node tools/rehearse.mjs
```

The script creates synthetic records in the running local API, checks scheduling, 210 minutes, 35 XP and the public view, and writes temporary credentials below target. It verifies both CSV samples. Use a fresh test instance. The separate --seed-volnet option writes a published demo to the database behind port 8080 and leaves attendance open. It refuses to replace an existing .env.demo.local. Never use it as a build step.

## Release gates

1. Review the runtime grants in render-runtime.sql with the database owner. Confirm the Entra display name resolves uniquely to the intended application. Apply only with explicit authorization in VolnetDB. Use a separate migration identity.
2. Connect Render to GitHub and import render.yaml from the reviewed backend branch. Confirm the free plan and Frankfurt region. Supply the Azure SQL hostname, Entra application client ID and client secret value, and the exact trusted web origin. No secret belongs in source control. Keep automatic deployments off until verified.
3. Permit Render's outbound addresses on the Azure SQL firewall. Validate the deployed liveness and a database-backed read of /api/v1/public/events. Check startup logs for JPA validation. Verify the production service rejects Swagger access.
4. Supply EXPO_PUBLIC_API_URL in the frontend release environment using the HTTPS service URL plus /api/v1. Rebuild the client. Rehearse sign-in, application approval, publication and attendance on a physical device.
5. Password recovery is optional until a verified sender is available. Set VOLNET_MAIL_FROM, SPRING_MAIL_HOST, SPRING_MAIL_PORT, SPRING_MAIL_USERNAME and SPRING_MAIL_PASSWORD using the provider's approved credentials. Production requires STARTTLS. Choose a relay offering an allowed outbound port such as 2525 and test to an authorized mailbox. Without a mail host the recovery API returns 503.
