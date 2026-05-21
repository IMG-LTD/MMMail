package com.mmmail.server.compliance;

public interface DsrSubjectAccessVerifier {
    void requireActiveSubject(Long orgId, Long subjectUserId);
}
