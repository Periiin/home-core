package com.turtlewiki.homecore.audit;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.turtlewiki.homecore.common.ApiResult;
import com.turtlewiki.homecore.common.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit-logs")
@SaCheckRole("ADMIN")
@RequiredArgsConstructor
public class AuditController {

    private final AuditService auditService;

    @GetMapping
    public ApiResult<PageResult<AuditLog>> page(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String username) {
        return ApiResult.ok(auditService.page(page, size, action, username));
    }
}
