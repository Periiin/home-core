package com.turtlewiki.homecore.xiaomi;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public final class XiaomiDtos {

    private XiaomiDtos() {
    }

    public record Request(
            Long roomId,
            @NotBlank(message = "设备名称不能为空")
            @Size(max = 64, message = "设备名称最长 64 位")
            String name,
            @NotBlank(message = "设备主机不能为空")
            @Size(max = 255, message = "主机地址过长")
            String host,
            @Size(max = 64, message = "token 过长")
            String token,
            @Size(max = 128, message = "型号最长 128 位")
            String model,
            @Min(value = 5, message = "轮询间隔最少 5 秒")
            @Max(value = 3600, message = "轮询间隔最多 3600 秒")
            Integer pollIntervalSeconds,
            Boolean enabled,
            @Size(max = 128, message = "备注最长 128 位")
            String remark) {
    }

    public record PropertySetRequest(Object value) {
    }

    public record ActionRequest(List<Object> in) {
    }

    public record RawRequest(
            @NotBlank(message = "method 不能为空")
            @Size(max = 64, message = "method 最长 64 位")
            String method,
            Object params) {
    }

    public record Response(
            Long id,
            Long roomId,
            String roomName,
            String name,
            String model,
            String host,
            boolean hasToken,
            String did,
            String firmware,
            String hardware,
            Integer enabled,
            Integer pollIntervalSeconds,
            Integer online,
            Long lastSeenAt,
            Long lastPollAt,
            String lastError,
            boolean specAvailable,
            JsonNode state,
            String remark,
            Long createdAt) {
    }

    public record OperationResponse(boolean ok, String message, JsonNode state, JsonNode result) {
    }

    public record RawResponse(String method, JsonNode result) {
    }

    public record ImportRequest(
            @NotBlank(message = "导入内容不能为空")
            @Size(max = 500_000, message = "导入内容过长")
            String content) {
    }

    public record ImportResponse(
            int total,
            int created,
            int updated,
            int stored,
            int skipped,
            List<String> errors) {
    }

    public record DiscoveredItem(
            String did,
            String ip,
            boolean known,
            String name,
            boolean added) {
    }

    public record DiscoverResponse(
            int discovered,
            int added,
            int updated,
            int unknown,
            List<DiscoveredItem> items) {
    }
}
