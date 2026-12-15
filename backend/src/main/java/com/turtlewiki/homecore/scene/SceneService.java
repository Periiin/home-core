package com.turtlewiki.homecore.scene;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.turtlewiki.homecore.audit.AuditService;
import com.turtlewiki.homecore.common.BizException;
import com.turtlewiki.homecore.device.Device;
import com.turtlewiki.homecore.device.DeviceMapper;
import com.turtlewiki.homecore.device.DeviceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class SceneService {

    private final SceneMapper sceneMapper;
    private final DeviceMapper deviceMapper;
    private final DeviceService deviceService;
    private final ObjectMapper objectMapper;
    private final AuditService auditService;

    public List<SceneDtos.Response> list() {
        Map<Long, String> deviceNames = deviceNames();
        return sceneMapper.selectList(new LambdaQueryWrapper<Scene>().orderByAsc(Scene::getId))
                .stream().map(scene -> toResponse(scene, deviceNames)).toList();
    }

    @Transactional
    public SceneDtos.Response create(SceneDtos.Request request) {
        List<SceneDtos.ActionRequest> actions = validateActions(request.actions());
        Scene scene = new Scene();
        scene.setName(request.name().trim());
        scene.setIcon(StringUtils.hasText(request.icon()) ? request.icon().trim() : "MagicStick");
        scene.setDescription(StringUtils.hasText(request.description()) ? request.description().trim() : null);
        scene.setActions(writeActions(actions));
        scene.setEnabled(request.enabled() == null || request.enabled() ? 1 : 0);
        sceneMapper.insert(scene);
        auditService.log("SCENE_CREATE", "SCENE", scene.getId(), Map.of("name", scene.getName()));
        return toResponse(scene, deviceNames());
    }

    @Transactional
    public SceneDtos.Response update(Long id, SceneDtos.Request request) {
        Scene scene = require(id);
        List<SceneDtos.ActionRequest> actions = validateActions(request.actions());
        sceneMapper.update(null, new LambdaUpdateWrapper<Scene>()
                .eq(Scene::getId, id)
                .set(Scene::getName, request.name().trim())
                .set(Scene::getIcon, StringUtils.hasText(request.icon()) ? request.icon().trim() : scene.getIcon())
                .set(Scene::getDescription, request.description() == null
                        ? scene.getDescription()
                        : (request.description().isBlank() ? null : request.description().trim()))
                .set(Scene::getActions, writeActions(actions))
                .set(Scene::getEnabled, request.enabled() == null
                        ? scene.getEnabled() : (request.enabled() ? 1 : 0))
                .set(Scene::getUpdatedAt, System.currentTimeMillis()));
        auditService.log("SCENE_UPDATE", "SCENE", id, Map.of("name", request.name().trim()));
        return toResponse(sceneMapper.selectById(id), deviceNames());
    }

    @Transactional
    public void delete(Long id) {
        Scene scene = require(id);
        sceneMapper.deleteById(id);
        auditService.log("SCENE_DELETE", "SCENE", id, Map.of("name", scene.getName()));
    }

    public SceneDtos.RunResponse run(Long id) {
        Scene scene = require(id);
        if (scene.getEnabled() == null || scene.getEnabled() != 1) {
            throw new BizException(400, "场景已禁用");
        }
        List<SceneDtos.ActionRequest> actions = readActions(scene.getActions());
        Map<Long, String> deviceNames = deviceNames();
        List<SceneDtos.RunResult> results = new ArrayList<>();
        for (SceneDtos.ActionRequest action : actions) {
            String deviceName = deviceNames.get(action.deviceId());
            try {
                deviceService.command(action.deviceId(), action.command());
                results.add(new SceneDtos.RunResult(action.deviceId(), deviceName, true, "已下发"));
            } catch (Exception e) {
                results.add(new SceneDtos.RunResult(action.deviceId(), deviceName, false,
                        e.getMessage() == null ? "执行失败" : e.getMessage()));
            }
        }
        long now = System.currentTimeMillis();
        sceneMapper.update(null, new LambdaUpdateWrapper<Scene>()
                .eq(Scene::getId, id)
                .set(Scene::getLastRunAt, now)
                .set(Scene::getUpdatedAt, now));
        long successCount = results.stream().filter(SceneDtos.RunResult::success).count();
        auditService.log("SCENE_RUN", "SCENE", id,
                Map.of("name", scene.getName(), "success", successCount, "total", results.size()));
        return new SceneDtos.RunResponse(results);
    }

    public Scene require(Long id) {
        Scene scene = sceneMapper.selectById(id);
        if (scene == null) {
            throw new BizException(404, "场景不存在");
        }
        return scene;
    }

    private List<SceneDtos.ActionRequest> validateActions(List<SceneDtos.ActionRequest> actions) {
        if (actions == null || actions.isEmpty()) {
            throw new BizException(400, "至少添加一个动作");
        }
        if (actions.size() > 20) {
            throw new BizException(400, "动作最多 20 个");
        }
        for (SceneDtos.ActionRequest action : actions) {
            if (action.deviceId() == null || deviceMapper.selectById(action.deviceId()) == null) {
                throw new BizException(404, "场景中的设备不存在");
            }
            if (action.command() == null || action.command().isEmpty()) {
                throw new BizException(400, "动作指令不能为空");
            }
        }
        return actions;
    }

    private String writeActions(List<SceneDtos.ActionRequest> actions) {
        try {
            return objectMapper.writeValueAsString(actions);
        } catch (Exception e) {
            throw new BizException(400, "场景动作格式错误");
        }
    }

    private List<SceneDtos.ActionRequest> readActions(String json) {
        try {
            if (!StringUtils.hasText(json)) {
                return List.of();
            }
            return objectMapper.readValue(json, new TypeReference<List<SceneDtos.ActionRequest>>() {
            });
        } catch (Exception e) {
            log.warn("scene actions parse failed: {}", e.getMessage());
            return List.of();
        }
    }

    private Map<Long, String> deviceNames() {
        Map<Long, String> names = new HashMap<>();
        for (Device device : deviceMapper.selectList(null)) {
            names.put(device.getId(), device.getName());
        }
        return names;
    }

    private SceneDtos.Response toResponse(Scene scene, Map<Long, String> deviceNames) {
        List<SceneDtos.ActionResponse> actions = readActions(scene.getActions()).stream()
                .map(action -> new SceneDtos.ActionResponse(
                        action.deviceId(), deviceNames.get(action.deviceId()), action.command()))
                .toList();
        return new SceneDtos.Response(
                scene.getId(),
                scene.getName(),
                scene.getIcon(),
                scene.getDescription(),
                scene.getEnabled(),
                actions,
                scene.getLastRunAt(),
                scene.getCreatedAt());
    }
}
