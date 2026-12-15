package com.turtlewiki.homecore.dashboard;

import com.turtlewiki.homecore.audit.AuditLog;
import com.turtlewiki.homecore.audit.AuditService;
import com.turtlewiki.homecore.camera.CameraDtos;
import com.turtlewiki.homecore.camera.CameraService;
import com.turtlewiki.homecore.common.AuthUtil;
import com.turtlewiki.homecore.device.DeviceDtos;
import com.turtlewiki.homecore.device.DeviceService;
import com.turtlewiki.homecore.mqtt.MqttGateway;
import com.turtlewiki.homecore.room.RoomMapper;
import com.turtlewiki.homecore.scene.SceneDtos;
import com.turtlewiki.homecore.scene.SceneService;
import com.turtlewiki.homecore.settings.SettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final RoomMapper roomMapper;
    private final DeviceService deviceService;
    private final CameraService cameraService;
    private final SceneService sceneService;
    private final SettingsService settingsService;
    private final MqttGateway mqttGateway;
    private final AuditService auditService;

    public DashboardDtos.Overview overview() {
        List<DeviceDtos.Response> devices = deviceService.list(null, null, null);
        List<CameraDtos.Response> cameras = cameraService.list();
        List<SceneDtos.Response> scenes = sceneService.list();

        int deviceOnline = (int) devices.stream()
                .filter(d -> d.online() != null && d.online() == 1).count();
        int cameraOnline = (int) cameras.stream()
                .filter(c -> "ONLINE".equals(c.status()) && c.enabled() != null && c.enabled() == 1).count();
        SettingsService.MediaConfig media = settingsService.mediaConfig();
        MqttGateway.MqttStatus mqtt = mqttGateway.status();
        boolean mediaConfigured = media.enabled() && StringUtils.hasText(media.publicUrl());
        int roomCount = Math.toIntExact(roomMapper.selectCount(null));

        DashboardDtos.Summary summary = new DashboardDtos.Summary(
                roomCount,
                devices.size(),
                deviceOnline,
                cameras.size(),
                cameraOnline,
                scenes.size(),
                mqtt.enabled(),
                mqtt.connected(),
                mediaConfigured,
                media.publicUrl());

        List<AuditLog> recentAudits = AuthUtil.isAdmin() ? auditService.recent(8) : List.of();
        return new DashboardDtos.Overview(summary, devices, cameras, scenes, recentAudits);
    }
}
