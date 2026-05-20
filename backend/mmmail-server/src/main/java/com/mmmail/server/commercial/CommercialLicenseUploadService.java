package com.mmmail.server.commercial;

import com.mmmail.common.exception.BizException;
import com.mmmail.common.exception.ErrorCode;
import com.mmmail.server.model.dto.CommercialLicenseUploadRequest;
import com.mmmail.server.model.vo.CommercialLicenseStatusVo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

@Service
public class CommercialLicenseUploadService {

    private static final long MAX_LICENSE_FILE_BYTES = 64L * 1024L;

    private final LicenseSyncService syncService;
    private final LicensePublicKeyProvider publicKeyProvider;
    private final CommercialLicenseStatusMapper mapper;
    private final ObjectMapper objectMapper;

    public CommercialLicenseUploadService(
            LicenseSyncService syncService,
            LicensePublicKeyProvider publicKeyProvider,
            CommercialLicenseStatusMapper mapper,
            ObjectMapper objectMapper
    ) {
        this.syncService = syncService;
        this.publicKeyProvider = publicKeyProvider;
        this.mapper = mapper;
        this.objectMapper = objectMapper;
    }

    public CommercialLicenseStatusVo upload(long orgId, CommercialLicenseUploadRequest request) {
        return verifyAndSave(orgId, requireLicenseKey(request));
    }

    public CommercialLicenseStatusVo uploadFile(long orgId, MultipartFile file) {
        return verifyAndSave(orgId, requireLicenseFile(file));
    }

    private CommercialLicenseStatusVo verifyAndSave(long orgId, String licenseKey) {
        try {
            LicenseState state = syncService.syncLicense(licenseKey, orgId, publicKeyProvider.requirePublicKey());
            return mapper.fromState(state);
        } catch (LicenseVerificationException ex) {
            throw new BizException(
                    ErrorCode.INVALID_ARGUMENT,
                    "license verification failed: reason=" + ex.reason()
            );
        }
    }

    private String requireLicenseKey(CommercialLicenseUploadRequest request) {
        if (request == null || !StringUtils.hasText(request.licenseKey())) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "licenseKey is required");
        }
        return request.licenseKey().trim();
    }

    private String requireLicenseFile(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "license file is required");
        }
        if (file.getSize() > MAX_LICENSE_FILE_BYTES) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "license file exceeds 64 KiB");
        }
        return parseLicenseFile(file);
    }

    private String parseLicenseFile(MultipartFile file) {
        try {
            String content = new String(file.getBytes(), StandardCharsets.UTF_8).trim();
            if (!StringUtils.hasText(content)) {
                throw new BizException(ErrorCode.INVALID_ARGUMENT, "license file is empty");
            }
            return extractLicenseKey(content);
        } catch (IOException ex) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "license file cannot be read");
        }
    }

    private String extractLicenseKey(String content) {
        if (!content.startsWith("{")) {
            return content;
        }
        try {
            JsonNode root = objectMapper.readTree(content);
            JsonNode value = root.path("licenseKey");
            if (value.isTextual() && StringUtils.hasText(value.asText())) {
                return value.asText().trim();
            }
        } catch (IOException ex) {
            throw new BizException(ErrorCode.INVALID_ARGUMENT, "license file json is invalid");
        }
        throw new BizException(ErrorCode.INVALID_ARGUMENT, "license file must contain licenseKey");
    }
}
