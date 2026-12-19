package com.volnet.backend.integration;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import tools.jackson.databind.*;

import java.nio.file.*;
import java.util.*;

@SpringBootTest
@ActiveProfiles("test")
public class WorkflowTest {
    @Autowired WebApplicationContext context;
    @Autowired ObjectMapper json;
    MockMvc mvc;
    String token = "";
    String password = UUID.randomUUID().toString();

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    JsonNode call(
            org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder<?>
                    req,
            int code)
            throws Exception {
        if (!token.isEmpty()) req.header("Authorization", "Bearer " + token);
        var res = mvc.perform(req).andReturn().getResponse();
        assertEquals(
                code,
                res.getStatus(),
                res.getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
        return json.readTree(res.getContentAsByteArray()).path("data");
    }

    JsonNode send(String path, Object body) throws Exception {
        return call(
                post("/api/v1" + path)
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(body)),
                200);
    }

    JsonNode read(String path) throws Exception {
        return call(get("/api/v1" + path), 200);
    }

    long register(String name) throws Exception {
        token = "";
        String email = UUID.randomUUID() + "@example.invalid";
        var body = Map.of("email", email, "displayName", name, "password", password);
        long id =
                call(
                                post("/api/v1/auth/register")
                                        .contentType("application/json")
                                        .content(json.writeValueAsBytes(body)),
                                201)
                        .asLong();
        token = send("/auth/login", body).path("accessToken").asString();
        return id;
    }

    JsonNode upload(String event, String file) throws Exception {
        return call(
                multipart("/api/v1" + event + "/imports")
                        .file(
                                new MockMultipartFile(
                                        "file",
                                        file,
                                        "text/csv",
                                        Files.readAllBytes(Path.of("src/test/resources", file)))),
                200);
    }

