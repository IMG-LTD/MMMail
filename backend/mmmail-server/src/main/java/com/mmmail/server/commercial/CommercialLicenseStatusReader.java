package com.mmmail.server.commercial;

import com.mmmail.server.model.vo.CommercialLicenseStatusVo;
import org.springframework.stereotype.Service;

@Service
public class CommercialLicenseStatusReader {

    private final LicenseStateRepository repository;
    private final CommercialLicenseStatusMapper mapper;
    private final LicenseKeyVerifier verifier;
    private final LicensePublicKeyProvider publicKeyProvider;

    public CommercialLicenseStatusReader(
            LicenseStateRepository repository,
            CommercialLicenseStatusMapper mapper,
            LicenseKeyVerifier verifier,
            LicensePublicKeyProvider publicKeyProvider
    ) {
        this.repository = repository;
        this.mapper = mapper;
        this.verifier = verifier;
        this.publicKeyProvider = publicKeyProvider;
    }

    public CommercialLicenseStatusVo readStatus(long orgId) {
        return repository.findByOrgId(orgId)
                .map(this::verifiedStatus)
                .orElseGet(() -> mapper.missing(orgId));
    }

    private CommercialLicenseStatusVo verifiedStatus(LicenseState state) {
        if (!state.hasSignedLicenseKey()) {
            return mapper.verificationFailed(state, LicenseFailureReason.FORMAT_INVALID);
        }
        try {
            LicenseClaims claims = verifier.verify(
                    state.signedLicenseKey(),
                    state.orgId(),
                    publicKeyProvider.requirePublicKey()
            );
            return mapper.fromClaims(state, claims);
        } catch (LicenseVerificationException ex) {
            return mapper.verificationFailed(state, ex.reason());
        }
    }
}
