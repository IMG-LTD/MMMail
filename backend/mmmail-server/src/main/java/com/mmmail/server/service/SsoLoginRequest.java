package com.mmmail.server.service;

public record SsoLoginRequest(Long orgId, String email, String ipAddress, String providerSubject) {
}