    @Test
    void sessions() throws Exception {
        String email = UUID.randomUUID() + "@example.invalid";
        var body = Map.of("email", email, "displayName", "Example", "password", password);
        call(
                post("/api/v1/auth/register")
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(body)),
                201);
        var session = send("/auth/login", body);
        var refresh = Map.of("refreshToken", session.path("refreshToken").asString());
        var rotated = send("/auth/refresh", refresh);
        call(
                post("/api/v1/auth/refresh")
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(refresh)),
                401);
        token = session.path("accessToken").asString();
        call(get("/api/v1/me"), 401);
        token = rotated.path("accessToken").asString();
        read("/me");
        send("/auth/logout", Map.of());
        call(get("/api/v1/me"), 401);
    }

    @Test
    void weekend() throws Exception {
        call(get("/api/v1/me"), 401);
        long coordinator = register("Coordinator");
        String coord = token;
        register("Organizer");
        String owner = token;
        long org = send("/organizations", Map.of("name", "Weekend")).asLong();
        var event =
                send(
                        "/events",
                        Map.of(
                                "orgId",
                                org,
                                "title",
                                "Weekend",
                                "visibility",
                                "PUBLIC",
                                "zone",
                                "UTC",
                                "starts",
                                "2099-12-19T00:00:00Z",
                                "ends",
                                "2099-12-21T00:00:00Z"));
        String path = "/events/" + event.path("id").asLong();
        send(path + "/publish", Map.of());
        token = coord;
        call(get("/api/v1" + path + "/assignments"), 403);
        token = owner;
        send(
                "/organizations/" + org + "/members",
                Map.of("userId", coordinator, "role", "COORDINATOR"));
        long member =
                read("/organizations/" + org + "/members")
                        .valueStream()
                        .filter(r -> r.path("userId").asLong() == coordinator)
                        .findFirst()
                        .orElseThrow()
                        .path("id")
                        .asLong();
        send(path + "/coordinators", Map.of("memberId", member));
        var people = upload(path, "voluntari.demo.csv");
        assertEquals(5, people.path("uniqueVolunteers").asInt());
        assertEquals(people.path("batchId"), upload(path, "voluntari.demo.csv").path("batchId"));
        assertEquals(14, upload(path, "ture.csv").path("shifts").asInt());
        register("Demo Tester");
        String volunteer = token;
        long app =
                send(
                                path + "/applications",
                                Map.of("availability", "sat morning", "preference", "Înregistrare"))
                        .asLong();
        token = owner;
        send("/applications/" + app + "/approve", Map.of());
        var preview = send(path + "/assignments/generate", Map.of());
        assertEquals(83, preview.at("/plan/minimumPositions").asInt());
        assertTrue(
                preview.at("/plan/coverage")
                        .valueStream()
                        .anyMatch(
                                c ->
                                        c.path("code").asString().equals("T14")
                                                && c.path("missing").asInt() == 5));
        send(path + "/schedule/confirm", Map.of("versionId", preview.path("versionId").asLong()));
        send(path + "/schedule/publish", Map.of());
        token = coord;
        var a =
                read(path + "/assignments")
                        .valueStream()
                        .filter(r -> r.path("displayName").asString().equals("Demo Tester"))
                        .findFirst()
                        .orElseThrow();
        assertEquals("T01", a.path("code").asString());
        String assignment = "/assignments/" + a.path("id").asLong();
        send(assignment + "/check-in?at=2099-12-19T08:30:00Z", Map.of());
        for (int i = 0; i < 2; i++)
            assertEquals(
                    210,
                    send(assignment + "/check-out?at=2099-12-19T12:00:00Z", Map.of())
                            .path("workedMinutes")
                            .asInt());
        call(
                put("/api/v1" + assignment + "/rating")
                        .contentType("application/json")
                        .content("{\"score\":5}"),
                200);
        token = volunteer;
        assertEquals(35, read("/me/statistics").at("/0/xp").asInt());
        long membership = read("/organizations").at("/0/membershipId").asLong();
        token = owner;
        var incident = Map.of("incident", "demo", "reason", "test");
        for (int i = 0; i < 2; i++) send("/memberships/" + membership + "/penalties", incident);
        token = volunteer;
        assertEquals(4, read("/me/statistics").at("/0/rating").asInt());
        assertEquals(2, read("/me/statistics").at("/0/chances").asInt());
        token = "";
        var schedule = read("/public" + path + "/schedule");
        assertEquals(
                210, schedule.valueStream().mapToInt(r -> r.path("workedMinutes").asInt()).sum());
        assertFalse(
                schedule.toString()
                        .matches(".*(email|phone|age|notes|ratings|penalties|@|373600).*"));
    }

    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test
    void trialExpires() throws Exception {
        register("Host");
        String owner = token;
        var org = send("/organizations", Map.of("name", "Trial")).asLong();
        var event =
                send(
                        "/events",
                        Map.of(
                                "orgId",
                                org,
                                "title",
                                "Volunteer day",
                                "visibility",
                                "PUBLIC",
                                "zone",
                                "UTC",
                                "starts",
                                "2099-12-19T00:00:00Z",
                                "ends",
                                "2099-12-21T00:00:00Z"));
        String path = "/events/" + event.path("id").asLong();
        send(path + "/publish", Map.of());
        token = "";
        var guest =
                Map.of(
                        "email",
                        UUID.randomUUID() + "@example.invalid",
                        "password",
                        password,
                        "displayName",
                        "Guest");
        var trial =
                send(
                        "/public" + path + "/trial-requests",
                        Map.of(
                                "account",
                                guest,
                                "availability",
                                Map.of("availability", "sat morning")));
        long id = trial.path("trialId").asLong();
        token = owner;
        send("/trial-requests/" + id + "/approve", Map.of());
        token = send("/auth/login", guest).path("accessToken").asString();
        read("/me/trial");
        call(
                post("/api/v1/organizations")
                        .contentType("application/json")
                        .content("{\"name\":\"Forbidden\"}"),
                403);
        String guestToken = token;
        token = owner;
        upload(path, "ture.csv");
        var preview = send(path + "/assignments/generate", Map.of());
        send(path + "/schedule/confirm", Map.of("versionId", preview.path("versionId").asLong()));
        var assignment = read(path + "/assignments").get(0);
        String action = "/assignments/" + assignment.path("id").asLong();
        send(action + "/check-in?at=2099-12-19T08:30:00Z", Map.of());
        send(action + "/check-out?at=2099-12-19T12:00:00Z", Map.of());
        token = guestToken;
        send(path + "/feedback", Map.of("score", 5));
        jdbc.update(
                "update trial_accounts set expiresAt=? where id=?",
                java.time.LocalDateTime.of(2000, 1, 1, 0, 0),
                id);
        call(get("/api/v1/me"), 401);
        token = owner;
        send("/trial-accounts/" + id + "/validate", Map.of());
        token = "";
        token = send("/auth/login", guest).path("accessToken").asString();
        assertFalse(read("/me").path("guest").asBoolean());
        assertEquals(210, read("/me/statistics").at("/0/workedMinutes").asInt());
    }

    @Test
    void replacementNeedsConsentAndRevalidates() throws Exception {
        register("Host");
        String owner = token;
        var org = send("/organizations", Map.of("name", "Replacement")).asLong();
        var event =
                send(
                        "/events",
                        Map.of(
                                "orgId",
                                org,
                                "title",
                                "Day",
                                "visibility",
                                "PUBLIC",
                                "zone",
                                "UTC",
                                "starts",
                                "2099-12-19T00:00:00Z",
                                "ends",
                                "2099-12-21T00:00:00Z"));
        long eventId = event.path("id").asLong();
        String path = "/events/" + eventId;
        send(path + "/publish", Map.of());
        long shift =
                send(
                                path + "/shifts",
                                Map.of(
                                        "code",
                                        "Desk",
                                        "positionName",
                                        "Desk",
                                        "starts",
                                        "2099-12-19T08:00:00Z",
                                        "ends",
                                        "2099-12-19T12:00:00Z",
                                        "minimum",
                                        1,
                                        "maximum",
                                        1))
                        .asLong();
        register("First");
        String first = token;
        var app = send(path + "/applications", Map.of("availability", "sat morning")).asLong();
        register("Second");
        String second = token;
        var other = send(path + "/applications", Map.of("availability", "sat morning")).asLong();
        token = owner;
        send("/applications/" + app + "/approve", Map.of());
        send("/applications/" + other + "/approve", Map.of());
        var candidates = read("/shifts/" + shift + "/candidates");
        long original = candidates.get(0).asLong(), candidate = candidates.get(1).asLong();
        long assignment =
                send(path + "/assignments", Map.of("shiftId", shift, "profileId", original))
                        .asLong();
        token = first;
        long request =
                send(
                                "/requests",
                                Map.of(
                                        "eventId",
                                        eventId,
                                        "kind",
                                        "REPLACEMENT",
                                        "assignmentId",
                                        assignment,
                                        "candidateId",
                                        candidate,
                                        "reason",
                                        "Private reason"))
                        .asLong();
        String action = "/requests/" + request;
        token = owner;
        call(
                post("/api/v1" + action + "/decision")
                        .contentType("application/json")
                        .content("{\"approve\":true}"),
                409);
        token = second;
        assertFalse(read(action).has("reason"));
        send(action + "/confirm", Map.of());
        token = owner;
        send(action + "/decision", Map.of("approve", true));
        assertEquals(candidate, read(path + "/assignments").at("/0/profileId").asLong());
    }

    @Test
    void concurrentBooking() throws Exception {
        register("Host");
        var org = send("/organizations", Map.of("name", "Concurrent")).asLong();
        var event =
                send(
                        "/events",
                        Map.of(
                                "orgId",
                                org,
                                "title",
                                "Day",
                                "visibility",
                                "PUBLIC",
                                "zone",
                                "UTC",
                                "starts",
                                "2099-12-19T00:00:00Z",
                                "ends",
                                "2099-12-21T00:00:00Z"));
        String path = "/events/" + event.path("id").asLong();
        upload(path, "voluntari.demo.csv");
        long shift =
                send(
                                path + "/shifts",
                                Map.of(
                                        "code",
                                        "Weekend",
                                        "positionName",
                                        "Desk",
                                        "starts",
                                        "2099-12-20T20:00:00Z",
                                        "ends",
                                        "2099-12-20T23:00:00Z",
                                        "minimum",
                                        1,
                                        "maximum",
                                        1))
                        .asLong();
        long profile = read("/shifts/" + shift + "/candidates").get(0).asLong();
        var args = json.writeValueAsBytes(Map.of("shiftId", shift, "profileId", profile));
        var barrier = new java.util.concurrent.CyclicBarrier(2);
        java.util.concurrent.Callable<Integer> attempt =
                () -> {
                    barrier.await(5, java.util.concurrent.TimeUnit.SECONDS);
                    return mvc.perform(
                                    post("/api/v1" + path + "/assignments")
                                            .header("Authorization", "Bearer " + token)
                                            .contentType("application/json")
                                            .content(args))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                };
        try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = executor.submit(attempt);
            var second = executor.submit(attempt);
            var results = new ArrayList<>(List.of(first.get(), second.get()));
            Collections.sort(results);
            assertEquals(List.of(200, 409), results);
        }
        var id = read(path + "/assignments").at("/0/id").asLong();
        send("/assignments/" + id + "/lock", Map.of());
        call(delete("/api/v1/assignments/" + id), 409);
        assertEquals(
                1,
                send(path + "/assignments/generate", Map.of())
                        .at("/plan/totalAssignments")
                        .asInt());
    }

    @Test
    void contract() throws Exception {
        var res = mvc.perform(get("/v3/api-docs")).andReturn().getResponse();
        assertEquals(200, res.getStatus());
        var spec = json.readTree(res.getContentAsByteArray());
        assertTrue(spec.path("paths").size() > 40);
        Files.writeString(Path.of("target/openapi.json"), spec.toPrettyString());
    }
}
