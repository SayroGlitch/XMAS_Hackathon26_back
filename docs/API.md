# VOLNET v1
Use /api/v1 with JSON, UTC ISO 8601 instants, numeric IDs and Authorization Bearer access tokens.
Success wraps data in {success,message,data}. Errors carry success=false, errorCode, message, errors and timestamp.
POST multipart file to /events/{id}/imports/preview then /events/{id}/imports. Generate a preview with POST /events/{id}/assignments/generate and send its versionId to POST /events/{id}/schedule/confirm before POST /events/{id}/schedule/publish.

## Quick start

Use the [OpenAPI contract](openapi.json) and [Postman collection](postman/Volnet.postman_collection.json). After Maven verification, run `python docs/export.py` to regenerate both. The spec server is relative to the backend. In Postman select a local environment, provide email and password, log in, then set id to the resource for each request. Login and refresh store the resulting tokens in that environment. Never export populated environments.

1. POST /auth/register with `{"email":"test@example.invalid","displayName":"Alex Demo","password":"<private password>"}`. Returns 201 with a numeric user ID. POST /auth/login with email and password. Read data.accessToken, data.refreshToken and data.expiresAt. For secured routes send `Authorization: Bearer <accessToken>`. POST /auth/refresh with `{"refreshToken":"<current refresh token>"}` without a bearer header. Replace both tokens. Logout revokes the current session. Password changes and deactivation revoke all sessions. Recovery uses /auth/forgot-password with email, then /auth/reset-password with token and password. This also reactivates a self-deactivated regular account.
2. POST /organizations with `{"name":"Weekend","lateHours":72}`. The returned number is orgId. Add existing users at POST /organizations/{id}/members with userId and role (ORGANIZER, COORDINATOR or VOLUNTEER). This returns a **profile ID**. GET /organizations/{id}/members returns membership IDs as id. POST /events/{id}/coordinators accepts memberId.
3. POST /events using the body below. Use the returned data.id for all event operations. PATCH event and shift operations take the complete editable object. POST /events/{id}/publish opens registration. DRAFT, PUBLISHED, IN_PROGRESS, COMPLETED, CANCELLED and ARCHIVED are event states. DELETE archives. Visibility is PUBLIC or PRIVATE.

```json
{
  "orgId": 1, "title": "Volunteer weekend", "location": "Chișinău",
  "zone": "Europe/Chisinau", "visibility": "PUBLIC",
  "starts": "2099-12-19T00:00:00+02:00", "ends": "2099-12-21T00:00:00+02:00"
}
```

4. GET /public/events or /events supports q, orgId, status, from, to, page (zero-based), size (1–100) and sort (starts, -starts, title). Read data.items. POST /events/{id}/applications with availability and preference. Approve the application ID through /applications/{id}/approve. Invitations take profileId and acceptance takes the same availability body. Applications can be PENDING, APPROVED, WAITLISTED, REJECTED or WITHDRAWN.
5. For the demo upload src/test/resources/ture.csv and voluntari.demo.csv separately as UTF-8 multipart field `file`, maximum 2 MiB and 5000 records per file. Confirming writes valid rows, retains issues and returns batchId. GET /imports/{id}/report is organizer-only. Add a registered volunteer with `{"availability":"sat morning","preference":"Înregistrare"}` for T01 because the CSV duplicates' latest availability moved to other hours.
6. Generate returns data.versionId and data.plan. Confirm with `{"versionId":1}` using that version and publish. Regenerate by generating a fresh preview. Manual assignments use numeric shiftId and profileId. The public schedule uses the external code as shiftId. GET /events/{id}/assignments gives assignment IDs to staff. GET /me/calendar gives published personal shifts.
7. POST /assignments/{id}/check-in followed by /check-out uses server time. Authorized staff can supply an ISO instant as query parameter at. PUT /assignments/{id}/attendance corrects status and timestamps. Use PRESENT, LATE or ABSENT. An absent record omits both times. PUT /assignments/{id}/rating accepts score 1–5. GET /public/events/{id}/schedule returns only shiftId, displayNames, assigned, minimum, maximum, missing and workedMinutes.

```json
{"status":"LATE","checkIn":"2099-12-19T06:30:00Z","checkOut":"2099-12-19T10:00:00Z"}
```

## Decisions

POST /requests with eventId, kind and reason. SWAP adds assignmentId and otherId. REPLACEMENT adds assignmentId and candidateId (a volunteer profile). For a late change show the 409 warning and obtain explicit consent before adding confirmed=true. The second user posts to /requests/{id}/confirm, then staff submit `{"approve":true}` to /requests/{id}/decision. APPEAL, ADMIN, REPORT and TRIAL_RECOMMENDATION use the same queue. GET /requests shows personal items. Include eventId for staff review.

POST /public/events/{id}/trial-requests takes account (the registration object) and availability (the application object). Keep the returned token private. POST /public/trial-requests/track takes token. An organizer approves or rejects by trialId. After approval sign in with the chosen credentials. Validation requires checkout and a new login.

## Errors

400 indicates invalid input, 401 a missing or invalid session, 403 insufficient privileges, 404 an unavailable resource, 409 conflicting state or confirmation required, 413 an oversized upload and 503 unavailable mail. Handle the status and errorCode before displaying message and any field errors.

```json
{"success":false,"errorCode":"VALIDATION_ERROR","message":"Invalid input","errors":{"email":"must be a well-formed email address"},"timestamp":"2026-12-19T20:00:00Z"}
```
