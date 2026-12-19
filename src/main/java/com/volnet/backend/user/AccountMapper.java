package com.volnet.backend.user;

@org.mapstruct.Mapper(componentModel = "spring")
public interface AccountMapper {
    record Self(long id, String displayName, String email, boolean guest) {}

    Self self(Account account);
}
