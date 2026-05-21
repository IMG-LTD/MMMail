package com.mmmail.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mmmail.foundation.tenant.TenantScopeHeaders;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BackendV22SelfHostedOnboardingContractTest {

    private static final String BOOTSTRAP_TOKEN = "owner-bootstrap-token-32-bytes-aa";
    private static final String DB_URL = """
            jdbc:h2:mem:mmmail_onboarding_%s;MODE=MySQL;DATABASE_TO_LOWER=TRUE;\
            CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1;DB_CLOSE_ON_EXIT=FALSE\
            """.formatted(Long.toHexString(System.nanoTime()));

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.driver-class-name", () -> "org.h2.Driver");
        registry.add("spring.datasource.url", () -> DB_URL);
        registry.add("spring.datasource.username", () -> "sa");
        registry.add("spring.datasource.password", () -> "test-password");
        registry.add("spring.flyway.enabled", () -> "false");
        registry.add("spring.sql.init.mode", () -> "always");
        registry.add("mmmail.bootstrap.admin-token", () -> BOOTSTRAP_TOKEN);
    }

    @Test
    @Sql(statements = {
            "update org_member set status = 'DECLINED', deleted = 1 where user_id in (1, 2)",
            "update user_account set deleted = 1 where id in (1, 2)"
    })
    void firstSelfHostedRegistrationShouldRequireBootstrapToken() throws Exception {
        mockMvc.perform(post("/api/v2/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "v22-onboarding-missing-token@mmmail.local",
                                  "password": "Password@123",
                                  "displayName": "Missing Token Owner"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(10003))
                .andExpect(jsonPath("$.message").value("Bootstrap admin token is required"));
    }

    @Test
    @Sql(statements = {
            "update org_member set status = 'DECLINED', deleted = 1 where user_id in (1, 2)",
            "update user_account set deleted = 1 where id in (1, 2)"
    })
    void firstSelfHostedRegistrationShouldCreateOwnerOrgForLicenseUpload() throws Exception {
        MvcResult registerResult = mockMvc.perform(post("/api/v2/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-MMMail-Bootstrap-Token", BOOTSTRAP_TOKEN)
                        .content("""
                                {
                                  "email": "v22-onboarding-owner@mmmail.local",
                                  "password": "Password@123",
                                  "displayName": "Self Hosted Owner"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.user.role").value("ADMIN"))
                .andExpect(jsonPath("$.data.currentOrgId").isNotEmpty())
                .andReturn();

        JsonNode payload = readData(registerResult);
        String token = payload.path("accessToken").asText();
        String orgId = payload.path("currentOrgId").asText();
        assertThat(textValues(payload.path("entitlements"))).contains("admin", "admin.read");

        mockMvc.perform(get("/api/v1/orgs")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(orgId))
                .andExpect(jsonPath("$.data[0].role").value("OWNER"));

        mockMvc.perform(get("/api/v2/billing/license/status")
                        .header("Authorization", "Bearer " + token)
                        .header(TenantScopeHeaders.ORG_ID, orgId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.orgId").value(orgId))
                .andExpect(jsonPath("$.data.state").value("MISSING"));
    }

    private JsonNode readData(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private List<String> textValues(JsonNode arrayNode) {
        List<String> values = new ArrayList<>();
        arrayNode.forEach(value -> values.add(value.asText()));
        return values;
    }
}
