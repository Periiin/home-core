package com.turtlewiki.homecore.xiaomi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.turtlewiki.homecore.audit.AuditService;
import com.turtlewiki.homecore.camera.SafeHostValidator;
import com.turtlewiki.homecore.common.BizException;
import com.turtlewiki.homecore.config.AppProperties;
import com.turtlewiki.homecore.crypto.CryptoService;
import com.turtlewiki.homecore.room.Room;
import com.turtlewiki.homecore.room.RoomMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class XiaomiDeviceService {

    private static final int MAX_PROPERTIES_PER_REQUEST = 10;
    private static final String TOKEN_PATTERN = "^[0-9a-fA-F]{32}$";
    private static final Pattern METHOD_PATTERN = Pattern.compile("^[A-Za-z0-9_.-]{1,64}$");

    private final XiaomiDeviceMapper deviceMapper;
    private final RoomMapper roomMapper;
    private final CryptoService cryptoService;
    private final SafeHostValidator hostValidator;
    private final XiaomiSpecService specService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;
    private final AppProperties properties;

    private final ConcurrentHashMap<Long, ReentrantLock> locks = new ConcurrentHashMap<>();

    public List<XiaomiDtos.Response> list() {
        Map<Long, String> roomNames = roomNames();
        return deviceMapper.selectList(new LambdaQueryWrapper<XiaomiDevice>()
                        .orderByAsc(XiaomiDevice::getRoomId)
                        .orderByAsc(XiaomiDevice::getId))
                .stream()
                .map(device -> toResponse(device, roomNames.get(device.getRoomId())))
                .toList();
    }

    public XiaomiDtos.Response get(Long id) {
        XiaomiDevice device = require(id);
        return toResponse(device, roomName(device.getRoomId()));
    }

    @Transactional
    public XiaomiDtos.Response create(XiaomiDtos.Request request) {
        if (request.roomId() != null) {
            requireRoom(request.roomId());
        }
        String host = validateHost(request.host());
        String token = normalizeToken(request.token());
        String model = normalizeModel(request.model());
        XiaomiDevice device = new XiaomiDevice();
        device.setRoomId(request.roomId());
        device.setName(request.name().trim());
        device.setModel(model);
        device.setHost(host);
        device.setTokenCipher(cryptoService.encrypt(token));
        device.setEnabled(request.enabled() == null || request.enabled() ? 1 : 0);
        device.setPollIntervalSeconds(request.pollIntervalSeconds() == null ? 15 : request.pollIntervalSeconds());
        device.setOnline(0);
        device.setStateJson("{}");
        device.setRemark(StringUtils.hasText(request.remark()) ? request.remark().trim() : null);
        deviceMapper.insert(device);
        auditService.log("XIAOMI_CREATE", "XIAOMI", device.getId(),
                Map.of("name", device.getName(), "host", host));
        return toResponse(device, roomName(device.getRoomId()));
    }

    @Transactional
    public XiaomiDtos.Response update(Long id, XiaomiDtos.Request request) {
        XiaomiDevice device = require(id);
        if (request.roomId() != null) {
            requireRoom(request.roomId());
        }
        String host = validateHost(request.host());
        String tokenCipher = device.getTokenCipher();
        boolean tokenChanged = false;
        if (request.token() != null && StringUtils.hasText(request.token())) {
            tokenCipher = cryptoService.encrypt(normalizeToken(request.token()));
            tokenChanged = true;
        }
        String model = request.model() == null ? device.getModel() : normalizeModel(request.model());
        boolean modelChanged = !Objects.equals(model, device.getModel());
        boolean connectionChanged = tokenChanged || !Objects.equals(host, device.getHost());

        String specModel = modelChanged ? null : device.getSpecModel();
        String specJson = modelChanged ? null : device.getSpecJson();
        String did = connectionChanged ? null : device.getDid();
        Integer online = connectionChanged ? 0 : device.getOnline();
        String lastError = connectionChanged ? null : device.getLastError();

        deviceMapper.update(null, new LambdaUpdateWrapper<XiaomiDevice>()
                .eq(XiaomiDevice::getId, id)
                .set(XiaomiDevice::getRoomId, request.roomId())
                .set(XiaomiDevice::getName, request.name().trim())
                .set(XiaomiDevice::getModel, model)
                .set(XiaomiDevice::getHost, host)
                .set(XiaomiDevice::getTokenCipher, tokenCipher)
                .set(XiaomiDevice::getDid, did)
                .set(XiaomiDevice::getSpecModel, specModel)
                .set(XiaomiDevice::getSpecJson, specJson)
                .set(XiaomiDevice::getOnline, online)
                .set(XiaomiDevice::getLastError, lastError)
                .set(XiaomiDevice::getEnabled, request.enabled() == null
                        ? device.getEnabled() : (request.enabled() ? 1 : 0))
                .set(XiaomiDevice::getPollIntervalSeconds, request.pollIntervalSeconds() == null
                        ? device.getPollIntervalSeconds() : request.pollIntervalSeconds())
                .set(XiaomiDevice::getRemark, request.remark() == null
                        ? device.getRemark() : (request.remark().isBlank() ? null : request.remark().trim()))
                .set(XiaomiDevice::getUpdatedAt, System.currentTimeMillis()));
        auditService.log("XIAOMI_UPDATE", "XIAOMI", id,
                Map.of("name", request.name().trim(), "host", host));
        XiaomiDevice updated = require(id);
        return toResponse(updated, roomName(updated.getRoomId()));
    }

    @Transactional
    public void delete(Long id) {
        XiaomiDevice device = require(id);
        deviceMapper.deleteById(id);
        locks.remove(id);
        auditService.log("XIAOMI_DELETE", "XIAOMI", id,
                Map.of("name", device.getName(), "host", device.getHost()));
    }

    public XiaomiDtos.Response refresh(Long id) {
        XiaomiDevice device = require(id);
        ReentrantLock lock = lockFor(id);
        if (!lock.tryLock()) {
            throw new BizException(409, "设备正在通信，请稍后重试");
        }
        try {
            XiaomiDevice updated = refreshInternal(device);
            return toResponse(updated, roomName(updated.getRoomId()));
        } finally {
            lock.unlock();
        }
    }

    public XiaomiDtos.OperationResponse setProperty(Long id, int siid, int piid, Object value) {
        XiaomiDevice device = require(id);
        ReentrantLock lock = lockFor(id);
        if (!lock.tryLock()) {
            throw new BizException(409, "设备正在通信，请稍后重试");
        }
        try {
            XiaomiSpecService.SpecModel spec = specForOperation(device);
            XiaomiSpecService.PropertySpec property = specService.findProperty(spec, siid, piid)
                    .orElseThrow(() -> new BizException(404, "属性不存在：" + siid + "." + piid));
            if (!property.access().contains("write")) {
                throw new BizException(400, "属性「" + property.label() + "」不可写");
            }
            validateValue(value, property.format(), property.valueRange(), property.valueList(), property.label());
            MiioClient client = clientFor(device);
            JsonNode result = client.setProperty(siid, piid, value);
            String error = findResultError(result);
            if (error != null) {
                throw new BizException(502, "设备写入失败：" + error);
            }
            Map<String, Object> state = readStateMap(device.getStateJson());
            state.put(stateKey(siid, piid), value);
            long now = System.currentTimeMillis();
            String stateJson = writeJson(state);
            deviceMapper.update(null, new LambdaUpdateWrapper<XiaomiDevice>()
                    .eq(XiaomiDevice::getId, id)
                    .set(XiaomiDevice::getStateJson, stateJson)
                    .set(XiaomiDevice::getOnline, 1)
                    .set(XiaomiDevice::getLastSeenAt, now)
                    .set(XiaomiDevice::getLastError, null)
                    .set(XiaomiDevice::getUpdatedAt, now));
            auditService.log("XIAOMI_PROPERTY_SET", "XIAOMI", id, Map.of(
                    "name", device.getName(),
                    "siid", siid,
                    "piid", piid,
                    "property", property.label(),
                    "value", truncate(writeJson(value), 300)));
            return new XiaomiDtos.OperationResponse(true, "属性已写入",
                    parseState(stateJson), result);
        } catch (BizException e) {
            if (e.getCode() >= 500) {
                recordOperationError(id, e);
            }
            throw e;
        } catch (Exception e) {
            recordOperationError(id, e);
            throw new BizException(502, friendlyError(e));
        } finally {
            lock.unlock();
        }
    }

    public XiaomiDtos.OperationResponse callAction(Long id, int siid, int aiid, List<Object> in) {
        XiaomiDevice device = require(id);
        ReentrantLock lock = lockFor(id);
        if (!lock.tryLock()) {
            throw new BizException(409, "设备正在通信，请稍后重试");
        }
        try {
            XiaomiSpecService.SpecModel spec = specForOperation(device);
            XiaomiSpecService.ActionSpec action = specService.findAction(spec, siid, aiid)
                    .orElseThrow(() -> new BizException(404, "动作不存在：" + siid + "." + aiid));
            List<Object> params = in == null ? List.of() : in;
            List<XiaomiSpecService.ActionParamSpec> inputs = action.inputs() == null ? List.of() : action.inputs();
            if (params.size() != inputs.size()) {
                throw new BizException(400, "动作「" + action.label() + "」需要 " + inputs.size() + " 个参数，实际 " + params.size() + " 个");
            }
            for (int i = 0; i < inputs.size(); i++) {
                XiaomiSpecService.ActionParamSpec input = inputs.get(i);
                validateValue(params.get(i), input.format(), input.valueRange(), input.valueList(),
                        action.label() + " - " + input.label());
            }
            MiioClient client = clientFor(device);
            JsonNode result = client.callAction(siid, aiid, params);
            String error = findResultError(result);
            if (error != null) {
                throw new BizException(502, "动作执行失败：" + error);
            }
            long now = System.currentTimeMillis();
            deviceMapper.update(null, new LambdaUpdateWrapper<XiaomiDevice>()
                    .eq(XiaomiDevice::getId, id)
                    .set(XiaomiDevice::getOnline, 1)
                    .set(XiaomiDevice::getLastSeenAt, now)
                    .set(XiaomiDevice::getLastError, null)
                    .set(XiaomiDevice::getUpdatedAt, now));
            auditService.log("XIAOMI_ACTION", "XIAOMI", id, Map.of(
                    "name", device.getName(),
                    "siid", siid,
                    "aiid", aiid,
                    "action", action.label(),
                    "in", truncate(writeJson(params), 300)));
            return new XiaomiDtos.OperationResponse(true, "动作已执行",
                    parseState(device.getStateJson()), result);
        } catch (BizException e) {
            if (e.getCode() >= 500) {
                recordOperationError(id, e);
            }
            throw e;
        } catch (Exception e) {
            recordOperationError(id, e);
            throw new BizException(502, friendlyError(e));
        } finally {
            lock.unlock();
        }
    }

    public XiaomiDtos.RawResponse raw(Long id, String method, Object params) {
        XiaomiDevice device = require(id);
        String cleanMethod = method == null ? "" : method.trim();
        if (!METHOD_PATTERN.matcher(cleanMethod).matches()) {
            throw new BizException(400, "method 格式不正确");
        }
        ReentrantLock lock = lockFor(id);
        if (!lock.tryLock()) {
            throw new BizException(409, "设备正在通信，请稍后重试");
        }
        try {
            MiioClient client = clientFor(device);
            JsonNode result = client.raw(cleanMethod, params);
            long now = System.currentTimeMillis();
            deviceMapper.update(null, new LambdaUpdateWrapper<XiaomiDevice>()
                    .eq(XiaomiDevice::getId, id)
                    .set(XiaomiDevice::getOnline, 1)
                    .set(XiaomiDevice::getLastSeenAt, now)
                    .set(XiaomiDevice::getLastError, null)
                    .set(XiaomiDevice::getUpdatedAt, now));
            auditService.log("XIAOMI_RAW", "XIAOMI", id, Map.of(
                    "name", device.getName(),
                    "method", cleanMethod,
                    "params", truncate(writeJson(params == null ? List.of() : params), 300)));
            return new XiaomiDtos.RawResponse(cleanMethod, result);
        } catch (Exception e) {
            recordOperationError(id, e);
            throw new BizException(502, friendlyError(e));
        } finally {
            lock.unlock();
        }
    }

    public JsonNode spec(Long id) {
        XiaomiDevice device = require(id);
        XiaomiSpecService.SpecModel spec = specService.parse(device.getSpecJson());
        if (spec != null) {
            return specService.toJson(spec);
        }
        if (!StringUtils.hasText(device.getModel())) {
            throw new BizException(400, "尚未识别设备型号，请先刷新设备");
        }
        spec = ensureSpec(device);
        persistSpec(device);
        return specService.toJson(spec);
    }

    public JsonNode previewSpec(String model) {
        return specService.toJson(specService.fetchSpec(model));
    }

    /**
     * 定时轮询：按每台设备的轮询间隔读取属性。
     */
    @Scheduled(fixedDelayString = "${app.xiaomi.poll-tick-ms:5000}", initialDelayString = "15000")
    public void pollTick() {
        List<XiaomiDevice> devices;
        try {
            devices = deviceMapper.selectList(new LambdaQueryWrapper<XiaomiDevice>()
                    .eq(XiaomiDevice::getEnabled, 1));
        } catch (Exception e) {
            log.warn("load xiaomi devices failed: {}", e.getMessage());
            return;
        }
        long now = System.currentTimeMillis();
        for (XiaomiDevice device : devices) {
            int interval = device.getPollIntervalSeconds() == null ? 15 : device.getPollIntervalSeconds();
            long lastPoll = device.getLastPollAt() == null ? 0 : device.getLastPollAt();
            if (now - lastPoll < interval * 1000L) {
                continue;
            }
            ReentrantLock lock = lockFor(device.getId());
            if (!lock.tryLock()) {
                continue;
            }
            try {
                refreshInternal(device);
            } catch (Exception e) {
                log.debug("xiaomi poll failed id={}: {}", device.getId(), e.getMessage());
            } finally {
                lock.unlock();
            }
        }
    }

    private XiaomiDevice refreshInternal(XiaomiDevice device) {
        boolean connected = false;
        long now = System.currentTimeMillis();
        try {
            MiioClient client = clientFor(device);
            JsonNode info = client.info();
            connected = true;
            if (info != null && info.isObject()) {
                String model = textOrNull(info, "model");
                if (StringUtils.hasText(model)) {
                    device.setModel(model.trim());
                }
                String firmware = textOrNull(info, "fw_ver");
                if (firmware != null) {
                    device.setFirmware(firmware);
                }
                String hardware = textOrNull(info, "hw_ver");
                if (hardware != null) {
                    device.setHardware(hardware);
                }
            }
            String did = client.deviceIdHex();
            if (StringUtils.hasText(did)) {
                device.setDid(did);
            }

            XiaomiSpecService.SpecModel spec = ensureSpec(device);
            Map<String, Object> state = readStateMap(device.getStateJson());
            if (spec != null) {
                List<XiaomiSpecService.PropertySpec> readable = new ArrayList<>();
                for (XiaomiSpecService.ServiceSpec service : spec.services()) {
                    for (XiaomiSpecService.PropertySpec property : service.properties()) {
                        if (property.access() != null && property.access().contains("read")) {
                            readable.add(property);
                        }
                    }
                }
                for (int offset = 0; offset < readable.size(); offset += MAX_PROPERTIES_PER_REQUEST) {
                    List<XiaomiSpecService.PropertySpec> chunk =
                            readable.subList(offset, Math.min(offset + MAX_PROPERTIES_PER_REQUEST, readable.size()));
                    List<Map<String, Object>> params = new ArrayList<>();
                    for (XiaomiSpecService.PropertySpec property : chunk) {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("did", property.siid() + "-" + property.piid());
                        item.put("siid", property.siid());
                        item.put("piid", property.piid());
                        params.add(item);
                    }
                    JsonNode result = client.getProperties(params);
                    collectPropertyResults(result, state);
                }
            }
            long ts = System.currentTimeMillis();
            String stateJson = writeJson(state);
            deviceMapper.update(null, new LambdaUpdateWrapper<XiaomiDevice>()
                    .eq(XiaomiDevice::getId, device.getId())
                    .set(XiaomiDevice::getModel, device.getModel())
                    .set(XiaomiDevice::getFirmware, device.getFirmware())
                    .set(XiaomiDevice::getHardware, device.getHardware())
                    .set(XiaomiDevice::getDid, device.getDid())
                    .set(XiaomiDevice::getSpecModel, device.getSpecModel())
                    .set(XiaomiDevice::getSpecJson, device.getSpecJson())
                    .set(XiaomiDevice::getStateJson, stateJson)
                    .set(XiaomiDevice::getOnline, 1)
                    .set(XiaomiDevice::getLastSeenAt, ts)
                    .set(XiaomiDevice::getLastPollAt, ts)
                    .set(XiaomiDevice::getLastError, null)
                    .set(XiaomiDevice::getUpdatedAt, ts));
            return require(device.getId());
        } catch (Exception e) {
            String message = truncate(friendlyError(e), 500);
            long ts = System.currentTimeMillis();
            try {
                deviceMapper.update(null, new LambdaUpdateWrapper<XiaomiDevice>()
                        .eq(XiaomiDevice::getId, device.getId())
                        .set(XiaomiDevice::getModel, device.getModel())
                        .set(XiaomiDevice::getFirmware, device.getFirmware())
                        .set(XiaomiDevice::getHardware, device.getHardware())
                        .set(XiaomiDevice::getDid, device.getDid())
                        .set(XiaomiDevice::getOnline, connected ? 1 : 0)
                        .set(XiaomiDevice::getLastPollAt, ts)
                        .set(XiaomiDevice::getLastError, message)
                        .set(XiaomiDevice::getUpdatedAt, ts));
            } catch (Exception ignored) {
                // 忽略失败状态写入异常
            }
            throw new BizException(502, message);
        }
    }

    private XiaomiSpecService.SpecModel ensureSpec(XiaomiDevice device) {
        String model = device.getModel();
        if (!StringUtils.hasText(model)) {
            return null;
        }
        if (StringUtils.hasText(device.getSpecJson()) && model.equals(device.getSpecModel())) {
            XiaomiSpecService.SpecModel parsed = specService.parse(device.getSpecJson());
            if (parsed != null) {
                return parsed;
            }
        }
        XiaomiSpecService.SpecModel spec = specService.fetchSpec(model);
        device.setSpecModel(model);
        device.setSpecJson(writeJson(specService.toJson(spec)));
        return spec;
    }

    private XiaomiSpecService.SpecModel specForOperation(XiaomiDevice device) {
        XiaomiSpecService.SpecModel spec = specService.parse(device.getSpecJson());
        if (spec != null) {
            return spec;
        }
        spec = ensureSpec(device);
        if (spec != null) {
            persistSpec(device);
            return spec;
        }
        throw new BizException(400, "尚未获取 MIoT-Spec，请先刷新设备以识别型号");
    }

    private void persistSpec(XiaomiDevice device) {
        deviceMapper.update(null, new LambdaUpdateWrapper<XiaomiDevice>()
                .eq(XiaomiDevice::getId, device.getId())
                .set(XiaomiDevice::getSpecModel, device.getSpecModel())
                .set(XiaomiDevice::getSpecJson, device.getSpecJson())
                .set(XiaomiDevice::getUpdatedAt, System.currentTimeMillis()));
    }

    private void collectPropertyResults(JsonNode result, Map<String, Object> state) {
        if (result == null) {
            return;
        }
        if (result.isArray()) {
            for (JsonNode item : result) {
                collectPropertyResult(item, state);
            }
        } else if (result.isObject()) {
            collectPropertyResult(result, state);
        }
    }

    private void collectPropertyResult(JsonNode item, Map<String, Object> state) {
        if (!item.isObject()) {
            return;
        }
        int code = item.path("code").asInt(0);
        if (code != 0) {
            log.debug("xiaomi property read error siid={} piid={} code={}",
                    item.path("siid").asInt(), item.path("piid").asInt(), code);
            return;
        }
        if (!item.has("value") || item.get("value").isNull()) {
            return;
        }
        int siid = item.path("siid").asInt();
        int piid = item.path("piid").asInt();
        if (siid <= 0 || piid <= 0) {
            return;
        }
        Object value = objectMapper.convertValue(item.get("value"), Object.class);
        state.put(stateKey(siid, piid), value);
    }

    private String findResultError(JsonNode result) {
        if (result == null) {
            return null;
        }
        if (result.isArray()) {
            for (JsonNode item : result) {
                if (item.isObject() && item.has("code") && item.path("code").asInt(0) != 0) {
                    return "code=" + item.path("code").asInt()
                            + (item.hasNonNull("message") ? "，" + item.path("message").asText() : "");
                }
            }
            return null;
        }
        if (result.isObject() && result.has("code") && result.path("code").asInt(0) != 0) {
            return "code=" + result.path("code").asInt()
                    + (result.hasNonNull("message") ? "，" + result.path("message").asText() : "");
        }
        return null;
    }

    private void validateValue(Object value, String format, List<Double> range,
                               List<XiaomiSpecService.ValueOption> options, String label) {
        if (value == null) {
            throw new BizException(400, "「" + label + "」的值不能为空");
        }
        if (options != null && !options.isEmpty()) {
            boolean matched = options.stream().anyMatch(option -> valueEquals(option.value(), value));
            if (!matched) {
                throw new BizException(400, "「" + label + "」的值不在可选范围内");
            }
            return;
        }
        String fmt = format == null ? "string" : format.toLowerCase(Locale.ROOT);
        switch (fmt) {
            case "bool" -> {
                if (!(value instanceof Boolean)) {
                    throw new BizException(400, "「" + label + "」需要布尔值 true/false");
                }
            }
            case "string" -> {
                if (!(value instanceof String text)) {
                    throw new BizException(400, "「" + label + "」需要字符串");
                }
                if (text.length() > 4096) {
                    throw new BizException(400, "「" + label + "」字符串过长");
                }
            }
            case "uint8", "uint16", "uint32", "uint64", "int8", "int16", "int32", "int64" -> {
                if (!(value instanceof Number number)) {
                    throw new BizException(400, "「" + label + "」需要整数");
                }
                double doubleValue = number.doubleValue();
                if (!Double.isFinite(doubleValue) || doubleValue != Math.rint(doubleValue)) {
                    throw new BizException(400, "「" + label + "」需要整数");
                }
                checkRange(doubleValue, range, label, fmt);
            }
            case "float", "double" -> {
                if (!(value instanceof Number number)) {
                    throw new BizException(400, "「" + label + "」需要数字");
                }
                double doubleValue = number.doubleValue();
                if (!Double.isFinite(doubleValue)) {
                    throw new BizException(400, "「" + label + "」需要有限数字");
                }
                checkRange(doubleValue, range, label, fmt);
            }
            default -> {
                if (value instanceof Number number) {
                    checkRange(number.doubleValue(), range, label, fmt);
                } else if (!(value instanceof String) && !(value instanceof Boolean)) {
                    throw new BizException(400, "「" + label + "」的值格式不支持");
                }
            }
        }
    }

    private void checkRange(double value, List<Double> range, String label, String format) {
        if (range != null && range.size() >= 2) {
            double min = range.get(0);
            double max = range.get(1);
            if (value < min || value > max) {
                throw new BizException(400, "「" + label + "」取值范围为 " + formatNumber(min) + " - " + formatNumber(max));
            }
            return;
        }
        double min;
        double max;
        switch (format) {
            case "uint8" -> {
                min = 0;
                max = 255;
            }
            case "uint16" -> {
                min = 0;
                max = 65535;
            }
            case "uint32" -> {
                min = 0;
                max = 4294967295L;
            }
            case "int8" -> {
                min = -128;
                max = 127;
            }
            case "int16" -> {
                min = -32768;
                max = 32767;
            }
            case "int32" -> {
                min = Integer.MIN_VALUE;
                max = Integer.MAX_VALUE;
            }
            default -> {
                return;
            }
        }
        if (value < min || value > max) {
            throw new BizException(400, "「" + label + "」取值范围为 " + formatNumber(min) + " - " + formatNumber(max));
        }
    }

    private boolean valueEquals(Object optionValue, Object value) {
        if (optionValue instanceof Number a && value instanceof Number b) {
            try {
                return new BigDecimal(a.toString()).compareTo(new BigDecimal(b.toString())) == 0;
            } catch (Exception e) {
                return a.doubleValue() == b.doubleValue();
            }
        }
        return Objects.equals(optionValue, value) || String.valueOf(optionValue).equals(String.valueOf(value));
    }

    private String formatNumber(double value) {
        if (value == Math.rint(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
    }

    private MiioClient clientFor(XiaomiDevice device) {
        String token = decryptToken(device);
        return new MiioClient(device.getHost(), token, properties.getXiaomi().getTimeoutMs(), 1, objectMapper);
    }

    private String decryptToken(XiaomiDevice device) {
        if (!StringUtils.hasText(device.getTokenCipher())) {
            throw new BizException(400, "设备未配置 token");
        }
        try {
            return cryptoService.decrypt(device.getTokenCipher());
        } catch (Exception e) {
            throw new BizException(500, "token 解密失败，请重新保存 token");
        }
    }

    private String validateHost(String rawHost) {
        String host = hostValidator.validateHost(rawHost);
        hostValidator.resolve(host);
        return host;
    }

    private String normalizeToken(String rawToken) {
        String token = rawToken == null ? "" : rawToken.trim();
        if (!token.matches(TOKEN_PATTERN)) {
            throw new BizException(400, "token 必须是 32 位十六进制字符串");
        }
        return token.toLowerCase(Locale.ROOT);
    }

    private String normalizeModel(String rawModel) {
        if (!StringUtils.hasText(rawModel)) {
            return null;
        }
        String model = rawModel.trim();
        if (model.length() > 128) {
            throw new BizException(400, "型号最长 128 位");
        }
        return model;
    }

    private void recordOperationError(Long id, Exception e) {
        try {
            deviceMapper.update(null, new LambdaUpdateWrapper<XiaomiDevice>()
                    .eq(XiaomiDevice::getId, id)
                    .set(XiaomiDevice::getOnline, 0)
                    .set(XiaomiDevice::getLastError, truncate(friendlyError(e), 500))
                    .set(XiaomiDevice::getUpdatedAt, System.currentTimeMillis()));
        } catch (Exception ignored) {
            // 忽略失败状态写入异常
        }
    }

    private String friendlyError(Exception e) {
        if (e instanceof BizException biz) {
            return biz.getMessage();
        }
        if (e instanceof MiioClient.MiioException miio) {
            return miio.getMessage();
        }
        return e.getMessage() == null ? "设备通信失败" : e.getMessage();
    }

    private Map<Long, String> roomNames() {
        Map<Long, String> names = new LinkedHashMap<>();
        for (Room room : roomMapper.selectList(null)) {
            names.put(room.getId(), room.getName());
        }
        return names;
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

    private XiaomiDevice require(Long id) {
        XiaomiDevice device = deviceMapper.selectById(id);
        if (device == null) {
            throw new BizException(404, "米家设备不存在");
        }
        return device;
    }

    private ReentrantLock lockFor(Long id) {
        return locks.computeIfAbsent(id, key -> new ReentrantLock());
    }

    private String stateKey(int siid, int piid) {
        return siid + "." + piid;
    }

    private JsonNode parseState(String json) {
        if (!StringUtils.hasText(json)) {
            return objectMapper.createObjectNode();
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            return node == null ? objectMapper.createObjectNode() : node;
        } catch (Exception e) {
            return objectMapper.createObjectNode();
        }
    }

    private Map<String, Object> readStateMap(String json) {
        if (!StringUtils.hasText(json)) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new BizException(500, "JSON 序列化失败");
        }
    }

    private String textOrNull(JsonNode node, String field) {
        if (node == null || !node.has(field) || node.get(field).isNull()) {
            return null;
        }
        String text = node.get(field).asText("");
        return StringUtils.hasText(text) ? text : null;
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }

    private XiaomiDtos.Response toResponse(XiaomiDevice device, String roomName) {
        return new XiaomiDtos.Response(
                device.getId(),
                device.getRoomId(),
                roomName,
                device.getName(),
                device.getModel(),
                device.getHost(),
                StringUtils.hasText(device.getTokenCipher()),
                device.getDid(),
                device.getFirmware(),
                device.getHardware(),
                device.getEnabled(),
                device.getPollIntervalSeconds(),
                device.getOnline(),
                device.getLastSeenAt(),
                device.getLastPollAt(),
                device.getLastError(),
                StringUtils.hasText(device.getSpecJson()),
                parseState(device.getStateJson()),
                device.getRemark(),
                device.getCreatedAt());
    }
}
