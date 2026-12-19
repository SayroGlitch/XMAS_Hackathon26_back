package com.volnet.backend.user;

public interface Accounts
        extends org.springframework.data.jpa.repository.JpaRepository<Account, Long> {
    java.util.Optional<Account> findByEmail(String email);
}
