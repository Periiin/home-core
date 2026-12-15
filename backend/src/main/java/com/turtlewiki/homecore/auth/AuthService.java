package com.turtlewiki.homecore.auth;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.turtlewiki.homecore.audit.AuditService;
import com.turtlewiki.homecore.common.BizException;
import com.turtlewiki.homecore.user.SysUser;
import com.turtlewiki.homecore.user.SysUserMapper;
import com.turtlewiki.homecore.user.UserDtos;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final SysUserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final LoginAttemptService loginAttemptService;
    private final AuditService auditService;

    @Transactional
    public AuthDtos.LoginResponse login(AuthDtos.LoginRequest request, String ip) {
        String attemptKey = request.username() + "|" + ip;
        loginAttemptService.check(attemptKey);

        SysUser user = userMapper.selectOne(new LambdaQueryWrapper<SysUser>()
                .eq(SysUser::getUsername, request.username()));
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            loginAttemptService.onFailure(attemptKey);
            auditService.log(null, request.username(), "LOGIN_FAILED", "USER",
                    user == null ? null : user.getId(), Map.of("ip", ip == null ? "" : ip));
            throw new BizException(401, "用户名或密码错误");
        }
        if (!"ACTIVE".equals(user.getStatus())) {
            throw new BizException(403, "账号已被禁用");
        }

        loginAttemptService.onSuccess(attemptKey);
        StpUtil.login(user.getId());
        StpUtil.getSession().set("username", user.getUsername());
        StpUtil.getSession().set("role", user.getRole());

        user.setLastLoginAt(System.currentTimeMillis());
        userMapper.updateById(user);
        auditService.log(user.getId(), user.getUsername(), "LOGIN", "USER", user.getId(),
                Map.of("ip", ip == null ? "" : ip));

        return new AuthDtos.LoginResponse(StpUtil.getTokenInfo().getTokenValue(), UserDtos.Response.from(user));
    }

    public void logout() {
        if (StpUtil.isLogin()) {
            Long userId = StpUtil.getLoginIdAsLong();
            auditService.log("LOGOUT", "USER", userId, null);
            StpUtil.logout();
        }
    }

    public UserDtos.Response me() {
        long userId = StpUtil.getLoginIdAsLong();
        SysUser user = userMapper.selectById(userId);
        if (user == null || !"ACTIVE".equals(user.getStatus())) {
            StpUtil.logout();
            throw new BizException(401, "账号不可用");
        }
        return UserDtos.Response.from(user);
    }

    @Transactional
    public void changePassword(AuthDtos.ChangePasswordRequest request) {
        long userId = StpUtil.getLoginIdAsLong();
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            throw new BizException(404, "用户不存在");
        }
        if (!passwordEncoder.matches(request.oldPassword(), user.getPasswordHash())) {
            throw new BizException(400, "原密码不正确");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userMapper.updateById(user);
        auditService.log("PASSWORD_CHANGE", "USER", userId, null);
        StpUtil.logout(userId);
    }
}
