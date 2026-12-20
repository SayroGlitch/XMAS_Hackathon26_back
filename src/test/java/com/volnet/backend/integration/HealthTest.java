package com.volnet.backend.integration;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
@ActiveProfiles("test")
class HealthTest {
    @MockitoSpyBean HikariDataSource pool;

    @Test
    void healthDoesNotBorrowConnections(@Autowired WebApplicationContext context) throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        org.mockito.Mockito.clearInvocations(pool);
        for (String path : new String[]{"/actuator/health", "/actuator/health/liveness", "/livez"}) {
            mvc.perform(get(path))
                    .andExpect(status().isOk())
                    .andExpect(content().json("{\"status\":\"UP\"}", JsonCompareMode.STRICT));
        }
        mvc.perform(get("/actuator/info")).andExpect(status().isUnauthorized());
        mvc.perform(get("/actuator/health/db")).andExpect(status().isUnauthorized());
        verify(pool, never()).getConnection();
        org.junit.jupiter.api.Assertions.assertEquals(0, pool.getMinimumIdle());
        org.junit.jupiter.api.Assertions.assertEquals(0, pool.getKeepaliveTime());
        org.junit.jupiter.api.Assertions.assertEquals(5, pool.getMaximumPoolSize());
    }

    @Test
    void previewAndDocsArePublicButPrivateRoutesRequireAuthentication(
            @Autowired WebApplicationContext context) throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(content().json(
                        """
                        {"application":"Volnet Backend","status":"Running"}
                        """, JsonCompareMode.STRICT));
        mvc.perform(get("/swagger-ui.html"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/swagger-ui/index.html"));
        mvc.perform(get("/swagger-ui/index.html")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs/swagger-config")).andExpect(status().isOk());
        for (String path : new String[]{"/api/v1/me", "/api/v1/organizations",
                "/api/v1/events/1/assignments", "/actuator/health/readiness"}) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/v1/events")).andExpect(status().isUnauthorized());
        mvc.perform(post("/actuator/health")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/me").header("Authorization", "Bearer invalid"))
                .andExpect(status().isUnauthorized());
    }
}
