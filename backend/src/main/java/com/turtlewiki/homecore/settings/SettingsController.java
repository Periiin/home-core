package com.turtlewiki.homecore.settings;

import cn.dev33.satoken.annotation.SaCheckRole;
import com.turtlewiki.homecore.common.ApiResult;
import com.turtlewiki.homecore.mqtt.MqttGateway;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/settings")
@SaCheckRole("ADMIN")
@RequiredArgsConstructor
public class SettingsController {

    private final SettingsAdminService settingsAdminService;
    private final MqttGateway mqttGateway;

    @GetMapping
    public ApiResult<SettingsDtos.Response> get() {
        return ApiResult.ok(settingsAdminService.view());
    }

    @PutMapping
    public ApiResult<SettingsDtos.Response> update(@Valid @RequestBody SettingsDtos.UpdateRequest request) {
        return ApiResult.ok(settingsAdminService.update(request));
    }

    @GetMapping("/mqtt-status")
    public ApiResult<MqttGateway.MqttStatus> mqttStatus() {
        return ApiResult.ok(mqttGateway.status());
    }
}
