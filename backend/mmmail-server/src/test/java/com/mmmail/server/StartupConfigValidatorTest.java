package com.mmmail.server;

import com.mmmail.server.config.StartupConfigValidator;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StartupConfigValidatorTest {

    @Test
    void allowsMissingNacosCredentialsWhenMinimalModeDisablesNacos() {
        StartupConfigValidator validator = newValidator(false, "", "");

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    void requiresNacosCredentialsWhenNacosModeRemainsEnabled() {
        StartupConfigValidator validator = newValidator(true, "", "");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.cloud.nacos.username")
                .hasMessageContaining("spring.cloud.nacos.password");
    }

    @Test
    void acceptsJwtSecretFromFileWhenInlineSecretIsBlank() throws Exception {
        Path secretFile = Files.createTempFile("mmmail-jwt-secret", ".txt");
        Files.writeString(secretFile, "fedcba9876543210fedcba9876543210\n");
        StartupConfigValidator validator = newValidator(false, "", "");
        setField(validator, "jwtSecret", "");
        setField(validator, "jwtSecretFile", secretFile.toString());

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    void rejectsReplaceWithPlaceholdersInProdSecrets() {
        StartupConfigValidator validator = newValidator(false, "", "", true);
        setField(validator, "billingWebhookSecret", "replace-with-32-plus-char-random-secret");
        setField(validator, "licensePublicKey", "replace-with-ed25519-x509-public-key");
        setField(validator, "bootstrapAdminToken", "replace-with-32-plus-char-random-secret");
        setField(validator, "oidcClientSecret", "replace-with-oidc-client-secret");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mmmail.billing.webhook.secret")
                .hasMessageContaining("mmmail.license.public-key")
                .hasMessageContaining("mmmail.bootstrap.admin-token")
                .hasMessageContaining("mmmail.oidc.client-secret");
    }

    @Test
    void requiresWebhookSecretWhenWebhookBillingProviderIsEnabled() {
        StartupConfigValidator validator = newValidator(false, "", "");
        setField(validator, "billingProvider", "webhook");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mmmail.billing.webhook.secret")
                .hasMessageContaining("MMMAIL_BILLING_PROVIDER=webhook");
    }

    @Test
    void rejectsShortWebhookSecretWhenWebhookBillingProviderIsEnabled() {
        StartupConfigValidator validator = newValidator(false, "", "");
        setField(validator, "billingProvider", "webhook");
        setField(validator, "billingWebhookSecret", "short");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mmmail.billing.webhook.secret")
                .hasMessageContaining("at least 32 characters");
    }

    @Test
    void rejectsWebhookSecretPlaceholderWhenWebhookBillingProviderIsEnabled() {
        StartupConfigValidator validator = newValidator(false, "", "");
        setField(validator, "billingProvider", "webhook");
        setField(validator, "billingWebhookSecret", "replace-with-32-plus-char-random-secret");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mmmail.billing.webhook.secret")
                .hasMessageContaining("insecure placeholder value");
    }

    @Test
    void requiresValidLicensePublicKeyWhenLocalOverrideIsEnabled() {
        StartupConfigValidator validator = newValidator(false, "", "");
        setField(validator, "licenseAllowLocalPublicKeyOverride", true);
        setField(validator, "licensePublicKey", "not-a-public-key");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mmmail.license.public-key")
                .hasMessageContaining("Ed25519 X.509 public key");
    }

    @Test
    void rejectsBareWildcardCorsOriginInAnyProfile() {
        StartupConfigValidator validator = newValidator(false, "", "");
        setField(validator, "corsAllowedOrigins", "*");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mmmail.cors-allowed-origins")
                .hasMessageContaining("bare wildcard");
    }

    @Test
    void rejectsSchemeOnlyWildcardCorsOrigin() {
        StartupConfigValidator validator = newValidator(false, "", "");
        setField(validator, "corsAllowedOrigins", "https://*");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("bare wildcard");
    }

    @Test
    void allowsFqdnSubdomainWildcardCorsOriginInProd() {
        StartupConfigValidator validator = newValidator(false, "", "", true);
        setField(validator, "corsAllowedOrigins", "https://*.example.com");

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    void requiresSecureAuthCookieInProdWhenPublicBaseUrlIsHttps() {
        StartupConfigValidator validator = newValidator(false, "", "", true);
        setField(validator, "corsAllowedOrigins", "https://app.example.com");
        setField(validator, "publicBaseUrl", "https://app.example.com");
        setField(validator, "authCookieSecure", false);
        setField(validator, "authCookieSecureOverride", false);

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mmmail.auth.cookie.secure");
    }

    @Test
    void acceptsSecureCookieOverrideInProdBehindTlsTerminator() {
        StartupConfigValidator validator = newValidator(false, "", "", true);
        setField(validator, "corsAllowedOrigins", "https://app.example.com");
        setField(validator, "publicBaseUrl", "https://app.example.com");
        setField(validator, "authCookieSecure", false);
        setField(validator, "authCookieSecureOverride", true);

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    void doesNotRequireCookieSecureWhenPublicBaseUrlIsHttp() {
        StartupConfigValidator validator = newValidator(false, "", "");
        setField(validator, "corsAllowedOrigins", "http://localhost:3001");
        setField(validator, "publicBaseUrl", "http://localhost:3001");
        setField(validator, "authCookieSecure", false);

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    private StartupConfigValidator newValidator(boolean nacosEnabled, String username, String password) {
        return newValidator(nacosEnabled, username, password, false);
    }

    private StartupConfigValidator newValidator(boolean nacosEnabled, String username, String password, boolean prodProfile) {
        MockEnvironment environment = new MockEnvironment();
        if (prodProfile) {
            environment.setActiveProfiles("prod");
        }
        StartupConfigValidator validator = new StartupConfigValidator(environment);
        setField(validator, "jwtSecret", "0123456789abcdef0123456789abcdef");
        setField(validator, "jwtSecretFile", "");
        setField(validator, "billingWebhookSecret", "");
        setField(validator, "billingProvider", "none");
        setField(validator, "licenseAllowLocalPublicKeyOverride", false);
        setField(validator, "licensePublicKey", "");
        setField(validator, "bootstrapAdminToken", "");
        setField(validator, "oidcClientSecret", "");
        setField(validator, "corsAllowedOrigins", "http://127.0.0.1:3001");
        setField(validator, "datasourceUrl", "jdbc:mysql://127.0.0.1:3306/mmmail");
        setField(validator, "datasourceUsername", "mmmail_app");
        setField(validator, "datasourcePassword", "DbPassword123!");
        setField(validator, "nacosEnabled", nacosEnabled);
        setField(validator, "nacosUsername", username);
        setField(validator, "nacosPassword", password);
        setField(validator, "driveStorageRoot", "/tmp/mmmail-drive-test");
        setField(validator, "driveRecycleBinRetentionDays", 30);
        setField(validator, "drivePreviewTextMaxBytes", 262144);
        setField(validator, "drivePublicShareRateLimitWindowSeconds", 60);
        setField(validator, "drivePublicShareRateLimitMaxRequests", 30);
        setField(validator, "drivePublicShareRateLimitRedisKeyPrefix", "mmmail:drive:test");
        return validator;
    }

    private void setField(StartupConfigValidator validator, String name, Object value) {
        ReflectionTestUtils.setField(validator, name, value);
    }
}
