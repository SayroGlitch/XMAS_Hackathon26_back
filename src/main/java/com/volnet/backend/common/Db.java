package com.volnet.backend.common;

import static com.volnet.backend.common.Api.*;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.sql.*;
import java.time.*;
import java.util.*;

@Service
@RequiredArgsConstructor
public class Db {
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public Instant now() {
        return clock.instant();
    }

    public Jwt jwt() {
        return (Jwt) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    public long me() {
        return Long.parseLong(jwt().getSubject());
    }

    public static class Row extends LinkedHashMap<String, Object> {
        public long id() {
            return num("id");
        }

        public long num(String key) {
            return ((Number) get(key)).longValue();
        }

        public boolean yes(String key) {
            return Boolean.TRUE.equals(get(key));
        }

        public String str(String key) {
            return Objects.toString(get(key), null);
        }

        public Instant time(String key) {
            return (Instant) get(key);
        }
    }

    static Object[] params(Object... args) {
        return Arrays.stream(args)
                .map(a -> a instanceof Instant i ? LocalDateTime.ofInstant(i, ZoneOffset.UTC) : a)
                .toArray();
    }

    public List<Row> list(String sql, Object... args) {
        return jdbc.query(
                sql,
                (rs, n) -> {
                    Row row = new Row();
                    var md = rs.getMetaData();
                    for (int i = 1; i <= md.getColumnCount(); i++) {
                        Object v = rs.getObject(i);
                        if (v instanceof Timestamp)
                            v = rs.getObject(i, LocalDateTime.class).toInstant(ZoneOffset.UTC);
                        row.put(md.getColumnLabel(i), v);
                    }
                    return row;
                },
                params(args));
    }

    public Row one(String sql, Object... args) {
        return list(sql, args).stream()
                .findFirst()
                .orElseThrow(
                        () ->
                                new ResponseStatusException(
                                        HttpStatus.NOT_FOUND, "Resource missing"));
    }

    public boolean exists(String sql, Object... args) {
        return !list(sql, args).isEmpty();
    }

    public int run(String sql, Object... args) {
        return jdbc.update(sql, params(args));
    }

    public long insert(String sql, Object... args) {
        var keys = new GeneratedKeyHolder();
        jdbc.update(
                c -> {
                    var statement = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
                    var values = params(args);
                    for (int i = 0; i < values.length; i++) statement.setObject(i + 1, values[i]);
                    return statement;
                },
                keys);
        return Objects.requireNonNull(keys.getKey()).longValue();
    }

    // One transaction-scoped writer across instances, including cross-event changes.
    public void lock() {
        run("update write_guard set revision=revision+1 where id=1");
    }

    public void audit(String action, long id) {
        run(
                "insert into audit_logs(userId,actionName,targetId,createdAt) values(?,?,?,?)",
                me(),
                action,
                id,
                now());
    }

    public void notifyUser(long uid, String message) {
        run(
                "insert into notifications(userId,message,createdAt) values(?,?,?)",
                uid,
                message,
                now());
    }
}
