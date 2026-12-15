package com.turtlewiki.homecore.dashboard;

import com.turtlewiki.homecore.audit.AuditLog;
import com.turtlewiki.homecore.camera.CameraDtos;
import com.turtlewiki.homecore.device.DeviceDtos;
import com.turtlewiki.homecore.scene.SceneDtos;

import java.util.List;

public final class DashboardDtos {

    private DashboardDtos() {
    }

    public record Summary(
            int roomCount,
            int deviceCount,
            int deviceOnline,
            int cameraCount,
            int cameraOnline,
            int sceneCount,
            boolean mqttEnabled,
            boolean mqttConnected,
            boolean mediaConfigured,
            String mediaPublicUrl) {
    }

    public record Overview(
            Summary summary,
            List<DeviceDtos.Response> devices,
            List<CameraDtos.Response> cameras,
            List<SceneDtos.Response> scenes,
            List<AuditLog> recentAudits) {
    }
}
