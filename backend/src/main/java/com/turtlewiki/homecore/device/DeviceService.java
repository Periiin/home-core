package com.turtlewiki.homecore.device;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.turtlewiki.homecore.audit.AuditService;
import com.turtlewiki.homecore.common.BizException;
import com.turtlewiki.homecore.mqtt.MqttGateway;
import com.turtlewiki.homecore.room.Room;
import com.turtlewiki.homecore.room.RoomMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class DeviceService {

    private final DeviceMapper deviceMapper;
    private final RoomMapper roomMapper;
    private final MqttGateway mqttGateway;
    private final ObjectMapper objectMapper;
    private final AuditService auditService;

    public List<DeviceDtos.Response> list(Long roomId, String category, String keyword) {
        LambdaQueryWrapper<Device> query = new LambdaQueryWrapper<>();
        if (roomId != null) {
            query.eq(Device::getRoomId, roomId);
        }
        if (StringUtils.hasText(category)) {
            query.eq(Device::getCategory, category.trim().toUpperCase());
        }
        if (StringUtils.hasText(keyword)) {
            query.and(wrapper -> wrapper
                    .like(Device::getName, keyword.trim())
                    .or()
                    .like(Device::getIdentifier, keyword.trim()));
        }
        query.orderByAsc(Device::getRoomId).orderByAsc(Device::getId);
        Map<Long, String> roomNames = new HashMap<>();
        for (Room room : roomMapper.selectList(null)) {
            roomNames.put(room.getId(), room.getName());
        }
        return deviceMapper.selectList(query).stream()
                .map(device -> toResponse(device, roomNames.get(device.getRoomId())))
                .toList();
    }

    @Transactional
    public DeviceDtos.Response create(DeviceDtos.Request request) {
        if (request.roomId() != null) {
            requireRoom(request.roomId());
        }
        String identifier = normalizeIdentifier(request.identifier());
        if (deviceMapper.selectCount(new LambdaQueryWrapper<Device>()
                .eq(Device::getIdentifier, identifier)) > 0) {
            throw new BizException(409, "设备标识已存在");
        }
        Device device = new Device();
        device.setRoomId(request.roomId());
        device.setName(request.name().trim());
        device.setCategory(request.category());
        device.setProtocol(StringUtils.hasText(request.protocol()) ? request.protocol().trim() : "MQTT");
        device.setIdentifier(identifier);
        device.setState("{}");
        device.setOnline(0);
        device.setEnabled(request.enabled() == null || request.enabled() ? 1 : 0);
        device.setRemark(StringUtils.hasText(request.remark()) ? request.remark().trim() : null);
        deviceMapper.insert(device);
        auditService.log("DEVICE_CREATE", "DEVICE", device.getId(),
                Map.of("name", device.getName(), "identifier", identifier));
        return toResponse(device, roomName(device.getRoomId()));
    }

    @Transactional
    public DeviceDtos.Response update(Long id, DeviceDtos.Request request) {
        Device device = require(id);
        if (request.roomId() != null) {
            requireRoom(request.roomId());
        }
        String identifier = normalizeIdentifier(request.identifier());
        if (deviceMapper.selectCount(new LambdaQueryWrapper<Device>()
                .eq(Device::getIdentifier, identifier).ne(Device::getId, id)) > 0) {
            throw new BizException(409, "设备标识已存在");
        }
        boolean identifierChanged = !Objects.equals(identifier, device.getIdentifier());
        deviceMapper.update(null, new LambdaUpdateWrapper<Device>()
                .eq(Device::getId, id)
                .set(Device::getRoomId, request.roomId())
                .set(Device::getName, request.name().trim())
                .set(Device::getCategory, request.category())
                .set(Device::getProtocol, StringUtils.hasText(request.protocol())
                        ? request.protocol().trim() : device.getProtocol())
                .set(Device::getIdentifier, identifier)
                .set(Device::getEnabled, request.enabled() == null
                        ? device.getEnabled() : (request.enabled() ? 1 : 0))
                .set(Device::getRemark, request.remark() == null
                        ? device.getRemark() : (request.remark().isBlank() ? null : request.remark().trim()))
                .set(identifierChanged, Device::getOnline, 0)
                .set(Device::getUpdatedAt, System.currentTimeMillis()));
        auditService.log("DEVICE_UPDATE", "DEVICE", id,
                Map.of("name", request.name().trim(), "identifier", identifier));
        Device updated = deviceMapper.selectById(id);
        return toResponse(updated, roomName(updated.getRoomId()));
    }

    @Transactional
    public void delete(Long id) {
        Device device = require(id);
        deviceMapper.deleteById(id);
        auditService.log("DEVICE_DELETE", "DEVICE", id,
                Map.of("name", device.getName(), "identifier", device.getIdentifier()));
    }

    @Transactional
    public DeviceDtos.CommandResponse command(Long id, Map<String, Object> command) {
        Device device = require(id);
        if (device.getEnabled() == null || device.getEnabled() != 1) {
            throw new BizException(400, "设备已禁用");
        }
        validateCommand(command);
        mqttGateway.publishCommand(device, command);

        ObjectNode state = readState(device.getState());
        ObjectNode commandNode = objectMapper.valueToTree(command);
        commandNode.fields().forEachRemaining(entry -> state.set(entry.getKey(), entry.getValue()));
        String stateJson = state.toString();
        long now = System.currentTimeMillis();
        deviceMapper.update(null, new LambdaUpdateWrapper<Device>()
                .eq(Device::getId, id)
                .set(Device::getState, stateJson)
                .set(Device::getUpdatedAt, now));

        auditService.log("DEVICE_COMMAND", "DEVICE", id,
                Map.of("name", device.getName(), "command", commandJsonForAudit(command)));
        return new DeviceDtos.CommandResponse(true, "指令已下发", parseJson(stateJson));
    }

    public Device require(Long id) {
        Device device = deviceMapper.selectById(id);
        if (device == null) {
            throw new BizException(404, "设备不存在");
        }
        return device;
    }

    public JsonNode parseState(String state) {
        return readState(state);
    }

    private ObjectNode readState(String state) {
        if (!StringUtils.hasText(state)) {
            return objectMapper.createObjectNode();
        }
        try {
            JsonNode node = objectMapper.readTree(state);
            if (node instanceof ObjectNode objectNode) {
                return objectNode.deepCopy();
            }
            ObjectNode wrapper = objectMapper.createObjectNode();
            wrapper.set("value", node);
            return wrapper;
        } catch (Exception e) {
            ObjectNode wrapper = objectMapper.createObjectNode();
            wrapper.put("raw", state.length() > 512 ? state.substring(0, 512) : state);
            return wrapper;
        }
    }

    private JsonNode parseJson(String json) {
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    private void validateCommand(Map<String, Object> command) {
        if (command == null || command.isEmpty()) {
            throw new BizException(400, "指令不能为空");
        }
        if (command.size() > 20) {
            throw new BizException(400, "指令字段过多");
        }
        for (String key : command.keySet()) {
            if (!StringUtils.hasText(key) || key.length() > 64) {
                throw new BizException(400, "指令字段不合法");
            }
        }
        try {
            String json = objectMapper.writeValueAsString(command);
            if (json.length() > 4096) {
                throw new BizException(400, "指令内容过长");
            }
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException(400, "指令格式错误");
        }
    }

    private String commandJsonForAudit(Map<String, Object> command) {
        try {
            String json = objectMapper.writeValueAsString(command);
            return json.length() > 500 ? json.substring(0, 500) : json;
        } catch (Exception e) {
            return "{}";
        }
    }

    private String normalizeIdentifier(String identifier) {
        return identifier.trim().replaceAll("^/+|/+$", "");
    }

    private Room requireRoom(Long roomId) {
        Room room = roomMapper.selectById(roomId);
        if (room == null) {
            throw new BizException(404, "房间不存在");
        }
        return room;
    }

    private String roomName(Long roomId) {
        if (roomId == null) {
            return null;
        }
        Room room = roomMapper.selectById(roomId);
        return room == null ? null : room.getName();
    }

    private DeviceDtos.Response toResponse(Device device, String roomName) {
        return new DeviceDtos.Response(
                device.getId(),
                device.getRoomId(),
                roomName,
                device.getName(),
                device.getCategory(),
                device.getProtocol(),
                device.getIdentifier(),
                parseState(device.getState()),
                device.getOnline(),
                device.getLastSeenAt(),
                device.getEnabled(),
                device.getRemark(),
                device.getCreatedAt());
    }
}
