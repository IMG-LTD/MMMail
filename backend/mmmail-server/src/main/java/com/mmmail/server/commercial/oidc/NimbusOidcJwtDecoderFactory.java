package com.mmmail.server.commercial.oidc;

import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

@Component
public class NimbusOidcJwtDecoderFactory implements OidcJwtDecoderFactory {

    @Override
    public Jwt decode(String issuerUri, String idToken) {
        return NimbusJwtDecoder.withIssuerLocation(issuerUri).build().decode(idToken);
    }
}
