package com.turtlewiki.homecore.xiaomi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.turtlewiki.homecore.common.BizException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class XiaomiSpecService {

    private static final String INSTANCES_URL = "https://miot-spec.org/miot-spec-v2/instances?status=released";
    private static final String INSTANCE_URL = "https://miot-spec.org/miot-spec-v2/instance?type=";
    private static final long CACHE_TTL_MS = 6 * 3600 * 1000L;

    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private volatile Map<String, String> modelToType = Map.of();
    private volatile long modelCacheAt = 0;

    private static final Map<String, String> SERVICE_LABELS = Map.ofEntries(
            Map.entry("fish-tank", "鱼缸"),
            Map.entry("light", "灯光"),
            Map.entry("filter", "过滤"),
            Map.entry("alarm", "告警"),
            Map.entry("indicator-light", "指示灯"),
            Map.entry("physical-control-locked", "童锁"),
            Map.entry("no-disturb", "勿扰模式"),
            Map.entry("light-custom", "灯光自定义"),
            Map.entry("feeder", "喂食器"),
            Map.entry("no-disturb-custom", "勿扰设置"),
            Map.entry("exception-card", "异常信息"),
            Map.entry("temp-custom", "温度设置"),
            Map.entry("device-custom", "设备设置"),
            Map.entry("device-information", "设备信息"),
            Map.entry("switch", "开关"),
            Map.entry("power", "功率"),
            Map.entry("use-time", "使用时长"),
            Map.entry("setting", "设置"),
            Map.entry("usb-switch-status", "USB 开关")
    );

    private static final Map<String, String> PROPERTY_LABELS = Map.ofEntries(
            Map.entry("switch-status", "开关"),
            Map.entry("on", "开关"),
            Map.entry("water-pump", "水泵开关"),
            Map.entry("pump-flux", "水泵档位"),
            Map.entry("pump-status-flux", "水泵档位"),
            Map.entry("water-pump-status", "水泵状态"),
            Map.entry("temperature", "温度"),
            Map.entry("feeding-measure", "喂食份数"),
            Map.entry("mode", "灯光模式"),
            Map.entry("brightness", "亮度"),
            Map.entry("flow-speed-level", "流光速度"),
            Map.entry("filter-life-level", "滤芯寿命"),
            Map.entry("filter-left-time", "滤芯剩余时间"),
            Map.entry("alarm", "告警开关"),
            Map.entry("physical-control-locked", "童锁"),
            Map.entry("no-disturb", "勿扰模式"),
            Map.entry("enable-time-period", "勿扰时段"),
            Map.entry("light-water-use-time", "灯光使用时长"),
            Map.entry("light-status-mode", "灯光模式"),
            Map.entry("temp-warn-type", "温度告警类型"),
            Map.entry("bind-timestamp", "绑定时间"),
            Map.entry("trigger-status", "触发状态"),
            Map.entry("feed-operation", "喂食操作"),
            Map.entry("manufacturer", "制造商"),
            Map.entry("model", "型号"),
            Map.entry("serial-number", "设备 ID"),
            Map.entry("firmware-revision", "固件版本"),
            Map.entry("serial-no", "序列号"),
            Map.entry("power-consumption", "耗电量"),
            Map.entry("voltage", "电压"),
            Map.entry("electric-current", "电流"),
            Map.entry("power", "功率"),
            Map.entry("memory", "断电记忆"),
            Map.entry("light", "指示灯"),
            Map.entry("time", "使用时长")
    );

    private static final Map<String, String> ACTION_LABELS = Map.ofEntries(
            Map.entry("pet-food-out", "喂食"),
            Map.entry("toggle-light-mode", "切换灯光模式"),
            Map.entry("reset-filter-life", "重置滤芯寿命"),
            Map.entry("triger-light-effects", "触发灯光特效")
    );

    private static final Map<String, String> ENUM_LABELS = Map.ofEntries(
            Map.entry("Day", "日间"),
            Map.entry("Flow", "流光"),
            Map.entry("Color", "彩光"),
            Map.entry("Night Light", "夜灯"),
            Map.entry("Night", "夜灯"),
            Map.entry("Low", "低"),
            Map.entry("Medium", "中"),
            Map.entry("Middle", "中"),
            Map.entry("High", "高"),
            Map.entry("Level1", "一档"),
            Map.entry("Level2", "二档"),
            Map.entry("Level3", "三档"),
            Map.entry("Idle", "空闲"),
            Map.entry("Busy", "忙碌"),
            Map.entry("Not Inserted", "未安装"),
            Map.entry("Closed", "已关闭"),
            Map.entry("Opened", "已开启"),
            Map.entry("Blocked", "堵塞"),
            Map.entry("Fault", "故障"),
            Map.entry("Success", "成功"),
            Map.entry("Timeout", "超时"),
            Map.entry("Shutdown", "已关机"),
            Map.entry("Device", "设备"),
            Map.entry("Net", "网络"),
            Map.entry("Other", "其他"),
            Map.entry("Upper Limit", "上限"),
            Map.entry("Lower Limit", "下限"),
            Map.entry("Disconnected", "未连接")
    );

    public SpecModel fetchSpec(String rawModel) {
        String model = rawModel == null ? "" : rawModel.trim();
        if (!StringUtils.hasText(model)) {
            throw new BizException(400, "设备型号不能为空");
        }
        if (model.length() > 128 || !model.matches("^[A-Za-z0-9._-]+$")) {
            throw new BizException(400, "设备型号格式不正确");
        }
        String specType = modelTypes().get(model);
        if (!StringUtils.hasText(specType)) {
            throw new BizException(404, "MIoT-Spec 未收录该型号：" + model);
        }
        JsonNode root = getJson(INSTANCE_URL + specType);
        if (!root.isObject()) {
            throw new BizException(502, "MIoT-Spec 返回格式不正确");
        }
        String type = root.path("type").asText(specType);
        String description = root.path("description").asText("");
        List<ServiceSpec> services = new ArrayList<>();
        JsonNode serviceNodes = root.path("services");
        if (serviceNodes.isArray()) {
            for (JsonNode serviceNode : serviceNodes) {
                String serviceType = serviceNode.path("type").asText("");
                String serviceSlug = slugFromType(serviceType, "service");
                if ("device-information".equals(serviceSlug)) {
                    continue;
                }
                int siid = serviceNode.path("iid").asInt();
                String serviceName = serviceNode.path("description").asText("");
                String serviceLabel = labelFor(SERVICE_LABELS, serviceSlug, serviceName,
                        serviceNode.path("comment").asText(""));

                Map<Integer, PropertySpec> propertyByIid = new HashMap<>();
                List<PropertySpec> properties = new ArrayList<>();
                JsonNode propertyNodes = serviceNode.path("properties");
                if (propertyNodes.isArray()) {
                    for (JsonNode propertyNode : propertyNodes) {
                        PropertySpec property = parseProperty(siid, propertyNode);
                        propertyByIid.put(property.piid(), property);
                        properties.add(property);
                    }
                }

                List<ActionSpec> actions = new ArrayList<>();
                JsonNode actionNodes = serviceNode.path("actions");
                if (actionNodes.isArray()) {
                    for (JsonNode actionNode : actionNodes) {
                        actions.add(parseAction(siid, actionNode, propertyByIid));
                    }
                }
                services.add(new ServiceSpec(siid, serviceSlug, serviceName, serviceLabel, properties, actions));
            }
        }
        return new SpecModel(model, type, description, services);
    }

    public JsonNode toJson(SpecModel spec) {
        return objectMapper.valueToTree(spec);
    }

    public SpecModel parse(String json) {
        if (!StringUtils.hasText(json)) {
            return null;
        }
        try {
            return objectMapper.readValue(json, SpecModel.class);
        } catch (Exception e) {
            log.warn("parse xiaomi spec failed: {}", e.getMessage());
            return null;
        }
    }

    public Optional<PropertySpec> findProperty(SpecModel spec, int siid, int piid) {
        if (spec == null) {
            return Optional.empty();
        }
        for (ServiceSpec service : spec.services()) {
            if (service.siid() != siid) {
                continue;
            }
            for (PropertySpec property : service.properties()) {
                if (property.piid() == piid) {
                    return Optional.of(property);
                }
            }
        }
        return Optional.empty();
    }

    public Optional<ActionSpec> findAction(SpecModel spec, int siid, int aiid) {
        if (spec == null) {
            return Optional.empty();
        }
        for (ServiceSpec service : spec.services()) {
            if (service.siid() != siid) {
                continue;
            }
            for (ActionSpec action : service.actions()) {
                if (action.aiid() == aiid) {
                    return Optional.of(action);
                }
            }
        }
        return Optional.empty();
    }

    private PropertySpec parseProperty(int siid, JsonNode node) {
        int piid = node.path("iid").asInt();
        String type = node.path("type").asText("");
        String slug = slugFromType(type, "property");
        String name = node.path("description").asText("");
        String comment = node.path("comment").asText("");
        String label = labelFor(PROPERTY_LABELS, slug, name, comment);
        String format = node.path("format").asText("string");
        List<String> access = new ArrayList<>();
        JsonNode accessNode = node.path("access");
        if (accessNode.isArray()) {
            for (JsonNode item : accessNode) {
                access.add(item.asText());
            }
        }
        String unit = normalizeUnit(node.path("unit").asText(""));
        List<Double> range = parseRange(node.path("value-range"));
        List<ValueOption> valueList = parseValueList(node.path("value-list"));
        return new PropertySpec(siid, piid, slug, name, label, format, access, unit, range, valueList);
    }

    private ActionSpec parseAction(int siid, JsonNode node, Map<Integer, PropertySpec> propertyByIid) {
        int aiid = node.path("iid").asInt();
        String type = node.path("type").asText("");
        String slug = slugFromType(type, "action");
        String name = node.path("description").asText("");
        String comment = node.path("comment").asText("");
        String label = labelFor(ACTION_LABELS, slug, name, comment);
        List<ActionParamSpec> inputs = new ArrayList<>();
        JsonNode inNode = node.path("in");
        if (inNode.isArray()) {
            int index = 0;
            for (JsonNode paramNode : inNode) {
                index++;
                if (paramNode.isNumber()) {
                    int refIid = paramNode.asInt();
                    PropertySpec ref = propertyByIid.get(refIid);
                    if (ref != null) {
                        inputs.add(new ActionParamSpec(siid, ref.piid(), ref.slug(), ref.name(), ref.label(),
                                ref.format(), ref.access(), ref.unit(), ref.valueRange(), ref.valueList()));
                    } else {
                        inputs.add(new ActionParamSpec(siid, refIid, "", "param-" + index,
                                "参数 " + index, "string", List.of(), "", null, null));
                    }
                } else if (paramNode.isObject()) {
                    int refPiid = paramNode.path("piid").asInt(paramNode.path("iid").asInt(0));
                    PropertySpec ref = refPiid > 0 ? propertyByIid.get(refPiid) : null;
                    if (ref != null) {
                        inputs.add(new ActionParamSpec(siid, ref.piid(), ref.slug(), ref.name(), ref.label(),
                                ref.format(), ref.access(), ref.unit(), ref.valueRange(), ref.valueList()));
                    } else {
                        String format = paramNode.path("format").asText("string");
                        String desc = paramNode.path("description").asText("参数 " + index);
                        String paramLabel = paramNode.path("comment").asText(desc);
                        inputs.add(new ActionParamSpec(siid, refPiid, "", desc, paramLabel, format,
                                List.of(), normalizeUnit(paramNode.path("unit").asText("")),
                                parseRange(paramNode.path("value-range")),
                                parseValueList(paramNode.path("value-list"))));
                    }
                }
            }
        }
        return new ActionSpec(siid, aiid, slug, name, label, inputs);
    }

    private List<Double> parseRange(JsonNode node) {
        if (!node.isArray() || node.isEmpty()) {
            return null;
        }
        List<Double> values = new ArrayList<>();
        for (JsonNode item : node) {
            if (item.isNumber()) {
                values.add(item.asDouble());
            }
        }
        return values.isEmpty() ? null : values;
    }

    private List<ValueOption> parseValueList(JsonNode node) {
        if (!node.isArray() || node.isEmpty()) {
            return null;
        }
        List<ValueOption> options = new ArrayList<>();
        for (JsonNode item : node) {
            if (!item.isObject()) {
                continue;
            }
            Object value;
            JsonNode valueNode = item.path("value");
            if (valueNode.isBoolean()) {
                value = valueNode.asBoolean();
            } else if (valueNode.isIntegralNumber()) {
                value = valueNode.asLong();
            } else if (valueNode.isFloatingPointNumber()) {
                value = valueNode.asDouble();
            } else {
                value = valueNode.asText();
            }
            String description = item.path("description").asText("");
            String comment = item.path("comment").asText("");
            String label = StringUtils.hasText(comment) ? comment.trim()
                    : ENUM_LABELS.getOrDefault(description, description);
            if (!StringUtils.hasText(label)) {
                label = String.valueOf(value);
            }
            options.add(new ValueOption(value, description, label));
        }
        return options.isEmpty() ? null : options;
    }

    private String normalizeUnit(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "none", "null" -> "";
            case "celsius" -> "°C";
            case "percentage" -> "%";
            case "watt" -> "W";
            case "kwh" -> "kWh";
            case "minutes" -> "分钟";
            case "hours" -> "小时";
            case "seconds" -> "秒";
            default -> raw.trim();
        };
    }

    private String labelFor(Map<String, String> labels, String slug, String description, String comment) {
        if (StringUtils.hasText(comment)) {
            return comment.trim();
        }
        if (StringUtils.hasText(slug) && labels.containsKey(slug)) {
            return labels.get(slug);
        }
        return StringUtils.hasText(description) ? description : slug;
    }

    private String slugFromType(String type, String kind) {
        if (!StringUtils.hasText(type)) {
            return "";
        }
        String[] parts = type.split(":");
        for (int i = 0; i < parts.length - 1; i++) {
            if (kind.equals(parts[i])) {
                return parts[i + 1];
            }
        }
        return "";
    }

    private Map<String, String> modelTypes() {
        long now = System.currentTimeMillis();
        if (!modelToType.isEmpty() && now - modelCacheAt < CACHE_TTL_MS) {
            return modelToType;
        }
        synchronized (this) {
            now = System.currentTimeMillis();
            if (!modelToType.isEmpty() && now - modelCacheAt < CACHE_TTL_MS) {
                return modelToType;
            }
            JsonNode root = getJson(INSTANCES_URL);
            JsonNode instances = root.path("instances");
            Map<String, JsonNode> best = new LinkedHashMap<>();
            if (instances.isArray()) {
                for (JsonNode instance : instances) {
                    String model = instance.path("model").asText("");
                    if (!StringUtils.hasText(model)) {
                        continue;
                    }
                    JsonNode existing = best.get(model);
                    if (existing == null || compareVersion(instance, existing) > 0) {
                        best.put(model, instance);
                    }
                }
            }
            Map<String, String> resolved = new HashMap<>();
            best.forEach((model, instance) -> resolved.put(model, instance.path("type").asText("")));
            modelToType = Map.copyOf(resolved);
            modelCacheAt = System.currentTimeMillis();
            log.info("loaded MIoT-Spec models: {}", modelToType.size());
            return modelToType;
        }
    }

    private int compareVersion(JsonNode left, JsonNode right) {
        int versionCompare = Integer.compare(left.path("version").asInt(), right.path("version").asInt());
        if (versionCompare != 0) {
            return versionCompare;
        }
        return Long.compare(left.path("ts").asLong(), right.path("ts").asLong());
    }

    private JsonNode getJson(String url) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "home-core/0.1.0")
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new BizException(502, "MIoT-Spec 服务返回 HTTP " + response.statusCode());
            }
            return objectMapper.readTree(response.body());
        } catch (BizException e) {
            throw e;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new BizException(502, "拉取 MIoT-Spec 被中断");
        } catch (Exception e) {
            throw new BizException(502, "拉取 MIoT-Spec 失败：" + e.getMessage());
        }
    }

    public record SpecModel(String model, String specType, String description, List<ServiceSpec> services) {
    }

    public record ServiceSpec(int siid, String slug, String name, String label,
                              List<PropertySpec> properties, List<ActionSpec> actions) {
    }

    public record PropertySpec(int siid, int piid, String slug, String name, String label, String format,
                               List<String> access, String unit, List<Double> valueRange,
                               List<ValueOption> valueList) {
    }

    public record ActionSpec(int siid, int aiid, String slug, String name, String label,
                             List<ActionParamSpec> inputs) {
    }

    public record ActionParamSpec(int siid, int piid, String slug, String name, String label, String format,
                                  List<String> access, String unit, List<Double> valueRange,
                                  List<ValueOption> valueList) {
    }

    public record ValueOption(Object value, String description, String label) {
    }
}
