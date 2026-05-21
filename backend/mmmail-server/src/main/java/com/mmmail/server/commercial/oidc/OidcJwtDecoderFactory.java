package com.mmmail.server.commercial.oidc;

import org.springframework.security.oauth2.jwt.Jwt;

@FunctionalInterface
public interface OidcJwtDecoderFactory {
    Jwt decode(String issuerUri, String idToken);
}
