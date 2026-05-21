package com.mmmail.server.compliance;

import com.mmmail.common.exception.BizException;
import com.mmmail.common.exception.ErrorCode;
import com.mmmail.server.service.OrgAccessService;
import org.springframework.stereotype.Service;

@Service
public class OrgMemberDsrSubjectAccessVerifier implements DsrSubjectAccessVerifier {

    private final OrgAccessService orgAccessService;

    public OrgMemberDsrSubjectAccessVerifier(OrgAccessService orgAccessService) {
        this.orgAccessService = orgAccessService;
    }

    @Override
    public void requireActiveSubject(Long orgId, Long subjectUserId) {
        if (orgId == null || subjectUserId == null) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "DSR subjectUserId and orgId are required");
        }
        orgAccessService.requireActiveMember(subjectUserId, orgId);
    }
}
