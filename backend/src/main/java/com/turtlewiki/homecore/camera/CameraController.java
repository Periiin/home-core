package com.turtlewiki.homecore.camera;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.turtlewiki.homecore.common.ApiResult;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/cameras")
@RequiredArgsConstructor
public class CameraController {

    private final CameraService cameraService;

    @GetMapping
    public ApiResult<List<CameraDtos.Response>> list() {
        return ApiResult.ok(cameraService.list());
    }

    @PostMapping
    @SaCheckRole("ADMIN")
    public ApiResult<CameraDtos.Response> create(@Valid @RequestBody CameraDtos.Request request) {
        return ApiResult.ok(cameraService.create(request));
    }

    @PutMapping("/{id}")
    @SaCheckRole("ADMIN")
    public ApiResult<CameraDtos.Response> update(@PathVariable Long id,
                                                 @Valid @RequestBody CameraDtos.Request request) {
        return ApiResult.ok(cameraService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @SaCheckRole("ADMIN")
    public ApiResult<Void> delete(@PathVariable Long id) {
        cameraService.delete(id);
        return ApiResult.ok();
    }

    @GetMapping("/{id}/stream")
    public ApiResult<CameraDtos.StreamResponse> stream(@PathVariable Long id,
                                                       HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return ApiResult.ok(cameraService.stream(id));
    }

    @PostMapping("/{id}/test")
    @SaCheckRole("ADMIN")
    public ApiResult<CameraDtos.TestResponse> test(@PathVariable Long id) {
        return ApiResult.ok(cameraService.test(id));
    }

    @GetMapping("/media-config")
    @SaCheckRole("ADMIN")
    public ApiResult<CameraDtos.MediaConfigResponse> mediaConfig(HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        return ApiResult.ok(cameraService.mediaConfig());
    }
}
