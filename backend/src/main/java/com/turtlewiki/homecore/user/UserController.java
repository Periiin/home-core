package com.turtlewiki.homecore.user;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.turtlewiki.homecore.common.ApiResult;
import com.turtlewiki.homecore.common.PageResult;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@SaCheckRole("ADMIN")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @GetMapping
    public ApiResult<PageResult<UserDtos.Response>> page(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String keyword) {
        return ApiResult.ok(userService.page(page, size, keyword));
    }

    @PostMapping
    public ApiResult<UserDtos.Response> create(@Valid @RequestBody UserDtos.CreateRequest request) {
        return ApiResult.ok(userService.create(request));
    }

    @PutMapping("/{id}")
    public ApiResult<UserDtos.Response> update(@PathVariable Long id,
                                               @Valid @RequestBody UserDtos.UpdateRequest request) {
        return ApiResult.ok(userService.update(id, request));
    }

    @PutMapping("/{id}/status")
    public ApiResult<Void> updateStatus(@PathVariable Long id,
                                        @Valid @RequestBody UserDtos.StatusRequest request) {
        userService.updateStatus(id, request);
        return ApiResult.ok();
    }

    @PostMapping("/{id}/reset-password")
    public ApiResult<UserDtos.ResetPasswordResponse> resetPassword(@PathVariable Long id) {
        return ApiResult.ok(userService.resetPassword(id));
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable Long id) {
        userService.delete(id);
        return ApiResult.ok();
    }
}
