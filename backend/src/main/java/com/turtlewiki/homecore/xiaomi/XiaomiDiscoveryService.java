package com.turtlewiki.homecore.xiaomi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.turtlewiki.homecore.audit.AuditService;
import com.turtlewiki.homecore.camera.SafeHostValidator;
import com.turtlewiki.homecore.common.BizException;
import com.turtlewiki.homecore.config.AppProperties;
import com.turtlewiki.homecore.crypto.CryptoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 局域网自动发现米家设备（miIO UDP 54321 广播 hello）。
 * 用设备 ID（did）匹配 xiaomi_credential 中的 token：
 * - 有 token 且尚未建档：自动创建 xiaomi_device 并立即刷新；
 * - 已建档：自动更新 IP / token；
 * - 无 token：只报告为未知设备（少数设备 hello 响应里带 token 时会先验证再自动建档）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class XiaomiDiscoveryService {

    private static final byte[] HELLO = hex("21310020ffffffffffffffffffffffffffffffffffffffffffffffffffffffff");
    private static final int PORT = 54321;

    private final XiaomiDeviceMapper deviceMapper;
    private final XiaomiCredentialMapper credentialMapper;
    private final XiaomiDeviceService deviceService;
    private final CryptoService cryptoService;
    private final SafeHostValidator hostValidator;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final AppProperties properties;

    private final ReentrantLock scanLock = new ReentrantLock();

    @Scheduled(fixedDelayString = "${app.xiaomi.discovery-interval-ms:60000}", initialDelayString = "20000")
    public void discoveryTick() {
        if (!properties.getXiaomi().isDiscoveryEnabled()) {
            return;
        }
        try {
            XiaomiDtos.DiscoverResponse response = discoverAndAutoAdd();
            if (response.added() > 0 || response.updated() > 0) {
                log.info("xiaomi discovery: discovered={} added={} updated={} unknown={}",
                        response.discovered(), response.added(), response.updated(), response.unknown());
            }
        } catch (BizException e) {
            log.debug("xiaomi discovery skipped: {}", e.getMessage());
        } catch (Exception e) {
            log.warn("xiaomi discovery failed: {}", e.getMessage());
        }
    }

    public XiaomiDtos.DiscoverResponse discoverAndAutoAdd() {
        if (!scanLock.tryLock()) {
            throw new BizException(409, "正在扫描局域网，请稍后重试");
        }
        try {
            List<Discovered> discovered = scan();
            int added = 0;
            int updated = 0;
            int unknown = 0;
            List<XiaomiDtos.DiscoveredItem> items = new ArrayList<>();
            for (Discovered item : discovered) {
                Outcome outcome = handleDiscovered(item);
                if (outcome.added()) {
                    added++;
                }
                if (outcome.updated()) {
                    updated++;
                }
                if (!outcome.known()) {
                    unknown++;
                }
                items.add(new XiaomiDtos.DiscoveredItem(
                        item.did(), item.ip(), outcome.known(), outcome.name(), outcome.added()));
            }
            return new XiaomiDtos.DiscoverResponse(items.size(), added, updated, unknown, items);
        } finally {
            scanLock.unlock();
        }
    }

    private Outcome handleDiscovered(Discovered discovered) {
        String did = discovered.did();
        String ip = discovered.ip();
        XiaomiCredential credential = did == null ? null : credentialMapper.selectById(did);
        XiaomiDevice existing = findExisting(did, ip);
        if (existing != null) {
            boolean changed = syncExisting(existing, discovered, credential);
            return new Outcome(true, changed, false, existing.getName());
        }

        String tokenCipher = null;
        String name = null;
        String model = null;
        boolean known = credential != null;
        if (credential != null) {
            tokenCipher = credential.getTokenCipher();
            name = credential.getName();
            model = credential.getModel();
        } else if (discovered.candidateToken() != null) {
            // 少数设备（或测试模拟器）的 hello 响应会带 token；先验证能否通信再入库
            try {
                MiioClient client = new MiioClient(ip, discovered.candidateToken(),
                        properties.getXiaomi().getTimeoutMs(), 0, objectMapper);
                JsonNode info = client.info();
                if (info != null && info.isObject()) {
                    String infoModel = info.hasNonNull("model") ? info.path("model").asText("") : "";
                    if (StringUtils.hasText(infoModel)) {
                        model = infoModel.trim();
                    }
                }
                tokenCipher = cryptoService.encrypt(discovered.candidateToken());
                name = StringUtils.hasText(model) ? model : "米家设备";
                if (did != null) {
                    XiaomiCredential newCredential = new XiaomiCredential();
                    newCredential.setDid(did);
                    newCredential.setName(truncate(name, 64));
                    newCredential.setModel(truncate(model, 128));
                    newCredential.setTokenCipher(tokenCipher);
                    newCredential.setLastIp(ip);
                    credentialMapper.insert(newCredential);
                }
                known = true;
            } catch (Exception e) {
                log.debug("xiaomi discovery token verify failed did={} ip={}: {}", did, ip, e.getMessage());
            }
        }
        if (!known || tokenCipher == null || did == null) {
            return new Outcome(false, false, false, null);
        }

        XiaomiDevice device = new XiaomiDevice();
        device.setName(StringUtils.hasText(name) ? truncate(name, 64) : "米家设备");
        device.setModel(StringUtils.hasText(model) ? truncate(model, 128) : null);
        device.setHost(ip);
        device.setTokenCipher(tokenCipher);
        device.setDid(did);
        device.setEnabled(1);
        device.setPollIntervalSeconds(15);
        device.setOnline(0);
        device.setStateJson("{}");
        device.setRemark("自动发现");
        deviceMapper.insert(device);
        auditService.log("XIAOMI_AUTO_ADD", "XIAOMI", device.getId(),
                Map.of("name", device.getName(), "did", did, "host", ip));
        try {
            deviceService.refresh(device.getId());
        } catch (Exception e) {
            log.debug("xiaomi auto refresh failed id={}: {}", device.getId(), e.getMessage());
        }
        return new Outcome(true, false, true, device.getName());
    }

    private boolean syncExisting(XiaomiDevice existing, Discovered discovered, XiaomiCredential credential) {
        LambdaUpdateWrapper<XiaomiDevice> update = new LambdaUpdateWrapper<XiaomiDevice>()
                .eq(XiaomiDevice::getId, existing.getId());
        boolean changed = false;
        boolean connectionChanged = false;
        if (StringUtils.hasText(discovered.ip()) && !Objects.equals(discovered.ip(), existing.getHost())) {
            update.set(XiaomiDevice::getHost, discovered.ip());
            changed = true;
            connectionChanged = true;
        }
        if (StringUtils.hasText(discovered.did()) && !Objects.equals(discovered.did(), existing.getDid())) {
            update.set(XiaomiDevice::getDid, discovered.did());
            changed = true;
        }
        if (credential != null && StringUtils.hasText(credential.getTokenCipher())
                && !tokenMatches(existing.getTokenCipher(), credential.getTokenCipher())) {
            update.set(XiaomiDevice::getTokenCipher, credential.getTokenCipher());
            changed = true;
            connectionChanged = true;
        }
        if (!changed) {
            return false;
        }
        if (connectionChanged) {
            update.set(XiaomiDevice::getOnline, 0);
            update.set(XiaomiDevice::getLastError, null);
        }
        update.set(XiaomiDevice::getUpdatedAt, System.currentTimeMillis());
        deviceMapper.update(null, update);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("name", existing.getName());
        detail.put("did", discovered.did() == null ? "" : discovered.did());
        detail.put("host", discovered.ip() == null ? "" : discovered.ip());
        auditService.log("XIAOMI_AUTO_UPDATE", "XIAOMI", existing.getId(), detail);
        return true;
    }

    private XiaomiDevice findExisting(String did, String ip) {
        if (StringUtils.hasText(did)) {
            List<XiaomiDevice> list = deviceMapper.selectList(new LambdaQueryWrapper<XiaomiDevice>()
                    .eq(XiaomiDevice::getDid, did));
            if (!list.isEmpty()) {
                return list.get(0);
            }
        }
        if (StringUtils.hasText(ip)) {
            List<XiaomiDevice> list = deviceMapper.selectList(new LambdaQueryWrapper<XiaomiDevice>()
                    .eq(XiaomiDevice::getHost, ip));
            if (!list.isEmpty()) {
                return list.get(0);
            }
        }
        return null;
    }

    private List<Discovered> scan() {
        long timeoutMs = Math.max(300, properties.getXiaomi().getDiscoveryTimeoutMs());
        Map<String, Discovered> found = new LinkedHashMap<>();
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setBroadcast(true);
            Set<InetAddress> targets = new LinkedHashSet<>();
            targets.add(InetAddress.getByName("255.255.255.255"));
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface networkInterface = interfaces.nextElement();
                try {
                    if (!networkInterface.isUp() || networkInterface.isLoopback()) {
                        continue;
                    }
                    for (InterfaceAddress address : networkInterface.getInterfaceAddresses()) {
                        if (address.getBroadcast() != null) {
                            targets.add(address.getBroadcast());
                        }
                    }
                } catch (Exception ignored) {
                    // 忽略单个网卡异常
                }
            }
            for (InetAddress target : targets) {
                for (int i = 0; i < 2; i++) {
                    try {
                        socket.send(new DatagramPacket(HELLO, HELLO.length, target, PORT));
                    } catch (Exception ignored) {
                        // 某些网卡可能不支持广播，继续其他目标
                    }
                }
            }
            long deadline = System.currentTimeMillis() + timeoutMs;
            byte[] buffer = new byte[1024];
            while (System.currentTimeMillis() < deadline) {
                int remaining = (int) Math.max(50, deadline - System.currentTimeMillis());
                socket.setSoTimeout(Math.min(remaining, 400));
                DatagramPacket response = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(response);
                } catch (SocketTimeoutException e) {
                    continue;
                }
                byte[] data = Arrays.copyOf(response.getData(), response.getLength());
                if (data.length < 32 || readU16(data, 0) != 0x2131) {
                    continue;
                }
                String did = toHex(Arrays.copyOfRange(data, 8, 12));
                if (!StringUtils.hasText(did) || "00000000".equals(did)) {
                    continue;
                }
                String ip = response.getAddress().getHostAddress();
                if (!isPrivateHost(ip)) {
                    continue;
                }
                byte[] tokenField = Arrays.copyOfRange(data, 16, 32);
                String candidate = isAllZero(tokenField) || isAllFF(tokenField) ? null : toHex(tokenField);
                found.put(did, new Discovered(did, ip, candidate));
            }
        } catch (Exception e) {
            throw new BizException(502, "局域网扫描失败：" + e.getMessage());
        }
        return new ArrayList<>(found.values());
    }

    private boolean isPrivateHost(String ip) {
        try {
            String host = hostValidator.validateHost(ip);
            hostValidator.resolve(host);
            return true;
        } catch (BizException e) {
            return false;
        }
    }

    private boolean tokenMatches(String cipherA, String cipherB) {
        if (!StringUtils.hasText(cipherA) || !StringUtils.hasText(cipherB)) {
            return false;
        }
        try {
            return Objects.equals(cryptoService.decrypt(cipherA), cryptoService.decrypt(cipherB));
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean isAllZero(byte[] data) {
        for (byte b : data) {
            if (b != 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean isAllFF(byte[] data) {
        for (byte b : data) {
            if ((b & 0xff) != 0xff) {
                return false;
            }
        }
        return true;
    }

    private static int readU16(byte[] data, int offset) {
        return ((data[offset] & 0xff) << 8) | (data[offset + 1] & 0xff);
    }

    private static byte[] hex(String value) {
        byte[] out = new byte[value.length() / 2];
        for (int i = 0; i < out.length; i++) {
            out[i] = (byte) Integer.parseInt(value.substring(i * 2, i * 2 + 2), 16);
        }
        return out;
    }

    private static String toHex(byte[] data) {
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (byte b : data) {
            sb.append(String.format("%02x", b & 0xff));
        }
        return sb.toString();
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private record Discovered(String did, String ip, String candidateToken) {
    }

    private record Outcome(boolean known, boolean updated, boolean added, String name) {
    }
}
