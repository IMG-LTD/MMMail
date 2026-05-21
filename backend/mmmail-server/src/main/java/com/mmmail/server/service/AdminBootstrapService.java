package com.mmmail.server.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.mmmail.common.exception.BizException;
import com.mmmail.common.exception.ErrorCode;
import com.mmmail.server.mapper.UserAccountMapper;
import com.mmmail.server.model.entity.UserAccount;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Service
public class AdminBootstrapService {

    private static final String LOCK_NAME = "first-admin";
    private static final String LOCK_SQL = "select lock_name from app_bootstrap_lock where lock_name = ? for update";

    private final UserAccountMapper userAccountMapper;
    private final JdbcTemplate jdbcTemplate;
    private final String bootstrapAdminToken;

    public AdminBootstrapService(
            UserAccountMapper userAccountMapper,
            JdbcTemplate jdbcTemplate,
            @Value("${mmmail.bootstrap.admin-token:}") String bootstrapAdminToken
    ) {
        this.userAccountMapper = userAccountMapper;
        this.jdbcTemplate = jdbcTemplate;
        this.bootstrapAdminToken = bootstrapAdminToken;
    }

    public boolean shouldCreateFirstAdmin(String suppliedBootstrapToken) {
        lockBootstrapRow();
        Long activeUsers = userAccountMapper.selectCount(new LambdaQueryWrapper<UserAccount>()
                .eq(UserAccount::getDeleted, 0));
        if (activeUsers != null && activeUsers > 0) {
            return false;
        }
        verifyBootstrapToken(suppliedBootstrapToken);
        return true;
    }

    private void lockBootstrapRow() {
        jdbcTemplate.queryForObject(LOCK_SQL, String.class, LOCK_NAME);
    }

    private void verifyBootstrapToken(String suppliedBootstrapToken) {
        if (!StringUtils.hasText(bootstrapAdminToken)) {
            throw new BizException(ErrorCode.FORBIDDEN, "Bootstrap admin token is not configured");
        }
        if (!StringUtils.hasText(suppliedBootstrapToken)) {
            throw new BizException(ErrorCode.FORBIDDEN, "Bootstrap admin token is required");
        }
        if (!constantTimeEquals(suppliedBootstrapToken.trim(), bootstrapAdminToken.trim())) {
            throw new BizException(ErrorCode.FORBIDDEN, "Bootstrap admin token is invalid");
        }
    }

    private boolean constantTimeEquals(String actual, String expected) {
        return MessageDigest.isEqual(
                actual.getBytes(StandardCharsets.UTF_8),
                expected.getBytes(StandardCharsets.UTF_8)
        );
    }
}
