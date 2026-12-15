package com.turtlewiki.homecore.camera;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class CameraDtos {

    private CameraDtos() {
    }

    public record Request(
            Long roomId,
            @NotBlank(message = "摄像头名称不能为空")
            @Size(max = 64, message = "摄像头名称最长 64 位")
            String name,
            @Size(max = 16, message = "协议最长 16 位")
            String protocol,
            @NotBlank(message = "摄像头主机不能为空")
            @Size(max = 255, message = "主机地址过长")
            String host,
            @Min(value = 1, message = "端口范围 1-65535")
            @Max(value = 65535, message = "端口范围 1-65535")
            Integer port,
            @Size(max = 255, message = "路径最长 255 位")
            String path,
            @Size(max = 64, message = "用户名最长 64 位")
            String username,
            @Size(max = 128, message = "密码最长 128 位")
            String password,
            Boolean clearCredentials,
            Boolean enabled,
            @Size(max = 128, message = "备注最长 128 位")
            String remark) {
    }

    public record Response(
            Long id,
            Long roomId,
            String roomName,
            String name,
            String protocol,
            String host,
            Integer port,
            String path,
            boolean hasUsername,
            boolean hasPassword,
            Integer enabled,
            String status,
            Long lastCheckedAt,
            String remark,
            Long createdAt) {
    }

    public record TestResponse(boolean ok, String status, String message, Long checkedAt) {
    }

    public record StreamResponse(String streamName, boolean configured, String playerUrl, String message) {
    }

    public record MediaConfigResponse(String filename, String yaml, int cameraCount) {
    }
}
