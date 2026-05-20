package com.mmmail.server.commercial;

import java.util.Set;

public record EditionContext(Long orgId, Edition edition, Set<FeatureCode> features) {

    public EditionContext(Long orgId, Edition edition) {
        this(orgId, edition, FeatureCode.featuresForEdition(edition));
    }

    public EditionContext {
        if (orgId == null) {
            throw new IllegalArgumentException("orgId is required");
        }
        if (edition == null) {
            throw new IllegalArgumentException("edition is required");
        }
        if (features == null) {
            throw new IllegalArgumentException("features is required");
        }
        features = Set.copyOf(features);
    }

    public boolean hasFeature(FeatureCode featureCode) {
        return features.contains(featureCode);
    }
}
