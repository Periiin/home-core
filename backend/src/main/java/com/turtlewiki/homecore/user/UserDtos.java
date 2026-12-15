package com.turtlewiki.homecore.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class UserDtos {

    private UserDtos() {
    }

    public record CreateRequest(
            @NotBlank(message = "用户名不能为空")
            @Size(min = 3, max = 32, message = "用户名长度需为 3-32 位")
            @Pattern(regexp = "^[a-zA-Z0-9_-]+$", message = "用户名只能包含字母、数字、下划线和短横线")
            String username,
            @NotBlank(message = "密码不能为空")
            @Size(min = 8, max = 64, message = "密码长度需为 8-64 位")
            String password,
            @Size(max = 32, message = "显示名最长 32 位")
            String displayName,
            @Pattern(regexp = "ADMIN|USER", message = "角色只能是 ADMIN 或 USER")
            String role) {
    }

    public record UpdateRequest(
            @Size(max = 32, message = "显示名最长 32 位")
            String displayName,
            @Pattern(regexp = "ADMIN|USER", message = "角色只能是 ADMIN 或 USER")
            String role) {
    }

    public record StatusRequest(
            @NotBlank(message = "状态不能为空")
            @Pattern(regexp = "ACTIVE|DISABLED", message = "状态只能是 ACTIVE 或 DISABLED")
            String status) {
    }

    public record ResetPasswordResponse(String password) {
    }

    public record Response(
            Long id,
            String username,
            String displayName,
            String role,
            String status,
            Long lastLoginAt,
            Long createdAt) {

        public static Response from(SysUser user) {
            return new Response(
                    user.getId(),
                    user.getUsername(),
                    user.getDisplayName(),
                    user.getRole(),
                    user.getStatus(),
                    user.getLastLoginAt(),
                    user.getCreatedAt());
        }
    }
}
