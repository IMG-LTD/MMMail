package com.mmmail.server.service;

import org.springframework.stereotype.Service;

/**
 * Backward-compatible wrapper around {@link PublicShareRateLimiter} so existing
 * call sites that historically depended on the drive-only limiter continue to
 * compile and behave identically. New callers should depend on
 * {@link PublicShareRateLimiter} directly with their own module name.
 */
@Service
public class DrivePublicShareRateLimiter {

    private static final String MODULE = "drive";

    private final PublicShareRateLimiter delegate;

    public DrivePublicShareRateLimiter(PublicShareRateLimiter delegate) {
        this.delegate = delegate;
    }

    public boolean isLimited(String token, String ipAddress, String action) {
        return delegate.isLimited(MODULE, token, ipAddress, action);
    }
}
