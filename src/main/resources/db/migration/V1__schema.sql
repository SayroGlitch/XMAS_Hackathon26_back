create table users (
    id bigint identity(1,1) primary key,
    email nvarchar(254) not null unique,
    displayName nvarchar(120) not null,
    passwordHash varchar(100) not null,
    enabled bit not null default 1,
    guest bit not null default 0,
    revision bigint not null default 0
);

create table organizations (
    id bigint identity(1,1) primary key,
    name nvarchar(150) not null,
    lateHours int not null default 72 check(lateHours between 0 and 720)
);

create table memberships (
    id bigint identity(1,1) primary key,
    orgId bigint not null references organizations(id),
    userId bigint not null references users(id),
    roleName varchar(20) not null check(roleName in ('ORGANIZER','COORDINATOR','VOLUNTEER','GUEST')),
    chances int not null default 3 check(chances between 0 and 3),
    banned bit not null default 0,
    unique(orgId,userId)
);

create table volunteer_profiles (
    id bigint identity(1,1) primary key,
    orgId bigint not null references organizations(id),
    memberId bigint null references memberships(id),
    displayName nvarchar(120) not null,
    email nvarchar(254),
    phone varchar(20),
    age int,
    shirt nvarchar(32),
    notes nvarchar(2000),
    active bit not null default 1
);

create table events (
    id bigint identity(1,1) primary key,
    orgId bigint not null references organizations(id),
    title nvarchar(160) not null,
    description nvarchar(4000),
    location nvarchar(255),
    imageUrl nvarchar(1000),
    zone nvarchar(80) not null,
    starts datetime2 not null,
    ends datetime2 not null,
    deadline datetime2,
    visibility varchar(10) not null check(visibility in ('PUBLIC','PRIVATE')),
    status varchar(20) not null default 'DRAFT' check(status in ('DRAFT','PUBLISHED','IN_PROGRESS','COMPLETED','CANCELLED','ARCHIVED')),
    createdAt datetime2 not null,
    updatedAt datetime2 not null,
    schedulePublished bit not null default 0,
    check(ends>starts)
);

create table event_coordinators (
    id bigint identity(1,1) primary key,
    eventId bigint not null references events(id),
    memberId bigint not null references memberships(id),
    unique(eventId,memberId)
);

create table shifts (
    id bigint identity(1,1) primary key,
    eventId bigint not null references events(id),
    code nvarchar(40) not null,
    positionName nvarchar(120) not null,
    starts datetime2 not null,
    ends datetime2 not null,
    minimum int not null,
    maximum int not null,
    unique(eventId,code),
    check(ends>starts and minimum>=0 and maximum>=minimum and maximum>0)
);

create table applications (
    id bigint identity(1,1) primary key,
    eventId bigint not null references events(id),
    profileId bigint not null references volunteer_profiles(id),
    preference nvarchar(120),
    status varchar(20) not null,
    unique(eventId,profileId)
);

create table invitations (
    id bigint identity(1,1) primary key,
    eventId bigint not null references events(id),
    profileId bigint not null references volunteer_profiles(id),
    status varchar(20) not null default 'PENDING',
    unique(eventId,profileId)
);

create table availabilities (
    id bigint identity(1,1) primary key,
    applicationId bigint not null references applications(id),
    original nvarchar(2000),
    starts datetime2,
    ends datetime2,
    check(ends>starts)
);

create table assignments (
    id bigint identity(1,1) primary key,
    shiftId bigint not null references shifts(id),
    profileId bigint not null references volunteer_profiles(id),
    locked bit not null default 0,
    active bit not null default 1
);

create table attendance (
    id bigint identity(1,1) primary key,
    assignmentId bigint not null references assignments(id) unique,
    status varchar(12) not null check(status in ('PRESENT','LATE','ABSENT')),
    checkIn datetime2,
    checkOut datetime2,
    workedMinutes int not null check(workedMinutes>=0),
    check(checkOut>=checkIn)
);

create table ratings (
    id bigint identity(1,1) primary key,
    assignmentId bigint not null references assignments(id) unique,
    score int not null check(score between 1 and 5)
);

create table penalties (
    id bigint identity(1,1) primary key,
    memberId bigint not null references memberships(id),
    incident nvarchar(160) not null,
    reason nvarchar(1000) not null,
    active bit not null default 1,
    unique(memberId,incident)
);

create table rewards (
    id bigint identity(1,1) primary key,
    profileId bigint not null references volunteer_profiles(id),
    badge nvarchar(80) not null,
    unique(profileId,badge)
);

create table volunteer_requests (
    id bigint identity(1,1) primary key,
    eventId bigint not null references events(id),
    userId bigint not null references users(id),
    kind varchar(30) not null,
    reason nvarchar(1000) not null,
    assignmentId bigint null references assignments(id),
    otherId bigint null references assignments(id),
    candidateId bigint null references volunteer_profiles(id),
    status varchar(20) not null default 'OPEN'
);

create table request_participants (
    id bigint identity(1,1) primary key,
    requestId bigint not null references volunteer_requests(id),
    userId bigint not null references users(id),
    confirmed bit not null default 0,
    unique(requestId,userId)
);

create table trial_accounts (
    id bigint identity(1,1) primary key,
    eventId bigint not null references events(id),
    userId bigint not null references users(id) unique,
    tracking varchar(64) not null unique,
    status varchar(20) not null,
    expiresAt datetime2 not null
);

create table feedback (
    id bigint identity(1,1) primary key,
    eventId bigint not null references events(id),
    userId bigint not null references users(id),
    score int not null check(score between 1 and 5),
    comments nvarchar(2000),
    unique(eventId,userId)
);

create table notifications (
    id bigint identity(1,1) primary key,
    userId bigint not null references users(id),
    message nvarchar(500) not null,
    seen bit not null default 0,
    createdAt datetime2 not null
);

create table refresh_tokens (
    id bigint identity(1,1) primary key,
    userId bigint not null references users(id),
    digest varchar(64) not null unique,
    expiresAt datetime2 not null,
    revoked bit not null default 0
);

create table password_reset_tokens (
    id bigint identity(1,1) primary key,
    userId bigint not null references users(id),
    digest varchar(64) not null unique,
    expiresAt datetime2 not null
);

create table import_batches (
    id bigint identity(1,1) primary key,
    eventId bigint not null references events(id),
    digest varchar(64) not null,
    createdAt datetime2 not null,
    kind varchar(20) not null,
    unique(eventId,digest)
);

create table import_records (
    id bigint identity(1,1) primary key,
    batchId bigint not null references import_batches(id),
    rowNumber int not null,
    original nvarchar(max) not null,
    issue nvarchar(255),
    profileId bigint null references volunteer_profiles(id),
    unique(batchId,rowNumber)
);

create table schedule_versions (
    id bigint identity(1,1) primary key,
    eventId bigint not null references events(id),
    createdAt datetime2 not null,
    snapshot nvarchar(max) not null,
    status varchar(20) not null
);

create table audit_logs (
    id bigint identity(1,1) primary key,
    userId bigint not null references users(id),
    actionName nvarchar(100) not null,
    targetId bigint not null,
    createdAt datetime2 not null
);

create table write_guard (
    id bigint identity(1,1) primary key,
    revision bigint not null
);
insert into write_guard(revision) values(0);
create index ix_events on events(status,visibility,starts);
create index ix_assignments on assignments(profileId,active);
create index ix_profiles on volunteer_profiles(orgId,email);
create index ix_notifications on notifications(userId,seen);
create index ix_available on availabilities(applicationId,starts);
create index ix_members on memberships(userId);
