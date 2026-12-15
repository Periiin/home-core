package com.turtlewiki.homecore.scene;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.turtlewiki.homecore.common.ApiResult;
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
@RequestMapping("/api/scenes")
@RequiredArgsConstructor
public class SceneController {

    private final SceneService sceneService;

    @GetMapping
    public ApiResult<List<SceneDtos.Response>> list() {
        return ApiResult.ok(sceneService.list());
    }

    @PostMapping
    @SaCheckRole("ADMIN")
    public ApiResult<SceneDtos.Response> create(@Valid @RequestBody SceneDtos.Request request) {
        return ApiResult.ok(sceneService.create(request));
    }

    @PutMapping("/{id}")
    @SaCheckRole("ADMIN")
    public ApiResult<SceneDtos.Response> update(@PathVariable Long id,
                                                @Valid @RequestBody SceneDtos.Request request) {
        return ApiResult.ok(sceneService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @SaCheckRole("ADMIN")
    public ApiResult<Void> delete(@PathVariable Long id) {
        sceneService.delete(id);
        return ApiResult.ok();
    }

    @PostMapping("/{id}/run")
    public ApiResult<SceneDtos.RunResponse> run(@PathVariable Long id) {
        return ApiResult.ok(sceneService.run(id));
    }
}
