package com.turtlewiki.homecore.xiaomi;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.fasterxml.jackson.databind.JsonNode;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/xiaomi")
@RequiredArgsConstructor
public class XiaomiController {

    private final XiaomiDeviceService deviceService;
    private final XiaomiImportService importService;
    private final XiaomiDiscoveryService discoveryService;

    @GetMapping("/devices")
    public ApiResult<List<XiaomiDtos.Response>> list() {
        return ApiResult.ok(deviceService.list());
    }

    @GetMapping("/devices/{id}")
    public ApiResult<XiaomiDtos.Response> get(@PathVariable Long id) {
        return ApiResult.ok(deviceService.get(id));
    }

    @PostMapping("/devices")
    @SaCheckRole("ADMIN")
    public ApiResult<XiaomiDtos.Response> create(@Valid @RequestBody XiaomiDtos.Request request) {
        return ApiResult.ok(deviceService.create(request));
    }

    @PutMapping("/devices/{id}")
    @SaCheckRole("ADMIN")
    public ApiResult<XiaomiDtos.Response> update(@PathVariable Long id,
                                                 @Valid @RequestBody XiaomiDtos.Request request) {
        return ApiResult.ok(deviceService.update(id, request));
    }

    @DeleteMapping("/devices/{id}")
    @SaCheckRole("ADMIN")
    public ApiResult<Void> delete(@PathVariable Long id) {
        deviceService.delete(id);
        return ApiResult.ok();
    }

    @PostMapping("/devices/{id}/refresh")
    public ApiResult<XiaomiDtos.Response> refresh(@PathVariable Long id) {
        return ApiResult.ok(deviceService.refresh(id));
    }

    @GetMapping("/devices/{id}/spec")
    public ApiResult<JsonNode> spec(@PathVariable Long id) {
        return ApiResult.ok(deviceService.spec(id));
    }

    @PutMapping("/devices/{id}/properties/{siid}/{piid}")
    public ApiResult<XiaomiDtos.OperationResponse> setProperty(
            @PathVariable Long id,
            @PathVariable int siid,
            @PathVariable int piid,
            @Valid @RequestBody XiaomiDtos.PropertySetRequest request) {
        return ApiResult.ok(deviceService.setProperty(id, siid, piid, request.value()));
    }

    @PostMapping("/devices/{id}/actions/{siid}/{aiid}")
    public ApiResult<XiaomiDtos.OperationResponse> callAction(
            @PathVariable Long id,
            @PathVariable int siid,
            @PathVariable int aiid,
            @Valid @RequestBody(required = false) XiaomiDtos.ActionRequest request) {
        return ApiResult.ok(deviceService.callAction(id, siid, aiid, request == null ? null : request.in()));
    }

    @PostMapping("/devices/{id}/raw")
    @SaCheckRole("ADMIN")
    public ApiResult<XiaomiDtos.RawResponse> raw(@PathVariable Long id,
                                                 @Valid @RequestBody XiaomiDtos.RawRequest request) {
        return ApiResult.ok(deviceService.raw(id, request.method(), request.params()));
    }

    @GetMapping("/spec")
    @SaCheckRole("ADMIN")
    public ApiResult<JsonNode> previewSpec(@RequestParam String model) {
        return ApiResult.ok(deviceService.previewSpec(model));
    }

    @PostMapping("/import")
    @SaCheckRole("ADMIN")
    public ApiResult<XiaomiDtos.ImportResponse> importDevices(
            @Valid @RequestBody XiaomiDtos.ImportRequest request) {
        return ApiResult.ok(importService.importContent(request.content()));
    }

    @PostMapping("/discover")
    @SaCheckRole("ADMIN")
    public ApiResult<XiaomiDtos.DiscoverResponse> discover() {
        return ApiResult.ok(discoveryService.discoverAndAutoAdd());
    }
}
