package com.mmmail.server;

import com.mmmail.common.exception.BizException;
import com.mmmail.common.exception.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.mmmail.server.commercial.Edition;
import com.mmmail.server.commercial.EditionContext;
import com.mmmail.server.commercial.FeatureCode;
import com.mmmail.server.commercial.FeatureGate;
import com.mmmail.server.commercial.BillingProviderType;
import com.mmmail.server.commercial.JdbcEditionContextResolver;
import com.mmmail.server.commercial.LicenseState;
import com.mmmail.server.commercial.LicenseStateRepository;
import com.mmmail.server.commercial.LicenseStatus;
import com.mmmail.server.commercial.LicenseKeyVerifier;
import com.mmmail.server.commercial.LicensePublicKeyProvider;
import com.mmmail.server.commercial.RequiresEdition;
import com.mmmail.server.commercial.RequiresFeature;
import com.mmmail.server.commercial.SubscriptionPlan;
import com.mmmail.server.commercial.SubscriptionState;
import com.mmmail.server.commercial.SubscriptionStateRepository;
import com.mmmail.server.commercial.SubscriptionStatus;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BackendV22EditionCoreContractTest {

    @Test
    void editionOrderShouldKeepFreeProBusinessBoundaries() {
        assertThat(Edition.FREE.allows(Edition.FREE)).isTrue();
        assertThat(Edition.FREE.allows(Edition.PRO)).isFalse();
        assertThat(Edition.PRO.allows(Edition.FREE)).isTrue();
        assertThat(Edition.PRO.allows(Edition.BUSINESS)).isFalse();
        assertThat(Edition.BUSINESS.allows(Edition.PRO)).isTrue();
    }

    @Test
    void featureRegistryShouldResolveStableCodesAndRequiredEditions() {
        assertThat(FeatureCode.fromCode("license.management")).isEqualTo(FeatureCode.LICENSE_MANAGEMENT);
        assertThat(FeatureCode.fromCode("oidc.sso")).isEqualTo(FeatureCode.OIDC_SSO);
        assertThat(FeatureCode.LICENSE_MANAGEMENT.requiredEdition()).isEqualTo(Edition.PRO);
        assertThat(FeatureCode.OIDC_SSO.requiredEdition()).isEqualTo(Edition.BUSINESS);
    }

    @Test
    void featureGateShouldRejectFeatureBelowRequiredEditionWithExplicitError() {
        FeatureGate gate = new FeatureGate();
        EditionContext context = new EditionContext(7L, Edition.FREE);

        assertThatThrownBy(() -> gate.requireFeature(context, FeatureCode.LICENSE_MANAGEMENT))
                .isInstanceOf(BizException.class)
                .satisfies(error -> assertThat(((BizException) error).getCode())
                        .isEqualTo(ErrorCode.V2_ENTITLEMENT_REQUIRED.getCode()))
                .hasMessageContaining("requiredEdition=PRO")
                .hasMessageContaining("currentEdition=FREE")
                .hasMessageContaining("upgradeAction=upgrade");
    }

    @Test
    void editionResolverShouldPreferVerifiedOfflineLicenseBeforeSubscriptionState() throws Exception {
        KeyPair keyPair = generateEd25519KeyPair();
        String licenseKey = signLicense(keyPair.getPrivate(), licenseClaims(42L, Edition.BUSINESS));
        LicenseStateRepository businessLicense = licenseRepository(Edition.BUSINESS, licenseKey);

        JdbcEditionContextResolver canceledSubscription = resolver(
                subscriptionRepository(SubscriptionPlan.BUSINESS, SubscriptionStatus.CANCELED),
                businessLicense,
                publicKey(keyPair)
        );
        assertThat(canceledSubscription.resolve(42L).edition()).isEqualTo(Edition.BUSINESS);

        JdbcEditionContextResolver noSubscription = resolver(emptySubscriptionRepository(), businessLicense, publicKey(keyPair));
        assertThat(noSubscription.resolve(42L).edition()).isEqualTo(Edition.BUSINESS);

        JdbcEditionContextResolver wrongKey = resolver(
                subscriptionRepository(SubscriptionPlan.BUSINESS, SubscriptionStatus.ACTIVE),
                businessLicense,
                publicKey(generateEd25519KeyPair())
        );
        assertThatThrownBy(() -> wrongKey.resolve(42L))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("SIGNATURE_INVALID");
    }

    @Test
    void editionResolverShouldUseSubscriptionStateWhenNoOfflineLicenseExists() {
        JdbcEditionContextResolver resolver = resolver(
                subscriptionRepository(SubscriptionPlan.PRO, SubscriptionStatus.ACTIVE),
                emptyLicenseRepository(),
                ""
        );

        assertThat(resolver.resolve(42L).edition()).isEqualTo(Edition.PRO);
    }

    @Test
    void editionResolverShouldNotGrantPaidEditionFromNoneProviderSubscriptionState() {
        JdbcEditionContextResolver resolver = resolver(
                subscriptionRepository(SubscriptionPlan.BUSINESS, SubscriptionStatus.ACTIVE, BillingProviderType.NONE),
                emptyLicenseRepository(),
                ""
        );

        assertThat(resolver.resolve(42L).edition()).isEqualTo(Edition.FREE);
    }

    @Test
    void editionResolverShouldNotGrantPaidEditionFromWorkspaceColumnFallback() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        when(jdbcTemplate.query(anyString(), any(RowMapper.class), org.mockito.ArgumentMatchers.eq(42L)))
                .thenReturn(List.of(1L));
        JdbcEditionContextResolver resolver = resolver(
                emptySubscriptionRepository(),
                emptyLicenseRepository(),
                "",
                jdbcTemplate
        );

        assertThat(resolver.resolve(42L).edition()).isEqualTo(Edition.FREE);
    }

    @Test
    void featureGateShouldUseVerifiedLicenseFeatureClaims() throws Exception {
        KeyPair keyPair = generateEd25519KeyPair();
        String licenseKey = signLicense(keyPair.getPrivate(), licenseClaims(
                42L,
                Edition.BUSINESS,
                List.of("license.management", "billing.admin")
        ));
        EditionContext context = resolver(
                emptySubscriptionRepository(),
                licenseRepository(Edition.BUSINESS, licenseKey),
                publicKey(keyPair)
        ).resolve(42L);

        assertThat(context.edition()).isEqualTo(Edition.BUSINESS);
        assertThatThrownBy(() -> new FeatureGate().requireFeature(context, FeatureCode.OIDC_SSO))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("feature=oidc.sso");
    }

    @Test
    void annotationsShouldExposeEditionAndFeatureContracts() throws Exception {
        RequiresEdition edition = EditionFixture.class.getAnnotation(RequiresEdition.class);
        RequiresFeature feature = FeatureFixture.class.getAnnotation(RequiresFeature.class);

        assertThat(edition.value()).isEqualTo(Edition.PRO);
        assertThat(feature.value()).isEqualTo(FeatureCode.OIDC_SSO);
    }

    @Test
    void v36MigrationShouldInitializeEditionCoreWithoutCollidingWithExistingVersions() throws Exception {
        Path migration = resolveRepoRoot()
                .resolve("backend/mmmail-server/src/main/resources/db/migration/V36__edition_init.sql");
        String sql = Files.readString(migration);

        assertThat(sql).contains("alter table org_workspace add column edition");
        assertThat(sql).contains("default 'FREE'");
        assertThat(sql).contains("edition.free");
        assertThat(sql).contains("schema_version = '36'");
    }

    private Path resolveRepoRoot() {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null && !Files.isDirectory(current.resolve("scripts"))) {
            current = current.getParent();
        }
        assertThat(current).isNotNull();
        return current;
    }

    private JdbcEditionContextResolver resolver(
            SubscriptionStateRepository subscriptionRepository,
            LicenseStateRepository licenseRepository,
            String publicKey
    ) {
        return new JdbcEditionContextResolver(
                subscriptionRepository,
                licenseRepository,
                new LicenseKeyVerifier(new ObjectMapper()),
                new LicensePublicKeyProvider(publicKey),
                new JdbcTemplate()
        );
    }

    private JdbcEditionContextResolver resolver(
            SubscriptionStateRepository subscriptionRepository,
            LicenseStateRepository licenseRepository,
            String publicKey,
            JdbcTemplate jdbcTemplate
    ) {
        return new JdbcEditionContextResolver(
                subscriptionRepository,
                licenseRepository,
                new LicenseKeyVerifier(new ObjectMapper()),
                new LicensePublicKeyProvider(publicKey),
                jdbcTemplate
        );
    }

    private SubscriptionStateRepository subscriptionRepository(SubscriptionPlan plan, SubscriptionStatus status) {
        return subscriptionRepository(plan, status, BillingProviderType.WEBHOOK);
    }

    private SubscriptionStateRepository subscriptionRepository(
            SubscriptionPlan plan,
            SubscriptionStatus status,
            BillingProviderType provider
    ) {
        SubscriptionState state = new SubscriptionState(
                42L,
                plan,
                status,
                provider,
                Instant.now()
        );
        return new SubscriptionStateRepository() {
            @Override
            public void save(SubscriptionState ignored) {
            }

            @Override
            public Optional<SubscriptionState> findByOrgId(long orgId) {
                return Optional.of(state);
            }
        };
    }

    private SubscriptionStateRepository emptySubscriptionRepository() {
        return new SubscriptionStateRepository() {
            @Override
            public void save(SubscriptionState ignored) {
            }

            @Override
            public Optional<SubscriptionState> findByOrgId(long orgId) {
                return Optional.empty();
            }
        };
    }

    private LicenseStateRepository licenseRepository(Edition edition, String licenseKey) {
        LicenseState state = new LicenseState(
                42L,
                "{\"licenseId\":\"lic-42\",\"product\":\"MMMail\",\"edition\":\"" + edition.name() + "\"}",
                licenseKey,
                LicenseStatus.ACTIVE,
                Instant.now(),
                Instant.now().plusSeconds(3600)
        );
        return new LicenseStateRepository() {
            @Override
            public void save(LicenseState ignored) {
            }

            @Override
            public Optional<LicenseState> findByOrgId(long orgId) {
                return Optional.of(state);
            }
        };
    }

    private LicenseStateRepository emptyLicenseRepository() {
        return new LicenseStateRepository() {
            @Override
            public void save(LicenseState ignored) {
            }

            @Override
            public Optional<LicenseState> findByOrgId(long orgId) {
                return Optional.empty();
            }
        };
    }

    private static KeyPair generateEd25519KeyPair() throws Exception {
        return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    }

    private static String publicKey(KeyPair keyPair) {
        return Base64.getEncoder().encodeToString(keyPair.getPublic().getEncoded());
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
        byte[] json = new ObjectMapper().writeValueAsBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json);
    }

    private static Map<String, Object> licenseClaims(long orgId, Edition edition) {
        return licenseClaims(
                orgId,
                edition,
                List.of("license.management", "billing.admin", "oidc.sso")
        );
    }

    private static Map<String, Object> licenseClaims(long orgId, Edition edition, List<String> features) {
        return Map.of(
                "licenseId", "lic-" + orgId,
                "product", "MMMail",
                "orgId", orgId,
                "edition", edition.name(),
                "seats", 12,
                "features", features,
                "issuedAt", Instant.now().minusSeconds(60).toString(),
                "expiresAt", Instant.now().plusSeconds(3600).toString()
        );
    }

    @RequiresEdition(Edition.PRO)
    private static final class EditionFixture {
    }

    @RequiresFeature(FeatureCode.OIDC_SSO)
    private static final class FeatureFixture {
    }
}
