package com.turtlewiki.homecore.scene;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.Map;

public final class SceneDtos {

    private SceneDtos() {
    }

    public record ActionRequest(
            @NotNull(message = "动作缺少设备")
            Long deviceId,
            @NotNull(message = "动作缺少指令")
            Map<String, Object> command) {
    }

    public record Request(
            @NotBlank(message = "场景名称不能为空")
            @Size(max = 64, message = "场景名称最长 64 位")
            String name,
            @Size(max = 32, message = "图标最长 32 位")
            String icon,
            @Size(max = 128, message = "描述最长 128 位")
            String description,
            Boolean enabled,
            @NotEmpty(message = "至少添加一个动作")
            @Size(max = 20, message = "动作最多 20 个")
            List<@Valid ActionRequest> actions) {
    }

    public record ActionResponse(Long deviceId, String deviceName, Map<String, Object> command) {
    }

    public record Response(
            Long id,
            String name,
            String icon,
            String description,
            Integer enabled,
            List<ActionResponse> actions,
            Long lastRunAt,
            Long createdAt) {
    }

    public record RunResult(Long deviceId, String deviceName, boolean success, String message) {
    }

    public record RunResponse(List<RunResult> results) {
    }
}
