package com.mmmail.server;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.mmmail.common.exception.BizException;
import com.mmmail.common.exception.ErrorCode;
import com.mmmail.common.exception.GlobalExceptionHandler;
import com.mmmail.common.model.Result;
import com.mmmail.server.commercial.CommercialLicenseStatusMapper;
import com.mmmail.server.commercial.CommercialLicenseStatusReader;
import com.mmmail.server.commercial.CommercialLicenseUploadService;
import com.mmmail.server.commercial.Edition;
import com.mmmail.server.commercial.LicenseKeyVerifier;
import com.mmmail.server.commercial.LicensePublicKeyProvider;
import com.mmmail.server.commercial.LicenseState;
import com.mmmail.server.commercial.LicenseStateRepository;
import com.mmmail.server.commercial.LicenseSyncService;
import com.mmmail.server.controller.CommercialLicenseController;
import com.mmmail.server.model.dto.CommercialLicenseUploadRequest;
import com.mmmail.server.model.entity.OrgMember;
import com.mmmail.server.model.vo.CommercialLicenseStatusVo;
import com.mmmail.server.observability.RuntimeTraceService;
import com.mmmail.server.security.JwtPrincipal;
import com.mmmail.server.service.OrgAccessService;
import com.mmmail.server.service.OrgProductAccessGuardService;
import com.mmmail.server.service.AuditService;
import io.micrometer.observation.ObservationRegistry;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BackendV22LicenseManagementApiContractTest {

    private static final long ORG_ID = 99L;
    private static final long USER_ID = 42L;
    private static final Instant NOW = Instant.parse("2026-05-16T00:00:00Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void statusEndpointReturnsMissingStateForOrgWithoutLicense() {
        CommercialLicenseController controller = controller(new InMemoryLicenseStateRepository(), "");
        MockHttpServletRequest request = request("/api/v2/billing/license/status", ORG_ID);

        Result<CommercialLicenseStatusVo> result = controller.readStatus(request);

        assertThat(result.data().orgId()).isEqualTo(String.valueOf(ORG_ID));
        assertThat(result.data().state()).isEqualTo(CommercialLicenseStatusVo.State.MISSING);
        assertThat(result.data().edition()).isEqualTo("FREE");
        assertThat(result.data().requiredAction()).isEqualTo("upload-license");
        assertThat(result.data().externalBillingStatus()).isEqualTo("LICENSE_KEY");
    }

    @Test
    void uploadEndpointVerifiesLicenseWithConfiguredPublicKeyAndPersistsState() throws Exception {
        KeyPair keyPair = generateEd25519KeyPair();
        String publicKey = Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded());
        InMemoryLicenseStateRepository repository = new InMemoryLicenseStateRepository();
        AuditService auditService = mock(AuditService.class);
        CommercialLicenseController controller = controller(repository, publicKey, ORG_ID, auditService);
        String licenseKey = signLicense(keyPair.getPrivate(), validClaims(ORG_ID, NOW.plusSeconds(86400)));

        Result<CommercialLicenseStatusVo> result = controller.uploadLicense(
                new CommercialLicenseUploadRequest(licenseKey),
                request("/api/v2/billing/license", ORG_ID)
        );

        assertThat(result.data().state()).isEqualTo(CommercialLicenseStatusVo.State.ACTIVE);
        assertThat(result.data().edition()).isEqualTo("PRO");
        assertThat(result.data().features()).containsExactly("billing.admin", "license.management");
        assertThat(repository.findByOrgId(ORG_ID)).isPresent();
        assertLicenseAudit(auditService, "method=json,result=success,state=ACTIVE,edition=PRO");
    }

    @Test
    void uploadFileEndpointVerifiesOfflineLicenseFileAndPersistsSignedMaterial() throws Exception {
        KeyPair keyPair = generateEd25519KeyPair();
        String publicKey = Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded());
        InMemoryLicenseStateRepository repository = new InMemoryLicenseStateRepository();
        CommercialLicenseController controller = controller(repository, publicKey);
        String licenseKey = signLicense(keyPair.getPrivate(), validClaims(ORG_ID, NOW.plusSeconds(86400)));
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "mmmail-license.json",
                "application/json",
                OBJECT_MAPPER.writeValueAsBytes(Map.of("licenseKey", licenseKey))
        );

        Result<CommercialLicenseStatusVo> result = controller.uploadLicenseFile(
                file,
                request("/api/v2/billing/license/file", ORG_ID)
        );

        LicenseState state = repository.findByOrgId(ORG_ID).orElseThrow();
        assertThat(result.data().state()).isEqualTo(CommercialLicenseStatusVo.State.ACTIVE);
        assertThat(state.signedLicenseKey()).isEqualTo(licenseKey);
        assertThat(state.claimsJson()).contains("\"licenseId\"", "\"product\":\"MMMail\"");
    }

    @Test
    void uploadFileEndpointMapsFrameworkRequestErrorsToInvalidArgument() throws Exception {
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller(new InMemoryLicenseStateRepository(), "unused"))
                .setControllerAdvice(new GlobalExceptionHandler(report -> {
                }))
                .build();

        mvc.perform(multipart("/api/v2/billing/license/file")
                        .header(OrgProductAccessGuardService.ACTIVE_ORG_HEADER, ORG_ID))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_ARGUMENT.getCode()));

        mvc.perform(post("/api/v2/billing/license/file")
                        .header(OrgProductAccessGuardService.ACTIVE_ORG_HEADER, ORG_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_ARGUMENT.getCode()));
    }

    @Test
    void uploadEndpointRejectsInvalidLicensesWithoutSavingState() throws Exception {
        KeyPair trusted = generateEd25519KeyPair();
        KeyPair wrong = generateEd25519KeyPair();
        String publicKey = Base64.getEncoder().encodeToString(trusted.getPublic().getEncoded());

        assertUploadRejected(publicKey, tamperSignature(signLicense(
                trusted.getPrivate(),
                validClaims(ORG_ID, NOW.plusSeconds(86400))
        )), "SIGNATURE_INVALID");
        assertUploadRejected(publicKey, signLicense(
                trusted.getPrivate(),
                validClaims(ORG_ID, NOW.minusSeconds(1))
        ), "EXPIRED");
        assertUploadRejected(publicKey, signLicense(
                trusted.getPrivate(),
                validClaims(ORG_ID + 1, NOW.plusSeconds(86400))
        ), "ORG_MISMATCH");
        assertUploadRejected(publicKey, signLicense(
                wrong.getPrivate(),
                validClaims(ORG_ID, NOW.plusSeconds(86400))
        ), "SIGNATURE_INVALID");
    }

    @Test
    void uploadEndpointAuditsRejectedLicenseWithoutLeakingSignedMaterial() throws Exception {
        KeyPair trusted = generateEd25519KeyPair();
        String publicKey = Base64.getEncoder().encodeToString(trusted.getPublic().getEncoded());
        String licenseKey = tamperSignature(signLicense(trusted.getPrivate(), validClaims(ORG_ID, NOW.plusSeconds(86400))));
        InMemoryLicenseStateRepository repository = new InMemoryLicenseStateRepository();
        AuditService auditService = mock(AuditService.class);
        CommercialLicenseController controller = controller(repository, publicKey, ORG_ID, auditService);

        assertThatThrownBy(() -> controller.uploadLicense(
                new CommercialLicenseUploadRequest(licenseKey),
                request("/api/v2/billing/license", ORG_ID)
        )).isInstanceOf(BizException.class);

        assertThat(repository.findByOrgId(ORG_ID)).isEmpty();
        assertLicenseAudit(auditService, "method=json,result=failure,reason=SIGNATURE_INVALID");
    }

    @Test
    void licenseManagementRequiresOrgContextAndConfiguredPublicKey() {
        CommercialLicenseController noOrgController = controller(new InMemoryLicenseStateRepository(), "unused", null);
        CommercialLicenseController noKeyController = controller(new InMemoryLicenseStateRepository(), "");

        assertThatThrownBy(() -> noOrgController.readStatus(request("/api/v2/billing/license/status", null)))
                .isInstanceOfSatisfying(BizException.class, error -> {
                    BizException exception = (BizException) error;
                    assertThat(exception.getCode()).isEqualTo(ErrorCode.V2_ENTITLEMENT_REQUIRED.getCode());
                })
                .hasMessageContaining("upgradeAction=select-org");

        assertThatThrownBy(() -> noKeyController.uploadLicense(
                new CommercialLicenseUploadRequest("header.payload.signature"),
                request("/api/v2/billing/license", ORG_ID)
        ))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("MMMAIL_LICENSE_PUBLIC_KEY");
    }

    private CommercialLicenseController controller(LicenseStateRepository repository, String publicKey) {
        return controller(repository, publicKey, ORG_ID);
    }

    private CommercialLicenseController controller(
            LicenseStateRepository repository,
            String publicKey,
            Long activeOrgId
    ) {
        return controller(repository, publicKey, activeOrgId, mock(AuditService.class));
    }

    private CommercialLicenseController controller(
            LicenseStateRepository repository,
            String publicKey,
            Long activeOrgId,
            AuditService auditService
    ) {
        authenticate();
        OrgProductAccessGuardService guardService = mock(OrgProductAccessGuardService.class);
        OrgAccessService orgAccessService = mock(OrgAccessService.class);
        CommercialLicenseStatusMapper mapper = new CommercialLicenseStatusMapper(OBJECT_MAPPER, FIXED_CLOCK);
        LicensePublicKeyProvider keyProvider = new LicensePublicKeyProvider(publicKey);
        LicenseKeyVerifier verifier = new LicenseKeyVerifier(OBJECT_MAPPER, FIXED_CLOCK);
        LicenseSyncService syncService = new LicenseSyncService(
                verifier,
                repository,
                OBJECT_MAPPER,
                new RuntimeTraceService(ObservationRegistry.create())
        );
        when(guardService.resolveActiveOrgId(org.mockito.ArgumentMatchers.any())).thenReturn(activeOrgId);
        if (activeOrgId != null) {
            when(orgAccessService.requireManageMember(USER_ID, activeOrgId)).thenReturn(orgOwner(activeOrgId));
        }
        return new CommercialLicenseController(
                orgAccessService,
                guardService,
                new CommercialLicenseStatusReader(repository, mapper, verifier, keyProvider),
                new CommercialLicenseUploadService(syncService, keyProvider, mapper, OBJECT_MAPPER),
                auditService
        );
    }

    private void assertLicenseAudit(AuditService auditService, String expectedDetail) {
        ArgumentCaptor<String> detail = ArgumentCaptor.forClass(String.class);
        verify(auditService).record(eq(USER_ID), eq("license.upload"), detail.capture(), any(), eq(ORG_ID));
        assertThat(detail.getValue()).contains(expectedDetail);
        assertThat(detail.getValue()).doesNotContain("licenseKey", "header.payload", "signature");
    }

    private void authenticate() {
        JwtPrincipal principal = new JwtPrincipal(USER_ID, "owner@mmmail.local", "USER", 1, 7L);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null)
        );
    }

    private OrgMember orgOwner(Long orgId) {
        OrgMember member = new OrgMember();
        member.setOrgId(orgId);
        member.setUserId(USER_ID);
        member.setRole("OWNER");
        member.setStatus("ACTIVE");
        return member;
    }

    private MockHttpServletRequest request(String path, Long orgId) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        if (orgId != null) {
            request.addHeader(OrgProductAccessGuardService.ACTIVE_ORG_HEADER, String.valueOf(orgId));
        }
        return request;
    }

    private static KeyPair generateEd25519KeyPair() throws Exception {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    private static String signLicense(PrivateKey privateKey, Map<String, Object> claims) throws Exception {
        String header = encodeJson(Map.of("alg", "EdDSA", "typ", "MMMail-License"));
        String payload = encodeJson(claims);
        String signingInput = header + "." + payload;
        Signature signature = Signature.getInstance("Ed25519");
        signature.initSign(privateKey);
        signature.update(signingInput.getBytes(StandardCharsets.UTF_8));
        return signingInput + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(signature.sign());
    }

    private static String encodeJson(Map<String, Object> value) throws Exception {
        byte[] json = OBJECT_MAPPER.writeValueAsBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json);
    }

    private static Map<String, Object> validClaims(long orgId, Instant expiresAt) {
        return Map.of(
                "licenseId", "lic-" + orgId,
                "product", "MMMail",
                "orgId", orgId,
                "edition", "PRO",
                "seats", 12,
                "features", List.of("license.management", "billing.admin"),
                "issuedAt", NOW.minusSeconds(60).toString(),
                "expiresAt", expiresAt.toString()
        );
    }

    private static String tamperSignature(String licenseKey) {
        int signatureIndex = licenseKey.lastIndexOf('.');
        byte[] signature = Base64.getUrlDecoder().decode(licenseKey.substring(signatureIndex + 1));
        signature[0] = (byte) (signature[0] ^ 0x01);
        return licenseKey.substring(0, signatureIndex + 1)
                + Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
    }

    private void assertUploadRejected(String publicKey, String licenseKey, String reason) {
        InMemoryLicenseStateRepository repository = new InMemoryLicenseStateRepository();
        CommercialLicenseController controller = controller(repository, publicKey);

        assertThatThrownBy(() -> controller.uploadLicense(
                new CommercialLicenseUploadRequest(licenseKey),
                request("/api/v2/billing/license", ORG_ID)
        ))
                .isInstanceOf(BizException.class)
                .hasMessageContaining(reason);
        assertThat(repository.findByOrgId(ORG_ID)).isEmpty();
    }

    private static final class InMemoryLicenseStateRepository implements LicenseStateRepository {
        private final Map<Long, LicenseState> states = new ConcurrentHashMap<>();

        @Override
        public void save(LicenseState state) {
            states.put(state.orgId(), state);
        }

        @Override
        public Optional<LicenseState> findByOrgId(long orgId) {
            return Optional.ofNullable(states.get(orgId));
        }
    }
}
