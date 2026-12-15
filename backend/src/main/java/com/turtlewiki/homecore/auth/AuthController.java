package com.turtlewiki.homecore.auth;

import com.turtlewiki.homecore.common.ApiResult;
import com.turtlewiki.homecore.common.ClientIpUtil;
import com.turtlewiki.homecore.user.UserDtos;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    public ApiResult<AuthDtos.LoginResponse> login(@Valid @RequestBody AuthDtos.LoginRequest request,
                                                   HttpServletRequest httpRequest) {
        return ApiResult.ok(authService.login(request, ClientIpUtil.getIp(httpRequest)));
    }

    @PostMapping("/logout")
    public ApiResult<Void> logout() {
        authService.logout();
        return ApiResult.ok();
    }

    @GetMapping("/me")
    public ApiResult<UserDtos.Response> me() {
        return ApiResult.ok(authService.me());
    }

    @PutMapping("/password")
    public ApiResult<Void> changePassword(@Valid @RequestBody AuthDtos.ChangePasswordRequest request) {
        authService.changePassword(request);
        return ApiResult.ok();
    }
}
