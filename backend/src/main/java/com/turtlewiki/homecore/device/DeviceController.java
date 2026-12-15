package com.turtlewiki.homecore.device;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/devices")
@RequiredArgsConstructor
public class DeviceController {

    private final DeviceService deviceService;

    @GetMapping
    public ApiResult<List<DeviceDtos.Response>> list(
            @RequestParam(required = false) Long roomId,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String keyword) {
        return ApiResult.ok(deviceService.list(roomId, category, keyword));
    }

    @PostMapping
    @SaCheckRole("ADMIN")
    public ApiResult<DeviceDtos.Response> create(@Valid @RequestBody DeviceDtos.Request request) {
        return ApiResult.ok(deviceService.create(request));
    }

    @PutMapping("/{id}")
    @SaCheckRole("ADMIN")
    public ApiResult<DeviceDtos.Response> update(@PathVariable Long id,
                                                 @Valid @RequestBody DeviceDtos.Request request) {
        return ApiResult.ok(deviceService.update(id, request));
    }

    @DeleteMapping("/{id}")
    @SaCheckRole("ADMIN")
    public ApiResult<Void> delete(@PathVariable Long id) {
        deviceService.delete(id);
        return ApiResult.ok();
    }

    @PostMapping("/{id}/command")
    public ApiResult<DeviceDtos.CommandResponse> command(
            @PathVariable Long id,
            @Valid @RequestBody DeviceDtos.CommandRequest request) {
        return ApiResult.ok(deviceService.command(id, request.command()));
    }
}
