# Database relationships
```mermaid
erDiagram
    organizations ||--o{ memberships : orgId
    users ||--o{ memberships : userId
    organizations ||--o{ volunteer_profiles : orgId
    memberships |o--o{ volunteer_profiles : memberId
    organizations ||--o{ events : orgId
    events ||--o{ event_coordinators : eventId
    memberships ||--o{ event_coordinators : memberId
    events ||--o{ shifts : eventId
    events ||--o{ applications : eventId
    volunteer_profiles ||--o{ applications : profileId
    events ||--o{ invitations : eventId
    volunteer_profiles ||--o{ invitations : profileId
    applications ||--o{ availabilities : applicationId
    shifts ||--o{ assignments : shiftId
    volunteer_profiles ||--o{ assignments : profileId
    assignments ||--o{ attendance : assignmentId
    assignments ||--o{ ratings : assignmentId
    memberships ||--o{ penalties : memberId
    volunteer_profiles ||--o{ rewards : profileId
    events ||--o{ volunteer_requests : eventId
    users ||--o{ volunteer_requests : userId
    assignments |o--o{ volunteer_requests : assignmentId
    assignments |o--o{ volunteer_requests : otherId
    volunteer_profiles |o--o{ volunteer_requests : candidateId
    volunteer_requests ||--o{ request_participants : requestId
    users ||--o{ request_participants : userId
    events ||--o{ trial_accounts : eventId
    users ||--o{ trial_accounts : userId
    events ||--o{ feedback : eventId
    users ||--o{ feedback : userId
    users ||--o{ notifications : userId
    users ||--o{ refresh_tokens : userId
    users ||--o{ password_reset_tokens : userId
    events ||--o{ import_batches : eventId
    import_batches ||--o{ import_records : batchId
    volunteer_profiles |o--o{ import_records : profileId
    events ||--o{ schedule_versions : eventId
    users ||--o{ audit_logs : userId
```
