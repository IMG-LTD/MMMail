package com.mmmail.server.controller;

import com.mmmail.common.exception.BizException;
import com.mmmail.common.exception.ErrorCode;
import com.mmmail.common.model.Result;
import com.mmmail.server.commercial.CommercialLicenseStatusReader;
import com.mmmail.server.commercial.CommercialLicenseUploadService;
import com.mmmail.server.commercial.Edition;
import com.mmmail.server.model.dto.CommercialLicenseUploadRequest;
import com.mmmail.server.model.vo.CommercialLicenseStatusVo;
import com.mmmail.server.service.AuditService;
import com.mmmail.server.service.OrgAccessService;
import com.mmmail.server.service.OrgProductAccessGuardService;
import com.mmmail.server.util.SecurityUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v2/billing/license")
public class CommercialLicenseController {

    private final OrgAccessService orgAccessService;
    private final OrgProductAccessGuardService orgProductAccessGuardService;
    private final CommercialLicenseStatusReader statusReader;
    private final CommercialLicenseUploadService uploadService;
    private final AuditService auditService;

    public CommercialLicenseController(
            OrgAccessService orgAccessService,
            OrgProductAccessGuardService orgProductAccessGuardService,
            CommercialLicenseStatusReader statusReader,
            CommercialLicenseUploadService uploadService,
            AuditService auditService
    ) {
        this.orgAccessService = orgAccessService;
        this.orgProductAccessGuardService = orgProductAccessGuardService;
        this.statusReader = statusReader;
        this.uploadService = uploadService;
        this.auditService = auditService;
    }

    @GetMapping("/status")
    public Result<CommercialLicenseStatusVo> readStatus(HttpServletRequest request) {
        return Result.success(statusReader.readStatus(activeOrgId(request)));
    }

    @PostMapping
    public Result<CommercialLicenseStatusVo> uploadLicense(
            @Valid @RequestBody CommercialLicenseUploadRequest requestBody,
            HttpServletRequest request
    ) {
        long orgId = activeOrgId(request);
        return uploadWithAudit(orgId, "json", request, () -> uploadService.upload(orgId, requestBody));
    }

    @PostMapping(path = "/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<CommercialLicenseStatusVo> uploadLicenseFile(
            @RequestPart("file") MultipartFile file,
            HttpServletRequest request
    ) {
        long orgId = activeOrgId(request);
        return uploadWithAudit(orgId, "file", request, () -> uploadService.uploadFile(orgId, file));
    }

    private Result<CommercialLicenseStatusVo> uploadWithAudit(
            long orgId,
            String method,
            HttpServletRequest request,
            LicenseUploadAction action
    ) {
        try {
            CommercialLicenseStatusVo status = action.upload();
            recordAudit(orgId, successDetail(orgId, method, status), request);
            return Result.success(status);
        } catch (RuntimeException ex) {
            recordAudit(orgId, failureDetail(orgId, method, ex), request);
            throw ex;
        }
    }

    private long activeOrgId(HttpServletRequest request) {
        Long orgId = orgProductAccessGuardService.resolveActiveOrgId(request);
        if (orgId == null) {
            throw missingOrgError();
        }
        orgAccessService.requireManageMember(SecurityUtils.currentUserId(), orgId);
        return orgId;
    }

    private BizException missingOrgError() {
        String message = "Edition required: orgId=missing, requiredEdition=%s, currentEdition=UNKNOWN, upgradeAction=select-org"
                .formatted(Edition.PRO);
        return new BizException(ErrorCode.V2_ENTITLEMENT_REQUIRED, message);
    }

    private void recordAudit(long orgId, String detail, HttpServletRequest request) {
        auditService.record(SecurityUtils.currentUserId(), "license.upload", detail, request.getRemoteAddr(), orgId);
    }

    private String successDetail(long orgId, String method, CommercialLicenseStatusVo status) {
        return "orgId=%s,method=%s,result=success,state=%s,edition=%s"
                .formatted(orgId, method, status.state(), status.edition());
    }

    private String failureDetail(long orgId, String method, RuntimeException ex) {
        return "orgId=%s,method=%s,result=failure,reason=%s"
                .formatted(orgId, method, auditReason(ex));
    }

    private String auditReason(RuntimeException ex) {
        String message = ex.getMessage();
        if (message == null || message.isBlank()) {
            return ex.getClass().getSimpleName();
        }
        int reasonIndex = message.lastIndexOf("reason=");
        return reasonIndex < 0 ? ex.getClass().getSimpleName() : message.substring(reasonIndex + "reason=".length());
    }

    @FunctionalInterface
    private interface LicenseUploadAction {
        CommercialLicenseStatusVo upload();
    }
}
