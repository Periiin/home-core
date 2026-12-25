package com.turtlewiki.homecore.room;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.turtlewiki.homecore.audit.AuditService;
import com.turtlewiki.homecore.camera.Camera;
import com.turtlewiki.homecore.camera.CameraMapper;
import com.turtlewiki.homecore.common.BizException;
import com.turtlewiki.homecore.device.Device;
import com.turtlewiki.homecore.device.DeviceMapper;
import com.turtlewiki.homecore.xiaomi.XiaomiDevice;
import com.turtlewiki.homecore.xiaomi.XiaomiDeviceMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class RoomService {

    private final RoomMapper roomMapper;
    private final DeviceMapper deviceMapper;
    private final CameraMapper cameraMapper;
    private final XiaomiDeviceMapper xiaomiDeviceMapper;
    private final AuditService auditService;

    public List<RoomDtos.Response> list() {
        return roomMapper.selectList(new LambdaQueryWrapper<Room>()
                        .orderByAsc(Room::getSortOrder)
                        .orderByAsc(Room::getId))
                .stream().map(RoomDtos.Response::from).toList();
    }

    @Transactional
    public RoomDtos.Response create(RoomDtos.Request request) {
        String name = request.name().trim();
        if (roomMapper.selectCount(new LambdaQueryWrapper<Room>().eq(Room::getName, name)) > 0) {
            throw new BizException(409, "房间名称已存在");
        }
        Room room = new Room();
        room.setName(name);
        room.setIcon(StringUtils.hasText(request.icon()) ? request.icon().trim() : "HomeFilled");
        room.setSortOrder(request.sortOrder() == null ? 0 : request.sortOrder());
        room.setRemark(StringUtils.hasText(request.remark()) ? request.remark().trim() : null);
        roomMapper.insert(room);
        auditService.log("ROOM_CREATE", "ROOM", room.getId(), Map.of("name", name));
        return RoomDtos.Response.from(room);
    }

    @Transactional
    public RoomDtos.Response update(Long id, RoomDtos.Request request) {
        Room room = require(id);
        String name = request.name().trim();
        if (roomMapper.selectCount(new LambdaQueryWrapper<Room>()
                .eq(Room::getName, name).ne(Room::getId, id)) > 0) {
            throw new BizException(409, "房间名称已存在");
        }
        roomMapper.update(null, new LambdaUpdateWrapper<Room>()
                .eq(Room::getId, id)
                .set(Room::getName, name)
                .set(Room::getIcon, StringUtils.hasText(request.icon()) ? request.icon().trim() : room.getIcon())
                .set(Room::getSortOrder, request.sortOrder() == null ? room.getSortOrder() : request.sortOrder())
                .set(Room::getRemark, request.remark() == null
                        ? room.getRemark() : (request.remark().isBlank() ? null : request.remark().trim()))
                .set(Room::getUpdatedAt, System.currentTimeMillis()));
        auditService.log("ROOM_UPDATE", "ROOM", id, Map.of("name", name));
        return RoomDtos.Response.from(roomMapper.selectById(id));
    }

    @Transactional
    public void delete(Long id) {
        Room room = require(id);
        long devices = deviceMapper.selectCount(new LambdaQueryWrapper<Device>().eq(Device::getRoomId, id));
        long cameras = cameraMapper.selectCount(new LambdaQueryWrapper<Camera>().eq(Camera::getRoomId, id));
        long xiaomiDevices = xiaomiDeviceMapper.selectCount(
                new LambdaQueryWrapper<XiaomiDevice>().eq(XiaomiDevice::getRoomId, id));
        if (devices > 0 || cameras > 0 || xiaomiDevices > 0) {
            throw new BizException(409, "房间内仍有设备、摄像头或米家设备，请先移出");
        }
        roomMapper.deleteById(id);
        auditService.log("ROOM_DELETE", "ROOM", id, Map.of("name", room.getName()));
    }

    public Room require(Long id) {
        Room room = roomMapper.selectById(id);
        if (room == null) {
            throw new BizException(404, "房间不存在");
        }
        return room;
    }
}
