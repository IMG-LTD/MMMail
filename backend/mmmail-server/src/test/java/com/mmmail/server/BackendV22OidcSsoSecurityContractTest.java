package com.mmmail.server;

import com.mmmail.common.exception.BizException;
import com.mmmail.common.exception.ErrorCode;
import com.mmmail.common.observability.ErrorReporter;
import com.mmmail.server.commercial.Edition;
import com.mmmail.server.commercial.EditionContext;
import com.mmmail.server.commercial.FeatureGate;
import com.mmmail.server.commercial.oidc.DefaultOidcIdTokenValidator;
import com.mmmail.server.commercial.oidc.JdbcOidcStateRepository;
import com.mmmail.server.commercial.oidc.OidcAuthorizationStartRequest;
import com.mmmail.server.commercial.oidc.OidcClientConfig;
import com.mmmail.server.commercial.oidc.OidcConfigRepository;
import com.mmmail.server.commercial.oidc.OidcConfigUpsertRequest;
import com.mmmail.server.commercial.oidc.OidcRuntimeSettings;
import com.mmmail.server.commercial.oidc.OidcSsoDependencies;
import com.mmmail.server.commercial.oidc.OidcSsoService;
import com.mmmail.server.commercial.oidc.OidcStateRecord;
import com.mmmail.server.commercial.oidc.OidcStateRepository;
import com.mmmail.server.commercial.oidc.OidcStateService;
import com.mmmail.server.commercial.oidc.OidcTokenResponse;
import com.mmmail.server.commercial.oidc.OidcUserIdentity;
import com.mmmail.server.controller.OidcSsoController;
import com.mmmail.server.model.vo.AuthResponse;
import com.mmmail.server.model.vo.UserProfileVo;
import com.mmmail.server.observability.RuntimeTraceService;
import com.mmmail.server.security.AuthCookieService;
import com.mmmail.server.security.CommercialAuthorizationGate;
import com.mmmail.server.security.SecurityRateLimitService;
import com.mmmail.server.service.OrgAccessService;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BackendV22OidcSsoSecurityContractTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-05-17T02:00:00Z"), ZoneOffset.UTC);

    @Test
    void jdbcStateRepositoryShouldReturnAtomicallyConsumedState() {
        JdbcOidcStateRepository repository = new JdbcOidcStateRepository(oidcStateJdbcTemplate());
        Instant now = FIXED_CLOCK.instant();
        repository.save(new OidcStateRecord(
                "state-token",
                99L,
                "nonce-token",
                "verifier-token",
                "https://app.example.com/api/v2/auth/oidc/callback",
                "https://app.example.com/admin/oidc/complete",
                now.plusSeconds(600),
                null
        ));

        Optional<OidcStateRecord> consumed = repository.consumeActive(
                "state-token",
                "https://app.example.com/api/v2/auth/oidc/callback",
                now,
                now
        );

        assertThat(consumed).isPresent();
        assertThat(consumed.get().consumedAt()).isEqualTo(now);
        assertThat(repository.consumeActive(
                "state-token",
                "https://app.example.com/api/v2/auth/oidc/callback",
                now,
                now
        )).isEmpty();
    }

    @Test
    void serviceShouldRejectRuntimeDisabledOidcPaths() {
        OidcSsoService service = oidcService(disabledRuntimeSettings());

        assertThatThrownBy(() -> service.start(new OidcAuthorizationStartRequest(99L, "")))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("OIDC SSO is disabled by runtime configuration");
        assertThatThrownBy(() -> service.callback("state-token", "auth-code", "callback", "203.0.113.10"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("OIDC SSO is disabled by runtime configuration");
        assertThatThrownBy(() -> service.saveConfig(99L, enabledConfigRequest()))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("OIDC SSO is disabled by runtime configuration");
    }

    @Test
    void serviceShouldRejectUnsafeOidcEndpointUris() {
        OidcSsoService service = oidcService(enabledRuntimeSettings());

        assertThatThrownBy(() -> service.saveConfig(99L, enabledConfigRequest(
                "http://idp.example.com/realms/mmmail",
                "https://app.example.com/api/v2/auth/oidc/callback",
                Set.of("https://app.example.com/admin/oidc/complete")
        )))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("OIDC issuer URI must use https");
        assertThatThrownBy(() -> service.saveConfig(99L, enabledConfigRequest(
                "https://127.0.0.1/realms/mmmail",
                "https://app.example.com/api/v2/auth/oidc/callback",
                Set.of("https://app.example.com/admin/oidc/complete")
        )))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("OIDC issuer URI must use a public host");
        assertThatThrownBy(() -> service.saveConfig(99L, enabledConfigRequest(
                "https://idp.example.com/realms/mmmail",
                "http://localhost:8080/api/v2/auth/oidc/callback",
                Set.of("https://app.example.com/admin/oidc/complete")
        )))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("OIDC callback URI must use https");
    }

    @Test
    void serviceShouldAcceptPublicHttpsOidcHostsAndRootIssuer() {
        OidcSsoService service = oidcService(enabledRuntimeSettings());

        var config = service.saveConfig(99L, enabledConfigRequest(
                "https://fc.example.com",
                "https://app.example.com/api/v2/auth/oidc/callback/",
                Set.of("https://app.example.com/admin/oidc/complete/")
        ));

        assertThat(config.issuerUri()).isEqualTo("https://fc.example.com");
        assertThat(config.callbackUri()).isEqualTo("https://app.example.com/api/v2/auth/oidc/callback");
        assertThat(config.allowedPostLoginRedirectUris())
                .containsExactly("https://app.example.com/admin/oidc/complete");
    }

    @Test
    void idTokenValidatorShouldRequireVerifiedEmailClaim() {
        DefaultOidcIdTokenValidator validator = new DefaultOidcIdTokenValidator((issuerUri, token) -> idToken(false));

        assertThatThrownBy(() -> validator.validate(keycloakConfig(), oidcTokens(), "nonce-token"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("OIDC id_token email must be verified");
    }

    @Test
    void idTokenValidatorShouldExposeDecoderFailuresAsSessionInvalid() {
        DefaultOidcIdTokenValidator validator = new DefaultOidcIdTokenValidator((issuerUri, token) -> {
            throw new IllegalArgumentException("bad signature");
        });

        assertThatThrownBy(() -> validator.validate(keycloakConfig(), oidcTokens(), "nonce-token"))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("OIDC id_token validation failed");
    }

    @Test
    void idTokenValidatorShouldReturnIdentityForVerifiedEmailClaim() {
        DefaultOidcIdTokenValidator validator = new DefaultOidcIdTokenValidator((issuerUri, token) -> idToken(true));

        OidcUserIdentity identity = validator.validate(keycloakConfig(), oidcTokens(), "nonce-token");

        assertThat(identity).isEqualTo(new OidcUserIdentity("idp-subject", "owner@example.com"));
    }

    @Test
    void controllerShouldExposeOidcCallbackProviderErrorsAsBadRequests() throws Exception {
        OidcSsoService oidcSsoService = mock(OidcSsoService.class);
        MockMvc mvc = oidcCallbackMvc(oidcSsoService);

        mvc.perform(get("/api/v2/auth/oidc/callback")
                        .param("state", "state-token")
                        .param("error", "access_denied")
                        .param("error_description", "User denied consent"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_ARGUMENT.getCode()))
                .andExpect(jsonPath("$.message").value("OIDC callback failed: reason=access_denied"));
        mvc.perform(get("/api/v2/auth/oidc/callback")
                        .param("state", "state-token"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_ARGUMENT.getCode()))
                .andExpect(jsonPath("$.message").value("OIDC callback requires state and code"));

        verifyNoInteractions(oidcSsoService);
    }

    @Test
    void shouldWireOidcSecurityDocsAndGates() throws Exception {
        String service = readServerJava("commercial/oidc/OidcSsoService.java");
        String stateRepository = readServerJava("commercial/oidc/JdbcOidcStateRepository.java");
        String threatModel = read("docs/security/threat-model.md");
        String oidcDoc = read("docs/commercial/oidc-sso.md");
        String validateLocal = read("scripts/validate-local.sh");
        String ci = read(".github/workflows/ci.yml");
        String spec = read("docs/v22-open-source-commercial-spec.md");

        assertThat(service).contains(
                "runtimeSettings().requireEnabled()",
                "idTokenValidator",
                "FeatureCode.OIDC_SSO"
        );
        assertThat(stateRepository).contains(
                "consumeActive",
                "update oidc_auth_state set consumed_at = ?",
                "callback_uri = ?",
                "expires_at > ?"
        );
        assertThat(threatModel).contains("OIDC", "state", "nonce", "PKCE", "redirect_uri");
        assertThat(threatModel).contains("public HTTPS", "email_verified");
        assertThat(oidcDoc).contains("MMMAIL_OIDC_ENABLED=false", "public HTTPS", "email_verified");
        assertThat(validateLocal).contains("BackendV22OidcSsoSecurityContractTest");
        assertThat(ci).contains("BackendV22OidcSsoSecurityContractTest");
        assertThat(spec).contains("BackendV22OidcSsoSecurityContractTest");
        assertThat(readServerJava("commercial/oidc/RestClientOidcTokenExchangeClient.java"))
                .contains("RestClientException", "OIDC token exchange failed");
        assertThat(readServerJava("controller/OidcSsoController.java"))
                .contains("@RequestParam(required = false) String state")
                .contains("@RequestParam(required = false) String code")
                .contains("@RequestParam(name = \"error\", required = false) String error")
                .contains("OIDC callback failed: reason=");
        assertThat(read("backend/mmmail-common/src/main/java/com/mmmail/common/exception/GlobalExceptionHandler.java"))
                .contains("MissingServletRequestParameterException");
        assertThat(readServerJava("security/RequestActionRateLimitFilter.java"))
                .contains(
                        "/api/v2/auth/oidc/login",
                        "/api/v2/auth/oidc/callback",
                        "recordOidcLoginStartAttempt",
                        "recordOidcCallbackAttempt"
                );
    }

    private MockMvc oidcCallbackMvc(OidcSsoService oidcSsoService) {
        OidcSsoController controller = new OidcSsoController(
                mock(CommercialAuthorizationGate.class),
                mock(OrgAccessService.class),
                oidcSsoService,
                mock(AuthCookieService.class),
                mock(SecurityRateLimitService.class)
        );
        return MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new com.mmmail.common.exception.GlobalExceptionHandler(mock(ErrorReporter.class)))
                .build();
    }

    private OidcSsoService oidcService(OidcRuntimeSettings runtimeSettings) {
        InMemoryStateRepository states = new InMemoryStateRepository();
        OidcSsoDependencies dependencies = new OidcSsoDependencies(
                new InMemoryConfigRepository(),
                new OidcStateService(states, FIXED_CLOCK, tokens("state-token", "nonce-token", "verifier-token")),
                orgId -> new EditionContext(orgId, Edition.BUSINESS),
                new FeatureGate(),
                new RuntimeTraceService(ObservationRegistry.NOOP),
                (config, state, code) -> new OidcTokenResponse("id-token", "access-token", "", 300L, "Bearer"),
                (config, tokens, nonce) -> new OidcUserIdentity("idp-subject", "owner@example.com"),
                request -> new AuthResponse("access-token", "refresh-token", new UserProfileVo(
                        7L,
                        request.email(),
                        "Owner",
                        "USER",
                        "alias"
                )),
                runtimeSettings
        );
        return new OidcSsoService(dependencies);
    }

    private OidcRuntimeSettings enabledRuntimeSettings() {
        return new OidcRuntimeSettings(true);
    }

    private OidcRuntimeSettings disabledRuntimeSettings() {
        return new OidcRuntimeSettings(false);
    }

    private OidcClientConfig keycloakConfig() {
        return new OidcClientConfig(
                99L,
                true,
                "https://idp.example.com/realms/mmmail",
                "mmmail-business",
                "MMMAIL_OIDC_CLIENT_SECRET",
                "https://app.example.com/api/v2/auth/oidc/callback",
                Set.of("openid", "email", "profile"),
                Set.of("https://app.example.com/admin/oidc/complete")
        );
    }

    private OidcConfigUpsertRequest enabledConfigRequest() {
        return enabledConfigRequest(
                "https://idp.example.com/realms/mmmail",
                "https://app.example.com/api/v2/auth/oidc/callback",
                Set.of("https://app.example.com/admin/oidc/complete")
        );
    }

    private OidcConfigUpsertRequest enabledConfigRequest(
            String issuerUri,
            String callbackUri,
            Set<String> allowedPostLoginRedirectUris
    ) {
        return new OidcConfigUpsertRequest(
                true,
                issuerUri,
                "mmmail-business",
                "MMMAIL_OIDC_CLIENT_SECRET",
                callbackUri,
                Set.of("openid", "email", "profile"),
                allowedPostLoginRedirectUris
        );
    }

    private OidcTokenResponse oidcTokens() {
        return new OidcTokenResponse("id-token", "access-token", "refresh-token", 300L, "Bearer");
    }

    private Jwt idToken(boolean emailVerified) {
        return new Jwt(
                "id-token",
                Instant.parse("2026-05-17T02:00:00Z"),
                Instant.parse("2026-05-17T02:05:00Z"),
                Map.of("alg", "EdDSA"),
                Map.of(
                        "iss", "https://idp.example.com/realms/mmmail",
                        "aud", "mmmail-business",
                        "sub", "idp-subject",
                        "email", "OWNER@EXAMPLE.COM",
                        "email_verified", emailVerified,
                        "nonce", "nonce-token"
                )
        );
    }

    private Supplier<String> tokens(String... values) {
        return new Supplier<>() {
            private int index;

            @Override
            public String get() {
                return values[index++];
            }
        };
    }

    private JdbcTemplate oidcStateJdbcTemplate() {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:oidc-state-" + System.nanoTime() + ";MODE=MySQL;DB_CLOSE_DELAY=-1",
                "sa",
                ""
        );
        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);
        jdbcTemplate.execute("""
                create table oidc_auth_state (
                    id bigint generated by default as identity primary key,
                    state varchar(128) not null,
                    org_id bigint not null,
                    nonce varchar(128) not null,
                    code_verifier varchar(256) not null,
                    callback_uri varchar(512) not null,
                    post_login_redirect_uri varchar(512) not null,
                    expires_at timestamp not null,
                    consumed_at timestamp null,
                    created_at timestamp not null default current_timestamp
                )
                """);
        return jdbcTemplate;
    }

    private String readServerJava(String path) throws Exception {
        return read("backend/mmmail-server/src/main/java/com/mmmail/server/" + path);
    }

    private String read(String path) throws Exception {
        return Files.readString(repoRoot().resolve(path));
    }

    private Path repoRoot() {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null && !Files.exists(current.resolve(".github/workflows/ci.yml"))) {
            current = current.getParent();
        }
        assertThat(current).isNotNull();
        return current;
    }

    private static final class InMemoryConfigRepository implements OidcConfigRepository {
        private OidcClientConfig saved;

        @Override
        public Optional<OidcClientConfig> findByOrgId(Long orgId) {
            return Optional.ofNullable(saved).filter(config -> config.orgId().equals(orgId));
        }

        @Override
        public void save(OidcClientConfig config) {
            this.saved = config;
        }
    }

    private static final class InMemoryStateRepository implements OidcStateRepository {
        @Override
        public void save(OidcStateRecord record) {
        }

        @Override
        public Optional<OidcStateRecord> consumeActive(
                String state,
                String callbackUri,
                Instant now,
                Instant consumedAt
        ) {
            return Optional.empty();
        }
    }
}
