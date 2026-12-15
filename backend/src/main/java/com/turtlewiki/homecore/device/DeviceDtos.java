package com.turtlewiki.homecore.device;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Map;

public final class DeviceDtos {

    private DeviceDtos() {
    }

    public record Request(
            Long roomId,
            @NotBlank(message = "设备名称不能为空")
            @Size(max = 64, message = "设备名称最长 64 位")
            String name,
            @NotBlank(message = "请选择设备分类")
            @Pattern(regexp = "LIGHT|SWITCH|SENSOR|OTHER", message = "设备分类不合法")
            String category,
            @Size(max = 32, message = "协议最长 32 位")
            String protocol,
            @NotBlank(message = "设备标识不能为空")
            @Size(max = 64, message = "设备标识最长 64 位")
            @Pattern(regexp = "^[A-Za-z0-9/_-]+$", message = "设备标识只能包含字母、数字、斜杠、下划线和短横线")
            String identifier,
            Boolean enabled,
            @Size(max = 128, message = "备注最长 128 位")
            String remark) {
    }

    public record CommandRequest(@NotNull(message = "指令不能为空") Map<String, Object> command) {
    }

    public record CommandResponse(boolean ok, String message, JsonNode state) {
    }

    public record Response(
            Long id,
            Long roomId,
            String roomName,
            String name,
            String category,
            String protocol,
            String identifier,
            JsonNode state,
            Integer online,
            Long lastSeenAt,
            Integer enabled,
            String remark,
            Long createdAt) {
    }
}
