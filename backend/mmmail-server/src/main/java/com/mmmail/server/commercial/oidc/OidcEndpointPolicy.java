package com.mmmail.server.commercial.oidc;

import com.mmmail.common.exception.BizException;
import com.mmmail.common.exception.ErrorCode;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

final class OidcEndpointPolicy {

    private OidcEndpointPolicy() {
    }

    static String issuerUri(String value) {
        return normalizeHttpsPublicUri(value, "OIDC issuer URI", true);
    }

    static String callbackUri(String value) {
        return normalizeHttpsPublicUri(value, "OIDC callback URI", false);
    }

    static String postLoginRedirectUri(String value) {
        return normalizeHttpsPublicUri(value, "OIDC post-login redirect URI", false);
    }

    private static String normalizeHttpsPublicUri(String value, String label, boolean allowEmptyPath) {
        URI uri = parse(value, label);
        requireHttps(uri, label);
        requirePublicHost(uri, label);
        requireNoUnsafeParts(uri, label);
        requirePath(uri, label, allowEmptyPath);
        String normalized = uri.normalize().toASCIIString();
        return normalized.endsWith("/") ? normalized.substring(0, normalized.length() - 1) : normalized;
    }

    private static URI parse(String value, String label) {
        try {
            return new URI(value == null ? "" : value.trim());
        } catch (URISyntaxException ex) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, label + " is invalid");
        }
    }

    private static void requireHttps(URI uri, String label) {
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, label + " must use https");
        }
    }

    private static void requirePublicHost(URI uri, String label) {
        String host = uri.getHost();
        if (host == null || forbiddenHost(host)) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, label + " must use a public host");
        }
    }

    private static void requireNoUnsafeParts(URI uri, String label) {
        if (uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, label + " must not include userinfo, query, or fragment");
        }
    }

    private static void requirePath(URI uri, String label, boolean allowEmptyPath) {
        if (!allowEmptyPath && (uri.getPath() == null || uri.getPath().isBlank())) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, label + " must include a path");
        }
    }

    private static boolean forbiddenHost(String host) {
        String normalized = host.toLowerCase(Locale.ROOT);
        return normalized.equals("localhost")
                || normalized.endsWith(".localhost")
                || forbiddenIpv4Literal(normalized)
                || forbiddenIpv6Literal(normalized);
    }

    private static boolean forbiddenIpv4Literal(String host) {
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        int first = octet(parts[0]);
        int second = octet(parts[1]);
        if (first < 0 || second < 0 || octet(parts[2]) < 0 || octet(parts[3]) < 0) {
            return false;
        }
        return first == 0
                || first == 10
                || first == 127
                || first == 169 && second == 254
                || first == 172 && second >= 16 && second <= 31
                || first == 192 && second == 168
                || first == 100 && second >= 64 && second <= 127
                || first >= 224 && first <= 239
                || first >= 240 && first <= 255;
    }

    private static int octet(String value) {
        try {
            int parsed = Integer.parseInt(value);
            return parsed >= 0 && parsed <= 255 ? parsed : -1;
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    private static boolean forbiddenIpv6Literal(String host) {
        String normalized = stripIpv6Brackets(host.toLowerCase(Locale.ROOT));
        if (!normalized.contains(":")) {
            return false;
        }
        return normalized.equals("::")
                || normalized.equals("::1")
                || normalized.startsWith("fc")
                || normalized.startsWith("fd")
                || normalized.startsWith("fe80:");
    }

    private static String stripIpv6Brackets(String host) {
        if (host.startsWith("[") && host.endsWith("]")) {
            return host.substring(1, host.length() - 1);
        }
        return host;
    }
}
