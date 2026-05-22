package com.mmmail.server.config;

import com.mmmail.server.commercial.LicensePublicKeyProvider;
import com.mmmail.server.security.JwtSecretProvider;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class StartupConfigValidator {

    private static final Set<String> FORBIDDEN_VALUES = new HashSet<>(Set.of(
            "change-me",
            "please-change-me-before-production-use",
            "nacos",
            "root"
    ));
    private static final List<String> FORBIDDEN_PREFIXES = List.of("replace-with-");

    private final Environment environment;

    @Value("${mmmail.jwt-secret}")
    private String jwtSecret;

    @Value("${mmmail.jwt-secret-file:}")
    private String jwtSecretFile;

    @Value("${mmmail.billing.webhook.secret:}")
    private String billingWebhookSecret;

    @Value("${mmmail.billing.provider:none}")
    private String billingProvider;

    @Value("${mmmail.license.allow-local-public-key-override:false}")
    private boolean licenseAllowLocalPublicKeyOverride;

    @Value("${mmmail.license.public-key:}")
    private String licensePublicKey;

    @Value("${mmmail.bootstrap.admin-token:}")
    private String bootstrapAdminToken;

    @Value("${mmmail.oidc.client-secret:}")
    private String oidcClientSecret;

    @Value("${mmmail.cors-allowed-origins}")
    private String corsAllowedOrigins;

    @Value("${mmmail.auth.cookie.secure:false}")
    private boolean authCookieSecure;

    @Value("${mmmail.auth.cookie.secure-override:false}")
    private boolean authCookieSecureOverride;

    @Value("${mmmail.public-base-url:}")
    private String publicBaseUrl;

    @Value("${spring.datasource.url}")
    private String datasourceUrl;

    @Value("${spring.datasource.username}")
    private String datasourceUsername;

    @Value("${spring.datasource.password}")
    private String datasourcePassword;

    @Value("${mmmail.runtime.nacos-enabled:true}")
    private boolean nacosEnabled;

    @Value("${spring.cloud.nacos.username:}")
    private String nacosUsername;

    @Value("${spring.cloud.nacos.password:}")
    private String nacosPassword;

    @Value("${mmmail.drive.storage-root}")
    private String driveStorageRoot;

    @Value("${mmmail.drive.recycle-bin.retention-days}")
    private Integer driveRecycleBinRetentionDays;

    @Value("${mmmail.drive.preview-text-max-bytes}")
    private Integer drivePreviewTextMaxBytes;

    @Value("${mmmail.drive.public-share-rate-limit.window-seconds}")
    private Integer drivePublicShareRateLimitWindowSeconds;

    @Value("${mmmail.drive.public-share-rate-limit.max-requests}")
    private Integer drivePublicShareRateLimitMaxRequests;

    @Value("${mmmail.drive.public-share-rate-limit.redis-key-prefix}")
    private String drivePublicShareRateLimitRedisKeyPrefix;

    public StartupConfigValidator(Environment environment) {
        this.environment = environment;
    }

    @PostConstruct
    public void validate() {
        List<String> errors = new ArrayList<>();
        boolean prodProfile = Arrays.asList(environment.getActiveProfiles()).contains("prod");
        String resolvedJwtSecret = resolveJwtSecret(errors);

        if (resolvedJwtSecret != null && resolvedJwtSecret.length() < 32) {
            errors.add("`mmmail.jwt-secret` must be at least 32 characters");
        }

        validateNotBlank("mmmail.cors-allowed-origins", corsAllowedOrigins, errors);
        validateCorsAllowedOrigins(prodProfile, errors);

        validateCoreConfig(errors);
        validateNacosConfig(prodProfile, errors);
        validateBillingWebhookConfig(errors);
        validateLicenseOverrideConfig(errors);
        validateProdSecurity(prodProfile, resolvedJwtSecret, errors);
        validateProdCookieSecurity(prodProfile, errors);

        if (prodProfile && corsAllowedOrigins != null) {
            String normalized = corsAllowedOrigins.toLowerCase();
            if (normalized.contains("localhost") || normalized.contains("127.0.0.1")) {
                errors.add("`mmmail.cors-allowed-origins` must not include localhost in prod profile");
            }
        }

        if (!errors.isEmpty()) {
            throw new IllegalStateException("Startup configuration validation failed: " + String.join("; ", errors));
        }
    }

    private void validateCorsAllowedOrigins(boolean prodProfile, List<String> errors) {
        if (corsAllowedOrigins == null || corsAllowedOrigins.isBlank()) {
            return;
        }
        for (String rawOrigin : corsAllowedOrigins.split(",")) {
            String origin = rawOrigin.trim();
            if (origin.isEmpty()) {
                continue;
            }
            if (isBareWildcard(origin)) {
                errors.add("`mmmail.cors-allowed-origins` cannot contain bare wildcard `" + origin
                        + "`; specify explicit origins or fully-qualified subdomain patterns like `https://*.example.com`");
                continue;
            }
            if (prodProfile && origin.contains("*") && !isFqdnSubdomainWildcard(origin)) {
                errors.add("`mmmail.cors-allowed-origins` entry `" + origin
                        + "` is not a fully-qualified subdomain wildcard; reject in prod profile to prevent subdomain takeover");
            }
        }
    }

    private static boolean isBareWildcard(String origin) {
        return "*".equals(origin)
                || "*://*".equals(origin)
                || origin.startsWith("*://")
                || "https://*".equals(origin)
                || "http://*".equals(origin);
    }

    private static boolean isFqdnSubdomainWildcard(String origin) {
        // Allow https://*.example.com or http://*.example.com (single wildcard,
        // immediately followed by a dot, then a host name with at least one
        // labeled segment).
        if (!origin.startsWith("https://*.") && !origin.startsWith("http://*.")) {
            return false;
        }
        String hostPart = origin.substring(origin.indexOf("*.") + 2);
        if (hostPart.isEmpty() || hostPart.startsWith(".") || hostPart.contains("*")) {
            return false;
        }
        return hostPart.contains(".");
    }

    private void validateProdCookieSecurity(boolean prodProfile, List<String> errors) {
        if (!prodProfile) {
            return;
        }
        if (publicBaseUrl == null || !publicBaseUrl.toLowerCase().startsWith("https://")) {
            return;
        }
        if (!authCookieSecure) {
            if (authCookieSecureOverride) {
                System.err.println("[StartupConfigValidator] WARNING: mmmail.auth.cookie.secure-override=true accepted; "
                        + "auth cookies will ship without the Secure flag despite https public base url. "
                        + "Use this only behind a TLS-terminating reverse proxy that re-adds the flag.");
                return;
            }
            errors.add("`mmmail.auth.cookie.secure` must be true in prod profile when `mmmail.public-base-url` starts with https://; "
                    + "set `mmmail.auth.cookie.secure-override=true` only if a TLS terminator reissues the cookie");
        }
    }

    private void validateCoreConfig(List<String> errors) {
        validateNotBlank("spring.datasource.url", datasourceUrl, errors);
        validateNotBlank("spring.datasource.username", datasourceUsername, errors);
        validateNotBlank("spring.datasource.password", datasourcePassword, errors);
        validateNotBlank("mmmail.drive.storage-root", driveStorageRoot, errors);
        validatePositive("mmmail.drive.recycle-bin.retention-days", driveRecycleBinRetentionDays, errors);
        validatePositive("mmmail.drive.preview-text-max-bytes", drivePreviewTextMaxBytes, errors);
        validatePositive("mmmail.drive.public-share-rate-limit.window-seconds", drivePublicShareRateLimitWindowSeconds, errors);
        validatePositive("mmmail.drive.public-share-rate-limit.max-requests", drivePublicShareRateLimitMaxRequests, errors);
        validateNotBlank("mmmail.drive.public-share-rate-limit.redis-key-prefix", drivePublicShareRateLimitRedisKeyPrefix, errors);
    }

    private void validateNacosConfig(boolean prodProfile, List<String> errors) {
        if (!nacosEnabled) {
            return;
        }

        validateNotBlank("spring.cloud.nacos.username", nacosUsername, errors);
        validateNotBlank("spring.cloud.nacos.password", nacosPassword, errors);

        if (prodProfile) {
            validateNotForbidden("spring.cloud.nacos.username", nacosUsername, errors);
            validateNotForbidden("spring.cloud.nacos.password", nacosPassword, errors);
        }
    }

    private void validateBillingWebhookConfig(List<String> errors) {
        if (!"webhook".equalsIgnoreCase(String.valueOf(billingProvider).trim())) {
            return;
        }
        if (billingWebhookSecret == null || billingWebhookSecret.isBlank()) {
            errors.add("`mmmail.billing.webhook.secret` is required when MMMAIL_BILLING_PROVIDER=webhook");
            return;
        }
        validateNotForbidden("mmmail.billing.webhook.secret", billingWebhookSecret, errors);
        if (billingWebhookSecret != null && !billingWebhookSecret.isBlank() && billingWebhookSecret.length() < 32) {
            errors.add("`mmmail.billing.webhook.secret` must be at least 32 characters when MMMAIL_BILLING_PROVIDER=webhook");
        }
    }

    private void validateLicenseOverrideConfig(List<String> errors) {
        if (!licenseAllowLocalPublicKeyOverride) {
            return;
        }
        validateNotBlank("mmmail.license.public-key", licensePublicKey, errors);
        validateNotForbidden("mmmail.license.public-key", licensePublicKey, errors);
        if (licensePublicKey == null || licensePublicKey.isBlank() || forbiddenPlaceholder(licensePublicKey)) {
            return;
        }
        try {
            new LicensePublicKeyProvider(licensePublicKey, true).requirePublicKey();
        } catch (RuntimeException ex) {
            errors.add("`mmmail.license.public-key` must be an Ed25519 X.509 public key");
        }
    }

    private String resolveJwtSecret(List<String> errors) {
        try {
            return JwtSecretProvider.resolve(jwtSecret, jwtSecretFile);
        } catch (IllegalStateException exception) {
            errors.add(exception.getMessage());
            return null;
        }
    }

    private void validateProdSecurity(boolean prodProfile, String resolvedJwtSecret, List<String> errors) {
        if (!prodProfile) {
            return;
        }

        validateNotForbidden("spring.datasource.password", datasourcePassword, errors);
        validateNotForbidden("mmmail.jwt-secret", resolvedJwtSecret, errors);
        validateNotForbidden("mmmail.billing.webhook.secret", billingWebhookSecret, errors);
        validateNotForbidden("mmmail.license.public-key", licensePublicKey, errors);
        validateNotForbidden("mmmail.bootstrap.admin-token", bootstrapAdminToken, errors);
        validateNotForbidden("mmmail.oidc.client-secret", oidcClientSecret, errors);
    }

    private static void validateNotBlank(String field, String value, List<String> errors) {
        if (value == null || value.isBlank()) {
            errors.add("`" + field + "` is required");
        }
    }

    private static void validateNotForbidden(String field, String value, List<String> errors) {
        if (value != null && forbiddenPlaceholder(value)) {
            errors.add("`" + field + "` contains an insecure placeholder value");
        }
    }

    private static boolean forbiddenPlaceholder(String value) {
        String normalized = value.trim().toLowerCase();
        return FORBIDDEN_VALUES.contains(normalized) || FORBIDDEN_PREFIXES.stream().anyMatch(normalized::startsWith);
    }

    private static void validatePositive(String field, Integer value, List<String> errors) {
        if (value == null || value <= 0) {
            errors.add("`" + field + "` must be greater than 0");
        }
    }
}
