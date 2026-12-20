package com.volnet.backend.auth;

import static com.volnet.backend.common.Api.*;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.volnet.backend.common.*;
import com.volnet.backend.user.*;

import jakarta.validation.constraints.*;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.mail.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.*;
import java.time.*;
import java.util.*;

@Service
@Transactional
@RequiredArgsConstructor
public class AuthService {
    private final Accounts accounts;
    private final AccountMapper mapper;
    private final Db db;
    private final BCryptPasswordEncoder encoder;
    private final JwtEncoder jwt;
    private final ObjectProvider<MailSender> mail;

    @Value("${volnet.access}")
    Duration access;

    @Value("${volnet.refresh}")
    Duration refresh;

    @Value("${VOLNET_MAIL_FROM:}")
    String from = "";

    public record Registration(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 120) String displayName,
            @NotBlank @Size(min = 10, max = 72) String password) {}

    public record Tokens(String accessToken, String refreshToken, Instant expiresAt) {}

    public static String token() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    public static String digest(String value) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    String hash(String password) {
        if (password.getBytes(UTF_8).length > 72) throw bad("Password exceeds 72 bytes");
        return encoder.encode(password);
    }

    public long register(Registration input, boolean trial) {
        var a = new Account();
        a.setEmail(input.email().strip().toLowerCase(Locale.ROOT));
        a.setDisplayName(input.displayName().strip());
        a.setPasswordHash(hash(input.password()));
        a.setGuest(trial);
        a.setEnabled(!trial);
        return accounts.saveAndFlush(a).getId();
    }

    Account self() {
        return accounts.findById(db.me()).orElseThrow();
    }

    public AccountMapper.Self profile(String name) {
        Account a = self();
        if (name != null) a.setDisplayName(name);
        return mapper.self(a);
    }

    static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
    }

    public Tokens login(String email, String password) {
        var a =
                accounts.findByEmail(email.strip().toLowerCase(Locale.ROOT))
                        .orElseThrow(AuthService::invalid);
        if (!encoder.matches(password, a.getPasswordHash())) throw invalid();
        db.lock();
        return issue(a.getId(), a.getPasswordHash());
    }

    Tokens issue(long id, String expected) {
        var now = db.now();
        if (!db.exists(
                """
                select id from users where id=? and enabled=1 and passwordHash=? and
                (guest=0 or exists(select 1 from trial_accounts where userId=? and status='APPROVED' and expiresAt>?))
                """,
                id,
                expected,
                id,
                now)) throw invalid();
        var raw = token();
        long sid =
                db.insert(
                        "insert into refresh_tokens(userId,digest,expiresAt) values(?,?,?)",
                        id,
                        digest(raw),
                        now.plus(refresh));
        var claims =
                JwtClaimsSet.builder()
                        .issuer("volnet")
                        .subject("" + id)
                        .id("" + sid)
                        .issuedAt(now)
                        .expiresAt(now.plus(access))
                        .build();
        return new Tokens(
                jwt.encode(JwtEncoderParameters.from(claims)).getTokenValue(),
                raw,
                claims.getExpiresAt());
    }

    public Tokens rotate(String token) {
        db.lock();
        var r =
                db
                        .list(
                                "select r.id,r.userId,u.passwordHash from refresh_tokens r join"
                                    + " users u on u.id=r.userId where digest=? and revoked=0 and"
                                    + " expiresAt>?",
                                digest(token),
                                db.now())
                        .stream()
                        .findFirst()
                        .orElseThrow(AuthService::invalid);
        db.run("update refresh_tokens set revoked=1 where id=?", r.id());
        return issue(r.num("userId"), r.str("passwordHash"));
    }

    public void logout() {
        db.lock();
        db.run("update refresh_tokens set revoked=1 where id=?", db.jwt().getId());
    }

    public void revoke(long uid) {
        db.run("update refresh_tokens set revoked=1 where userId=?", uid);
        db.run("delete from password_reset_tokens where userId=?", uid);
    }

    public void change(String old, String password) {
        db.lock();
        var a = self();
        if (!encoder.matches(old, a.getPasswordHash())) throw invalid();
        a.setPasswordHash(hash(password));
        revoke(a.getId());
    }

    public void enabled(boolean enabled) {
        db.lock();
        var a = self();
        allow(!a.isGuest());
        a.setEnabled(enabled);
        revoke(a.getId());
    }

    public void forgot(String email) {
        var sender = mail.getIfAvailable();
        if (sender == null)
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, "Email delivery unavailable");
        db.lock();
        accounts.findByEmail(email.strip().toLowerCase(Locale.ROOT))
                .filter(a -> !a.isGuest())
                .ifPresent(
                        a -> {
                            String code = token();
                            db.run("delete from password_reset_tokens where userId=?", a.getId());
                            db.run(
                                    "insert into password_reset_tokens(userId,digest,expiresAt)"
                                            + " values(?,?,?)",
                                    a.getId(),
                                    digest(code),
                                    db.now().plusSeconds(900));
                            var msg = new SimpleMailMessage();
                            if (!from.isBlank()) msg.setFrom(from);
                            msg.setTo(a.getEmail());
                            msg.setSubject("VOLNET recovery");
                            msg.setText(
                                    "Reset and reactivate with this single-use code within 15"
                                            + " minutes: "
                                            + code);
                            sender.send(msg);
                        });
    }

    public void reset(String code, String password) {
        db.lock();
        var r =
                db
                        .list(
                                "select userId from password_reset_tokens where digest=? and"
                                        + " expiresAt>?",
                                digest(code),
                                db.now())
                        .stream()
                        .findFirst()
                        .orElseThrow(AuthService::invalid);
        var a = accounts.findById(r.num("userId")).orElseThrow();
        a.setPasswordHash(hash(password));
        a.setEnabled(true);
        revoke(a.getId());
    }
}
