package com.mmmail.server.commercial.oidc;

import java.time.Instant;
import java.util.Optional;

public interface OidcStateRepository {

    void save(OidcStateRecord record);

    Optional<OidcStateRecord> consumeActive(String state, String callbackUri, Instant now, Instant consumedAt);
}
