package com.mmmail.server.controller;

import com.mmmail.common.exception.BizException;
import com.mmmail.common.exception.ErrorCode;
import com.mmmail.common.model.Result;
import com.mmmail.server.commercial.FeatureCode;
import com.mmmail.server.commercial.oidc.OidcAuthorizationStartRequest;
import com.mmmail.server.commercial.oidc.OidcAuthorizationStartVo;
import com.mmmail.server.commercial.oidc.OidcCallbackResult;
import com.mmmail.server.commercial.oidc.OidcConfigUpsertRequest;
import com.mmmail.server.commercial.oidc.OidcConfigVo;
import com.mmmail.server.commercial.oidc.OidcSsoService;
import com.mmmail.server.security.AuthCookieService;
import com.mmmail.server.security.CommercialAuthorizationGate;
import com.mmmail.server.security.SecurityRateLimitService;
import com.mmmail.server.service.OrgAccessService;
import com.mmmail.server.util.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OidcSsoController {

    private final CommercialAuthorizationGate commercialAuthorizationGate;
    private final OrgAccessService orgAccessService;
    private final OidcSsoService oidcSsoService;
    private final AuthCookieService authCookieService;
    private final SecurityRateLimitService securityRateLimitService;

    public OidcSsoController(
            CommercialAuthorizationGate commercialAuthorizationGate,
            OrgAccessService orgAccessService,
            OidcSsoService oidcSsoService,
            AuthCookieService authCookieService,
            SecurityRateLimitService securityRateLimitService
    ) {
        this.commercialAuthorizationGate = commercialAuthorizationGate;
        this.orgAccessService = orgAccessService;
        this.oidcSsoService = oidcSsoService;
        this.authCookieService = authCookieService;
        this.securityRateLimitService = securityRateLimitService;
    }

    @GetMapping("/api/v2/orgs/{orgId}/oidc/config")
    public Result<OidcConfigVo> config(@PathVariable Long orgId, HttpServletRequest request) {
        enforceConfigAccess(request, orgId);
        return Result.success(oidcSsoService.config(orgId));
    }

    @PutMapping("/api/v2/orgs/{orgId}/oidc/config")
    public Result<OidcConfigVo> saveConfig(
            @PathVariable Long orgId,
            @RequestBody OidcConfigUpsertRequest body,
            HttpServletRequest request
    ) {
        enforceConfigAccess(request, orgId);
        return Result.success(oidcSsoService.saveConfig(orgId, body));
    }

    @PostMapping("/api/v2/auth/oidc/login")
    public Result<OidcAuthorizationStartVo> start(@RequestBody OidcAuthorizationStartRequest request, HttpServletRequest httpRequest) {
        securityRateLimitService.recordOidcLoginStartAttempt(httpRequest.getRemoteAddr());
        return Result.success(oidcSsoService.start(request));
    }

    @GetMapping("/api/v2/auth/oidc/callback")
    public Result<OidcCallbackResult> callback(
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String code,
            @RequestParam(name = "error", required = false) String error,
            @RequestParam(name = "error_description", required = false) String errorDescription,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        rejectCallbackFailure(error, errorDescription);
        requireCallbackParams(state, code);
        OidcCallbackResult result = oidcSsoService.callback(
                state,
                code,
                request.getRequestURL().toString(),
                request.getRemoteAddr()
        );
        authCookieService.attachAuthCookies(
                response,
                result.auth().refreshToken(),
                AuthCookieService.V2_AUTH_COOKIE_PATH
        );
        return Result.success(result);
    }

    private void enforceConfigAccess(HttpServletRequest request, Long orgId) {
        orgAccessService.requireManageMember(SecurityUtils.currentUserId(), orgId);
        commercialAuthorizationGate.enforceFeature(request, orgId, FeatureCode.OIDC_SSO);
    }

    private void rejectCallbackFailure(String error, String errorDescription) {
        if (!StringUtils.hasText(error)) {
            return;
        }
        throw new BizException(ErrorCode.INVALID_ARGUMENT, "OIDC callback failed: reason=" + error.trim());
    }

    private void requireCallbackParams(String state, String code) {
        if (!StringUtils.hasText(state) || !StringUtils.hasText(code)) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "OIDC callback requires state and code");
        }
    }
}
