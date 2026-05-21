package com.mmmail.server.commercial;

import com.mmmail.common.exception.BizException;
import com.mmmail.common.exception.ErrorCode;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class JdbcEditionContextResolver implements EditionContextResolver {

    private static final String WORKSPACE_EDITION_SQL = """
            select edition from org_workspace where id = ? and deleted = 0 limit 1
            """;

    private final SubscriptionStateRepository subscriptionStateRepository;
    private final LicenseStateRepository licenseStateRepository;
    private final LicenseKeyVerifier licenseKeyVerifier;
    private final LicensePublicKeyProvider publicKeyProvider;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    @Autowired
    public JdbcEditionContextResolver(
            SubscriptionStateRepository subscriptionStateRepository,
            LicenseStateRepository licenseStateRepository,
            LicenseKeyVerifier licenseKeyVerifier,
            LicensePublicKeyProvider publicKeyProvider,
            JdbcTemplate jdbcTemplate
    ) {
        this(
                subscriptionStateRepository,
                licenseStateRepository,
                licenseKeyVerifier,
                publicKeyProvider,
                jdbcTemplate,
                Clock.systemUTC()
        );
    }

    JdbcEditionContextResolver(
            SubscriptionStateRepository subscriptionStateRepository,
            LicenseStateRepository licenseStateRepository,
            LicenseKeyVerifier licenseKeyVerifier,
            LicensePublicKeyProvider publicKeyProvider,
            JdbcTemplate jdbcTemplate,
            Clock clock
    ) {
        this.subscriptionStateRepository = subscriptionStateRepository;
        this.licenseStateRepository = licenseStateRepository;
        this.licenseKeyVerifier = licenseKeyVerifier;
        this.publicKeyProvider = publicKeyProvider;
        this.jdbcTemplate = jdbcTemplate;
        this.clock = clock;
    }

    @Override
    public EditionContext resolve(Long orgId) {
        if (orgId == null) {
            throw new IllegalArgumentException("orgId is required");
        }
        return resolveContext(orgId);
    }

    private EditionContext resolveContext(long orgId) {
        Optional<EditionContext> licenseContext = licenseContext(orgId);
        if (licenseContext.isPresent()) {
            return licenseContext.get();
        }
        Optional<EditionContext> subscriptionContext = subscriptionContext(orgId);
        if (subscriptionContext.isPresent()) {
            return subscriptionContext.get();
        }
        return workspaceContext(orgId);
    }

    private Optional<EditionContext> subscriptionContext(long orgId) {
        return subscriptionStateRepository.findByOrgId(orgId)
                .map(state -> editionContext(orgId, subscriptionEdition(state)));
    }

    private Optional<EditionContext> licenseContext(long orgId) {
        Optional<LicenseState> licenseState = licenseStateRepository.findByOrgId(orgId);
        if (licenseState.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(verifiedLicenseContext(licenseState.get()));
    }

    private EditionContext verifiedLicenseContext(LicenseState state) {
        requireActiveLicense(state);
        if (!state.hasSignedLicenseKey()) {
            throw licenseDenied(state.orgId(), LicenseFailureReason.FORMAT_INVALID);
        }
        try {
            LicenseClaims claims = licenseKeyVerifier.verify(
                    state.signedLicenseKey(),
                    state.orgId(),
                    publicKeyProvider.requirePublicKey()
            );
            return new EditionContext(state.orgId(), claims.edition(), claims.features());
        } catch (LicenseVerificationException ex) {
            throw licenseDenied(state.orgId(), ex.reason());
        }
    }

    private void requireActiveLicense(LicenseState state) {
        if (state.status() != LicenseStatus.ACTIVE) {
            throw licenseDenied(state.orgId(), LicenseFailureReason.CLAIMS_INVALID);
        }
        if (!state.expiresAt().isAfter(clock.instant())) {
            throw licenseDenied(state.orgId(), LicenseFailureReason.EXPIRED);
        }
    }

    private EditionContext workspaceContext(long orgId) {
        List<Edition> editions = jdbcTemplate.query(
                WORKSPACE_EDITION_SQL,
                (rs, rowNum) -> Edition.valueOf(rs.getString("edition")),
                orgId
        );
        if (editions.isEmpty()) {
            throw new BizException(ErrorCode.ORG_NOT_FOUND, "Organization workspace not found: orgId=" + orgId);
        }
        return editionContext(orgId, editions.getFirst());
    }

    private boolean isPaidStatus(SubscriptionStatus status) {
        return status == SubscriptionStatus.TRIAL || status == SubscriptionStatus.ACTIVE;
    }

    private Edition subscriptionEdition(SubscriptionState state) {
        if (isPaidSubscriptionState(state)) {
            return planEdition(state.plan());
        }
        return Edition.FREE;
    }

    private boolean isPaidSubscriptionState(SubscriptionState state) {
        return state.provider() == BillingProviderType.WEBHOOK && isPaidStatus(state.status());
    }

    private Edition planEdition(SubscriptionPlan plan) {
        return switch (plan) {
            case FREE -> Edition.FREE;
            case PRO -> Edition.PRO;
            case BUSINESS -> Edition.BUSINESS;
        };
    }

    private EditionContext editionContext(long orgId, Edition edition) {
        return new EditionContext(orgId, edition, FeatureCode.featuresForEdition(edition));
    }

    private BizException licenseDenied(long orgId, LicenseFailureReason reason) {
        String message = "License verification failed: orgId=%s, reason=%s, upgradeAction=upload-license"
                .formatted(orgId, reason);
        return new BizException(ErrorCode.V2_ENTITLEMENT_REQUIRED, message);
    }
}
