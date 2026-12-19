create unique index ux_active on assignments(shiftId,profileId) where active=1;
create unique index ux_member on volunteer_profiles(memberId) where memberId is not null;
