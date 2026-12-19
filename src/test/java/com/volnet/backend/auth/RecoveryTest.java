package com.volnet.backend.auth;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.volnet.backend.common.Db;
import com.volnet.backend.user.*;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.*;

import java.time.Instant;
import java.util.Optional;

class RecoveryTest {
    @Test
    void sendsRawCodeButPersistsDigest() {
        var accounts = mock(Accounts.class);
        var db = mock(Db.class);
        var account = new Account();
        account.setId(1L);
        account.setEmail("person@example.invalid");
        when(accounts.findByEmail(account.getEmail())).thenReturn(Optional.of(account));
        when(db.now()).thenReturn(Instant.EPOCH);
        ObjectProvider<MailSender> provider = mock(ObjectProvider.class);
        var sender = mock(MailSender.class);
        when(provider.getIfAvailable()).thenReturn(sender);
        new AuthService(accounts, null, db, null, null, provider).forgot(account.getEmail());
        var message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(message.capture());
        var code = message.getValue().getText().split(": ")[1];
        assertEquals(64, code.length());
        verify(db)
                .run(
                        startsWith("insert into password_reset_tokens"),
                        eq(1L),
                        eq(AuthService.digest(code)),
                        eq(Instant.EPOCH.plusSeconds(900)));
    }
}
