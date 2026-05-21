package com.mmmail.server.commercial.oidc;

import com.mmmail.common.exception.BizException;
import com.mmmail.common.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class OidcRuntimeSettings {

    private final boolean enabled;

    public OidcRuntimeSettings(@Value("${mmmail.oidc.enabled:false}") boolean enabled) {
        this.enabled = enabled;
    }

    public boolean enabled() {
        return enabled;
    }

    public void requireEnabled() {
        if (!enabled) {
            throw new BizException(ErrorCode.FORBIDDEN, "OIDC SSO is disabled by runtime configuration");
        }
    }
}
