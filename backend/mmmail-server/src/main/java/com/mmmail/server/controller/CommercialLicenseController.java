package com.mmmail.server.controller;

import com.mmmail.common.exception.BizException;
import com.mmmail.common.exception.ErrorCode;
import com.mmmail.common.model.Result;
import com.mmmail.server.commercial.CommercialLicenseStatusReader;
import com.mmmail.server.commercial.CommercialLicenseUploadService;
import com.mmmail.server.commercial.Edition;
import com.mmmail.server.model.dto.CommercialLicenseUploadRequest;
import com.mmmail.server.model.vo.CommercialLicenseStatusVo;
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

    public CommercialLicenseController(
            OrgAccessService orgAccessService,
            OrgProductAccessGuardService orgProductAccessGuardService,
            CommercialLicenseStatusReader statusReader,
            CommercialLicenseUploadService uploadService
    ) {
        this.orgAccessService = orgAccessService;
        this.orgProductAccessGuardService = orgProductAccessGuardService;
        this.statusReader = statusReader;
        this.uploadService = uploadService;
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
        return Result.success(uploadService.upload(activeOrgId(request), requestBody));
    }

    @PostMapping(path = "/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<CommercialLicenseStatusVo> uploadLicenseFile(
            @RequestPart("file") MultipartFile file,
            HttpServletRequest request
    ) {
        return Result.success(uploadService.uploadFile(activeOrgId(request), file));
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
}
