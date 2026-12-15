package com.turtlewiki.homecore.camera;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.turtlewiki.homecore.audit.AuditService;
import com.turtlewiki.homecore.common.BizException;
import com.turtlewiki.homecore.config.AppProperties;
import com.turtlewiki.homecore.crypto.CryptoService;
import com.turtlewiki.homecore.room.Room;
import com.turtlewiki.homecore.room.RoomMapper;
import com.turtlewiki.homecore.settings.SettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class CameraService {

    private final CameraMapper cameraMapper;
    private final RoomMapper roomMapper;
    private final CryptoService cryptoService;
    private final SafeHostValidator hostValidator;
    private final SettingsService settingsService;
    private final AuditService auditService;
    private final AppProperties properties;

    public List<CameraDtos.Response> list() {
        Map<Long, String> roomNames = new HashMap<>();
        for (Room room : roomMapper.selectList(null)) {
            roomNames.put(room.getId(), room.getName());
        }
        return cameraMapper.selectList(new LambdaQueryWrapper<Camera>()
                        .orderByAsc(Camera::getRoomId).orderByAsc(Camera::getId))
                .stream().map(camera -> toResponse(camera, roomNames.get(camera.getRoomId()))).toList();
    }

    @Transactional
    public CameraDtos.Response create(CameraDtos.Request request) {
        if (request.roomId() != null) {
            requireRoom(request.roomId());
        }
        String host = hostValidator.validateHost(request.host());
        hostValidator.resolve(host);
        String protocol = normalizeProtocol(request.protocol());
        int port = request.port() == null ? 554 : request.port();
        String path = normalizePath(request.path());
        String username = normalizeUsername(request.username());
        String password = validatePassword(request.password());
        if (StringUtils.hasText(password) && !StringUtils.hasText(username)) {
            throw new BizException(400, "填写密码前请先填写用户名");
        }

        Camera camera = new Camera();
        camera.setRoomId(request.roomId());
        camera.setName(request.name().trim());
        camera.setProtocol(protocol);
        camera.setHost(host);
        camera.setPort(port);
        camera.setPath(path);
        camera.setUsernameCipher(StringUtils.hasText(username) ? cryptoService.encrypt(username) : null);
        camera.setPasswordCipher(StringUtils.hasText(password) ? cryptoService.encrypt(password) : null);
        camera.setEnabled(request.enabled() == null || request.enabled() ? 1 : 0);
        camera.setStatus("UNKNOWN");
        camera.setRemark(StringUtils.hasText(request.remark()) ? request.remark().trim() : null);
        cameraMapper.insert(camera);
        auditService.log("CAMERA_CREATE", "CAMERA", camera.getId(),
                Map.of("name", camera.getName(), "host", host, "port", port));
        return toResponse(camera, roomName(camera.getRoomId()));
    }

    @Transactional
    public CameraDtos.Response update(Long id, CameraDtos.Request request) {
        Camera camera = require(id);
        if (request.roomId() != null) {
            requireRoom(request.roomId());
        }
        String host = hostValidator.validateHost(request.host());
        hostValidator.resolve(host);
        String protocol = normalizeProtocol(request.protocol());
        int port = request.port() == null ? (camera.getPort() == null ? 554 : camera.getPort()) : request.port();
        String path = normalizePath(request.path());
        boolean clearCredentials = Boolean.TRUE.equals(request.clearCredentials());
        String username = normalizeUsername(request.username());
        String password = validatePassword(request.password());

        String usernameCipher = camera.getUsernameCipher();
        String passwordCipher = camera.getPasswordCipher();
        boolean effectiveHasUsername = StringUtils.hasText(camera.getUsernameCipher());
        if (clearCredentials) {
            usernameCipher = null;
            passwordCipher = null;
            effectiveHasUsername = false;
        } else {
            if (StringUtils.hasText(username)) {
                usernameCipher = cryptoService.encrypt(username);
                effectiveHasUsername = true;
            }
            if (StringUtils.hasText(password)) {
                if (!effectiveHasUsername) {
                    throw new BizException(400, "填写密码前请先填写用户名");
                }
                passwordCipher = cryptoService.encrypt(password);
            }
        }

        cameraMapper.update(null, new LambdaUpdateWrapper<Camera>()
                .eq(Camera::getId, id)
                .set(Camera::getRoomId, request.roomId())
                .set(Camera::getName, request.name().trim())
                .set(Camera::getProtocol, protocol)
                .set(Camera::getHost, host)
                .set(Camera::getPort, port)
                .set(Camera::getPath, path)
                .set(Camera::getUsernameCipher, usernameCipher)
                .set(Camera::getPasswordCipher, passwordCipher)
                .set(Camera::getEnabled, request.enabled() == null
                        ? camera.getEnabled() : (request.enabled() ? 1 : 0))
                .set(Camera::getRemark, request.remark() == null
                        ? camera.getRemark() : (request.remark().isBlank() ? null : request.remark().trim()))
                .set(Camera::getUpdatedAt, System.currentTimeMillis()));
        auditService.log("CAMERA_UPDATE", "CAMERA", id,
                Map.of("name", request.name().trim(), "host", host, "port", port));
        Camera updated = cameraMapper.selectById(id);
        return toResponse(updated, roomName(updated.getRoomId()));
    }

    @Transactional
    public void delete(Long id) {
        Camera camera = require(id);
        cameraMapper.deleteById(id);
        auditService.log("CAMERA_DELETE", "CAMERA", id,
                Map.of("name", camera.getName(), "host", camera.getHost()));
    }

    public CameraDtos.StreamResponse stream(Long id) {
        Camera camera = require(id);
        String streamName = streamName(camera);
        if (camera.getEnabled() == null || camera.getEnabled() != 1) {
            return new CameraDtos.StreamResponse(streamName, false, null, "摄像头已禁用");
        }
        SettingsService.MediaConfig media = settingsService.mediaConfig();
        if (!media.enabled() || !StringUtils.hasText(media.publicUrl())) {
            return new CameraDtos.StreamResponse(streamName, false, null,
                    "未配置媒体网关（go2rtc），请管理员在系统设置中启用并填写访问地址");
        }
        String base = media.publicUrl().trim().replaceAll("/+$", "");
        String playerUrl = base + "/stream.html?src=" + streamName;
        return new CameraDtos.StreamResponse(streamName, true, playerUrl, null);
    }

    public CameraDtos.TestResponse test(Long id) {
        Camera camera = require(id);
        ProbeResult result = probe(camera);
        long now = System.currentTimeMillis();
        String status = result.ok() ? "ONLINE" : "OFFLINE";
        cameraMapper.update(null, new LambdaUpdateWrapper<Camera>()
                .eq(Camera::getId, id)
                .set(Camera::getStatus, status)
                .set(Camera::getLastCheckedAt, now));
        auditService.log("CAMERA_TEST", "CAMERA", id, Map.of(
                "name", camera.getName(),
                "host", camera.getHost(),
                "port", camera.getPort(),
                "ok", result.ok(),
                "message", truncate(result.message(), 200)));
        return new CameraDtos.TestResponse(result.ok(), status, result.message(), now);
    }

    /**
     * 定期探测摄像头 TCP 端口，更新在线状态；不写审计避免刷屏。
     */
    @Scheduled(fixedDelayString = "${app.camera.check-interval-ms:60000}", initialDelayString = "20000")
    public void statusTick() {
        List<Camera> cameras = cameraMapper.selectList(new LambdaQueryWrapper<Camera>()
                .eq(Camera::getEnabled, 1));
        for (Camera camera : cameras) {
            try {
                ProbeResult result = probe(camera);
                cameraMapper.update(null, new LambdaUpdateWrapper<Camera>()
                        .eq(Camera::getId, camera.getId())
                        .set(Camera::getStatus, result.ok() ? "ONLINE" : "OFFLINE")
                        .set(Camera::getLastCheckedAt, System.currentTimeMillis()));
            } catch (Exception e) {
                log.warn("camera health check failed id={}: {}", camera.getId(), e.getMessage());
            }
        }
    }

    public CameraDtos.MediaConfigResponse mediaConfig() {
        List<Camera> cameras = cameraMapper.selectList(new LambdaQueryWrapper<Camera>()
                .eq(Camera::getEnabled, 1)
                .orderByAsc(Camera::getId));
        StringBuilder yaml = new StringBuilder();
        yaml.append("# go2rtc streams generated by home-core at ").append(Instant.now()).append('\n');
        yaml.append("# WARNING: 此文件包含摄像头明文 RTSP 凭据，仅保存在 go2rtc 私有目录，权限设为 600\n");
        if (cameras.isEmpty()) {
            yaml.append("streams: {}\n");
        } else {
            yaml.append("streams:\n");
            for (Camera camera : cameras) {
                yaml.append("  ").append(streamName(camera)).append(":\n");
                yaml.append("    - ").append(yamlQuote(buildRtspUrl(camera))).append('\n');
            }
        }
        auditService.log("CAMERA_MEDIA_CONFIG", "CAMERA", null,
                Map.of("count", cameras.size()));
        return new CameraDtos.MediaConfigResponse("go2rtc.streams.yaml", yaml.toString(), cameras.size());
    }

    public Camera require(Long id) {
        Camera camera = cameraMapper.selectById(id);
        if (camera == null) {
            throw new BizException(404, "摄像头不存在");
        }
        return camera;
    }

    private ProbeResult probe(Camera camera) {
        int timeout = properties.getCamera().getConnectTimeoutMs();
        int port = camera.getPort() == null ? 554 : camera.getPort();
        try {
            List<InetAddress> addresses = hostValidator.resolve(camera.getHost());
            Exception last = null;
            for (InetAddress address : addresses) {
                try (Socket socket = new Socket()) {
                    socket.connect(new InetSocketAddress(address, port), timeout);
                    return new ProbeResult(true, "连接成功");
                } catch (Exception e) {
                    last = e;
                }
            }
            return new ProbeResult(false, friendlyError(last));
        } catch (BizException e) {
            return new ProbeResult(false, e.getMessage());
        }
    }

    private String buildRtspUrl(Camera camera) {
        String host = camera.getHost() == null ? "" : camera.getHost();
        String hostPart = host.contains(":") ? "[" + host + "]" : host;
        int port = camera.getPort() == null ? 554 : camera.getPort();
        String path = camera.getPath() == null || camera.getPath().isBlank() ? "/" : camera.getPath();
        if (!path.startsWith("/")) {
            path = "/" + path;
        }
        String username = decryptOrNull(camera.getUsernameCipher(), "用户名");
        String password = decryptOrNull(camera.getPasswordCipher(), "密码");
        StringBuilder url = new StringBuilder("rtsp://");
        if (StringUtils.hasText(username)) {
            url.append(encodeUserInfo(username));
            if (StringUtils.hasText(password)) {
                url.append(':').append(encodeUserInfo(password));
            }
            url.append('@');
        }
        url.append(hostPart).append(':').append(port).append(path);
        return url.toString();
    }

    private String decryptOrNull(String cipher, String label) {
        if (!StringUtils.hasText(cipher)) {
            return null;
        }
        try {
            return cryptoService.decrypt(cipher);
        } catch (Exception e) {
            throw new BizException(500, "摄像头" + label + "解密失败，请重新保存摄像头凭据");
        }
    }

    private String encodeUserInfo(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private String yamlQuote(String value) {
        return "'" + value.replace("'", "''") + "'";
    }

    private String streamName(Camera camera) {
        return "cam-" + camera.getId();
    }

    private String friendlyError(Exception e) {
        if (e == null) {
            return "无法连接";
        }
        if (e instanceof SocketTimeoutException) {
            return "连接超时";
        }
        if (e instanceof ConnectException) {
            return "连接被拒绝或主机不可达";
        }
        return truncate(e.getMessage() == null ? "连接失败" : e.getMessage(), 200);
    }

    private String normalizeProtocol(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "RTSP";
        }
        String protocol = raw.trim().toUpperCase(Locale.ROOT);
        if (!"RTSP".equals(protocol)) {
            throw new BizException(400, "当前仅支持 RTSP 协议");
        }
        return protocol;
    }

    private String normalizePath(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "/";
        }
        String path = raw.trim();
        if (!path.startsWith("/")) {
            throw new BizException(400, "RTSP 路径必须以 / 开头");
        }
        if (path.length() > 255) {
            throw new BizException(400, "RTSP 路径过长");
        }
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (Character.isWhitespace(c) || Character.isISOControl(c) || c == '#') {
                throw new BizException(400, "RTSP 路径包含非法字符");
            }
        }
        return path;
    }

    private String normalizeUsername(String raw) {
        if (raw == null) {
            return null;
        }
        String username = raw.trim();
        if (username.length() > 64) {
            throw new BizException(400, "用户名最长 64 位");
        }
        for (int i = 0; i < username.length(); i++) {
            if (Character.isISOControl(username.charAt(i))) {
                throw new BizException(400, "用户名包含非法字符");
            }
        }
        return username;
    }

    private String validatePassword(String raw) {
        if (raw == null) {
            return null;
        }
        if (raw.length() > 128) {
            throw new BizException(400, "密码最长 128 位");
        }
        for (int i = 0; i < raw.length(); i++) {
            if (Character.isISOControl(raw.charAt(i))) {
                throw new BizException(400, "密码包含非法字符");
            }
        }
        return raw;
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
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

    private CameraDtos.Response toResponse(Camera camera, String roomName) {
        return new CameraDtos.Response(
                camera.getId(),
                camera.getRoomId(),
                roomName,
                camera.getName(),
                camera.getProtocol(),
                camera.getHost(),
                camera.getPort(),
                camera.getPath(),
                StringUtils.hasText(camera.getUsernameCipher()),
                StringUtils.hasText(camera.getPasswordCipher()),
                camera.getEnabled(),
                camera.getStatus(),
                camera.getLastCheckedAt(),
                camera.getRemark(),
                camera.getCreatedAt());
    }

    private record ProbeResult(boolean ok, String message) {
    }
}
