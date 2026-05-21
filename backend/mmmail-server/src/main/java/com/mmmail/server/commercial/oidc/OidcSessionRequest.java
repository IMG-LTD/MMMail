package com.mmmail.server.commercial.oidc;

public record OidcSessionRequest(Long orgId, String subject, String email, String ipAddress) {
}
