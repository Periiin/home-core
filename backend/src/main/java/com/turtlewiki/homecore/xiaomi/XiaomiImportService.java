package com.turtlewiki.homecore.xiaomi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.turtlewiki.homecore.audit.AuditService;
import com.turtlewiki.homecore.camera.SafeHostValidator;
import com.turtlewiki.homecore.common.BizException;
import com.turtlewiki.homecore.crypto.CryptoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 批量导入米家设备 token（支持 token-extractor 的 JSON、JSONL、控制台文本块）。
 * 同时写入 xiaomi_credential（按 did 匹配局域网发现）和 xiaomi_device（有内网 IP 时直接创建）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class XiaomiImportService {

    private static final Pattern TOKEN_PATTERN = Pattern.compile("^[0-9a-fA-F]{32}$");
    private static final Pattern ANSI_PATTERN = Pattern.compile("\\x1B\\[[;\\d]*m");
    private static final Pattern TEXT_KEY_PATTERN = Pattern.compile(
            "^(NAME|ID|MAC|IP|TOKEN|MODEL|BLE KEY)\\s*[:：]\\s*(.*)$", Pattern.CASE_INSENSITIVE);
    private static final int MAX_ERRORS = 20;

    private final XiaomiDeviceMapper deviceMapper;
    private final XiaomiCredentialMapper credentialMapper;
    private final CryptoService cryptoService;
    private final SafeHostValidator hostValidator;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public XiaomiDtos.ImportResponse importContent(String content) {
        List<ImportItem> rawItems = parse(content);
        int total = rawItems.size();
        int created = 0;
        int updated = 0;
        int stored = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<>();
        Map<String, ImportItem> dedup = new LinkedHashMap<>();

        int index = 0;
        for (ImportItem raw : rawItems) {
            index++;
            String token = raw.token() == null ? "" : raw.token().trim().toLowerCase(Locale.ROOT);
            if (!TOKEN_PATTERN.matcher(token).matches()) {
                skipped++;
                addError(errors, "第 " + index + " 条：token 不是 32 位十六进制，已跳过");
                continue;
            }
            String did = normalizeDid(raw.did());
            String host = normalizeHost(raw.host());
            if (did == null && host == null) {
                skipped++;
                addError(errors, "第 " + index + " 条：缺少设备 ID 和有效内网 IP，无法导入");
                continue;
            }
            ImportItem item = new ImportItem(did, cleanName(raw.name(), raw.model()),
                    normalizeModel(raw.model()), host, token, raw.mac());
            String key = did != null ? "did:" + did : "host:" + host + ":" + token;
            if (dedup.put(key, item) != null) {
                skipped++;
                addError(errors, "第 " + index + " 条：重复设备（" + (did != null ? did : host) + "）已合并");
            }
        }

        for (ImportItem item : dedup.values()) {
            if (item.did() != null) {
                upsertCredential(item);
            }
            XiaomiDevice existing = findExisting(item.did(), item.host());
            if (existing != null) {
                if (updateExisting(existing, item)) {
                    updated++;
                } else {
                    skipped++;
                }
            } else if (item.host() != null) {
                createDevice(item);
                created++;
            } else {
                stored++;
            }
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("total", total);
        detail.put("created", created);
        detail.put("updated", updated);
        detail.put("stored", stored);
        detail.put("skipped", skipped);
        auditService.log("XIAOMI_IMPORT", "XIAOMI", null, detail);
        return new XiaomiDtos.ImportResponse(total, created, updated, stored, skipped, errors);
    }

    private List<ImportItem> parse(String content) {
        String text = content == null ? "" : content.trim();
        if (!text.isEmpty()) {
            text = ANSI_PATTERN.matcher(text).replaceAll("");
        }
        if (text.isEmpty()) {
            return List.of();
        }
        List<ImportItem> out = new ArrayList<>();
        boolean parsedJson = false;
        try {
            JsonNode root = objectMapper.readTree(text);
            if (root != null && (root.isObject() || root.isArray())) {
                collectJsonDevices(root, out);
                parsedJson = true;
            }
        } catch (Exception ignored) {
            // 不是单个 JSON，继续尝试 JSONL / 文本块
        }
        if (!parsedJson) {
            List<ImportItem> jsonLines = new ArrayList<>();
            boolean anyJsonLine = false;
            for (String line : text.split("\\r?\\n")) {
                String trimmed = line.trim();
                if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
                    continue;
                }
                try {
                    JsonNode node = objectMapper.readTree(trimmed);
                    if (node != null) {
                        collectJsonDevices(node, jsonLines);
                        anyJsonLine = true;
                    }
                } catch (Exception ignored) {
                    // 忽略非 JSON 行
                }
            }
            if (anyJsonLine) {
                out.addAll(jsonLines);
                parsedJson = true;
            }
        }
        if (!parsedJson) {
            out.addAll(parseTextBlocks(text));
        }
        return out;
    }

    private void collectJsonDevices(JsonNode node, List<ImportItem> out) {
        if (node == null) {
            return;
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                collectJsonDevices(child, out);
            }
            return;
        }
        if (!node.isObject()) {
            return;
        }
        if (node.has("homes") && node.get("homes").isArray()) {
            for (JsonNode home : node.get("homes")) {
                if (home.isObject() && home.has("devices")) {
                    collectJsonDevices(home.get("devices"), out);
                }
            }
            return;
        }
        if (node.has("devices") && node.get("devices").isArray()) {
            for (JsonNode device : node.get("devices")) {
                if (!device.isObject()) {
                    continue;
                }
                ImportItem item = itemFromJson(device, null);
                if (item != null) {
                    out.add(item);
                }
            }
            return;
        }
        if (!node.has("token") && !node.has("did") && !node.has("model") && !node.has("name") && !node.has("id")) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                if (entry.getValue().isObject()) {
                    ImportItem item = itemFromJson(entry.getValue(), entry.getKey());
                    if (item != null) {
                        out.add(item);
                    }
                }
            }
            return;
        }
        ImportItem item = itemFromJson(node, null);
        if (item != null) {
            out.add(item);
        }
    }

    private ImportItem itemFromJson(JsonNode node, String fallbackDid) {
        String token = firstText(node, "token", "tokenHex", "token_hex");
        String did = firstText(node, "did", "id", "deviceId", "device_id");
        if (!StringUtils.hasText(did)) {
            did = fallbackDid;
        }
        String name = firstText(node, "name", "deviceName", "device_name");
        String model = firstText(node, "model", "modelName");
        String host = firstText(node, "localip", "localIp", "local_ip", "ip", "host");
        String mac = firstText(node, "mac", "macAddress");
        if (!StringUtils.hasText(token) && !StringUtils.hasText(did) && !StringUtils.hasText(host)) {
            return null;
        }
        return new ImportItem(did, name, model, host, token, mac);
    }

    private String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            if (!node.has(field) || node.get(field).isNull()) {
                continue;
            }
            JsonNode value = node.get(field);
            if (!value.isValueNode()) {
                continue;
            }
            String text = value.asText("").trim();
            if (StringUtils.hasText(text)) {
                return text;
            }
        }
        return null;
    }

    private List<ImportItem> parseTextBlocks(String text) {
        List<ImportItem> out = new ArrayList<>();
        Block block = new Block();
        for (String rawLine : text.split("\\r?\\n")) {
            String line = rawLine.trim();
            if (line.matches("^-{3,}$")) {
                block.flush(out);
                continue;
            }
            Matcher matcher = TEXT_KEY_PATTERN.matcher(line);
            if (!matcher.matches()) {
                continue;
            }
            String key = matcher.group(1).toUpperCase(Locale.ROOT);
            String value = matcher.group(2).trim();
            if ("NAME".equals(key) && block.hasDeviceData()) {
                block.flush(out);
            }
            switch (key) {
                case "NAME" -> block.name = value;
                case "ID" -> block.did = value;
                case "MAC" -> block.mac = value;
                case "IP" -> block.host = value;
                case "TOKEN" -> block.token = value;
                case "MODEL" -> block.model = value;
                default -> {
                    // 忽略 BLE KEY 等字段
                }
            }
        }
        block.flush(out);
        return out;
    }

    private void upsertCredential(ImportItem item) {
        XiaomiCredential existing = credentialMapper.selectById(item.did());
        boolean tokenMatches = existing != null && tokenMatches(existing.getTokenCipher(), item.token());
        if (existing == null) {
            XiaomiCredential credential = new XiaomiCredential();
            credential.setDid(item.did());
            credential.setName(truncate(item.name(), 64));
            credential.setModel(truncate(item.model(), 128));
            credential.setMac(truncate(item.mac(), 64));
            credential.setTokenCipher(cryptoService.encrypt(item.token()));
            credential.setLastIp(item.host());
            credentialMapper.insert(credential);
            return;
        }
        LambdaUpdateWrapper<XiaomiCredential> update = new LambdaUpdateWrapper<XiaomiCredential>()
                .eq(XiaomiCredential::getDid, item.did());
        boolean changed = false;
        if (!tokenMatches) {
            update.set(XiaomiCredential::getTokenCipher, cryptoService.encrypt(item.token()));
            changed = true;
        }
        if (StringUtils.hasText(item.name()) && !Objects.equals(item.name(), existing.getName())) {
            update.set(XiaomiCredential::getName, truncate(item.name(), 64));
            changed = true;
        }
        if (StringUtils.hasText(item.model()) && !Objects.equals(item.model(), existing.getModel())) {
            update.set(XiaomiCredential::getModel, truncate(item.model(), 128));
            changed = true;
        }
        if (StringUtils.hasText(item.mac()) && !Objects.equals(item.mac(), existing.getMac())) {
            update.set(XiaomiCredential::getMac, truncate(item.mac(), 64));
            changed = true;
        }
        if (item.host() != null && !Objects.equals(item.host(), existing.getLastIp())) {
            update.set(XiaomiCredential::getLastIp, item.host());
            changed = true;
        }
        if (changed) {
            update.set(XiaomiCredential::getUpdatedAt, System.currentTimeMillis());
            credentialMapper.update(null, update);
        }
    }

    private XiaomiDevice findExisting(String did, String host) {
        if (did != null) {
            List<XiaomiDevice> list = deviceMapper.selectList(new LambdaQueryWrapper<XiaomiDevice>()
                    .eq(XiaomiDevice::getDid, did));
            if (!list.isEmpty()) {
                return list.get(0);
            }
        }
        if (host != null) {
            List<XiaomiDevice> list = deviceMapper.selectList(new LambdaQueryWrapper<XiaomiDevice>()
                    .eq(XiaomiDevice::getHost, host));
            if (!list.isEmpty()) {
                return list.get(0);
            }
        }
        return null;
    }

    private boolean updateExisting(XiaomiDevice existing, ImportItem item) {
        LambdaUpdateWrapper<XiaomiDevice> update = new LambdaUpdateWrapper<XiaomiDevice>()
                .eq(XiaomiDevice::getId, existing.getId());
        boolean changed = false;
        boolean connectionChanged = false;
        if (!tokenMatches(existing.getTokenCipher(), item.token())) {
            update.set(XiaomiDevice::getTokenCipher, cryptoService.encrypt(item.token()));
            changed = true;
            connectionChanged = true;
        }
        if (item.host() != null && !Objects.equals(item.host(), existing.getHost())) {
            update.set(XiaomiDevice::getHost, item.host());
            changed = true;
            connectionChanged = true;
        }
        if (item.did() != null && !Objects.equals(item.did(), existing.getDid())) {
            update.set(XiaomiDevice::getDid, item.did());
            changed = true;
        }
        if (item.model() != null && !Objects.equals(item.model(), existing.getModel())) {
            update.set(XiaomiDevice::getModel, item.model());
            update.set(XiaomiDevice::getSpecModel, null);
            update.set(XiaomiDevice::getSpecJson, null);
            changed = true;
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
        return true;
    }

    private void createDevice(ImportItem item) {
        XiaomiDevice device = new XiaomiDevice();
        device.setName(item.name());
        device.setModel(item.model());
        device.setHost(item.host());
        device.setTokenCipher(cryptoService.encrypt(item.token()));
        device.setDid(item.did());
        device.setEnabled(1);
        device.setPollIntervalSeconds(15);
        device.setOnline(0);
        device.setStateJson("{}");
        device.setRemark("导入");
        deviceMapper.insert(device);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("name", device.getName());
        detail.put("host", device.getHost());
        detail.put("did", device.getDid() == null ? "" : device.getDid());
        auditService.log("XIAOMI_IMPORT_ADD", "XIAOMI", device.getId(), detail);
    }

    private boolean tokenMatches(String cipher, String token) {
        if (!StringUtils.hasText(cipher)) {
            return false;
        }
        try {
            return Objects.equals(cryptoService.decrypt(cipher), token);
        } catch (Exception e) {
            return false;
        }
    }

    private String normalizeHost(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            String host = hostValidator.validateHost(raw.trim());
            hostValidator.resolve(host);
            return host;
        } catch (BizException e) {
            return null;
        }
    }

    private String normalizeDid(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String did = raw.trim();
        if (did.length() > 128 || !did.matches("^[A-Za-z0-9._:-]+$")) {
            return null;
        }
        return did;
    }

    private String normalizeModel(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        return truncate(raw.trim(), 128);
    }

    private String cleanName(String name, String model) {
        if (StringUtils.hasText(name)) {
            return truncate(name.trim(), 64);
        }
        if (StringUtils.hasText(model)) {
            return truncate(model.trim(), 64);
        }
        return "米家设备";
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    private void addError(List<String> errors, String message) {
        if (errors.size() < MAX_ERRORS) {
            errors.add(message);
        }
    }

    private record ImportItem(String did, String name, String model, String host, String token, String mac) {
    }

    private static final class Block {
        private String name;
        private String did;
        private String mac;
        private String host;
        private String token;
        private String model;

        boolean hasDeviceData() {
            return StringUtils.hasText(did) || StringUtils.hasText(token) || StringUtils.hasText(host);
        }

        void flush(List<ImportItem> out) {
            if (hasDeviceData()) {
                out.add(new ImportItem(did, name, model, host, token, mac));
            }
            name = null;
            did = null;
            mac = null;
            host = null;
            token = null;
            model = null;
        }
    }
}
