package com.turtlewiki.homecore.audit;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.turtlewiki.homecore.common.ClientIpUtil;
import com.turtlewiki.homecore.common.PageResult;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditLogMapper auditLogMapper;
    private final ObjectMapper objectMapper;

    public void log(String action, String targetType, Long targetId, Map<String, Object> detail) {
        Long userId = null;
        String username = null;
        try {
            if (StpUtil.isLogin()) {
                userId = StpUtil.getLoginIdAsLong();
                Object name = StpUtil.getSession().get("username");
                username = name == null ? null : name.toString();
            }
        } catch (Exception ignored) {
            // 未登录场景由调用方显式传入用户信息
        }
        log(userId, username, action, targetType, targetId, detail);
    }

    public void log(Long userId, String username, String action, String targetType,
                    Long targetId, Map<String, Object> detail) {
        AuditLog entry = new AuditLog();
        entry.setUserId(userId);
        entry.setUsername(username);
        entry.setAction(action);
        entry.setTargetType(targetType);
        entry.setTargetId(targetId);
        if (detail != null && !detail.isEmpty()) {
            try {
                entry.setDetail(objectMapper.writeValueAsString(detail));
            } catch (Exception e) {
                entry.setDetail(String.valueOf(detail));
            }
        }
        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes != null) {
            HttpServletRequest request = attributes.getRequest();
            entry.setIp(ClientIpUtil.getIp(request));
            entry.setUserAgent(truncate(request.getHeader("User-Agent"), 255));
        }
        auditLogMapper.insert(entry);
    }

    public PageResult<AuditLog> page(int page, int size, String action, String username) {
        Page<AuditLog> pager = new Page<>(Math.max(page, 1), Math.min(Math.max(size, 1), 100));
        LambdaQueryWrapper<AuditLog> query = new LambdaQueryWrapper<>();
        if (StringUtils.hasText(action)) {
            query.eq(AuditLog::getAction, action);
        }
        if (StringUtils.hasText(username)) {
            query.like(AuditLog::getUsername, username);
        }
        query.orderByDesc(AuditLog::getId);
        Page<AuditLog> result = auditLogMapper.selectPage(pager, query);
        return new PageResult<>(result.getRecords(), result.getTotal(), pager.getCurrent(), pager.getSize());
    }

    public List<AuditLog> recent(int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 50);
        return auditLogMapper.selectList(new LambdaQueryWrapper<AuditLog>()
                .orderByDesc(AuditLog::getId)
                .last("LIMIT " + safeLimit));
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
