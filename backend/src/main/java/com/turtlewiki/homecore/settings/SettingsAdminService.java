package com.turtlewiki.homecore.settings;

import com.turtlewiki.homecore.audit.AuditService;
import com.turtlewiki.homecore.common.BizException;
import com.turtlewiki.homecore.mqtt.MqttGateway;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class SettingsAdminService {

    private static final Set<String> MQTT_SCHEMES = Set.of("tcp", "ssl", "ws", "wss");
    private static final Pattern TOPIC_PREFIX = Pattern.compile("^[A-Za-z0-9/_-]{1,64}$");

    private final SettingsService settingsService;
    private final MqttGateway mqttGateway;
    private final AuditService auditService;

    public SettingsDtos.Response view() {
        SettingsService.MqttConfig mqtt = settingsService.mqttConfig();
        SettingsService.MediaConfig media = settingsService.mediaConfig();
        boolean hasPassword = StringUtils.hasText(mqtt.password());
        return new SettingsDtos.Response(
                new SettingsDtos.MqttView(
                        mqtt.enabled(),
                        mqtt.brokerUrl(),
                        mqtt.username(),
                        hasPassword,
                        hasPassword ? "********" : "",
                        mqtt.topicPrefix()),
                new SettingsDtos.MediaView(media.enabled(), media.publicUrl()));
    }

    public SettingsDtos.Response update(SettingsDtos.UpdateRequest request) {
        SettingsService.MqttConfig oldMqtt = settingsService.mqttConfig();
        SettingsService.MediaConfig oldMedia = settingsService.mediaConfig();

        boolean mqttEnabled = request.mqttEnabled() == null ? oldMqtt.enabled() : request.mqttEnabled();
        String brokerUrl = request.mqttBrokerUrl() == null
                ? oldMqtt.brokerUrl() : validateBrokerUrl(request.mqttBrokerUrl());
        String mqttUsername = request.mqttUsername() == null
                ? oldMqtt.username() : request.mqttUsername().trim();
        if (mqttUsername.length() > 64) {
            throw new BizException(400, "MQTT 用户名最长 64 位");
        }
        if (containsControl(mqttUsername)) {
            throw new BizException(400, "MQTT 用户名包含非法字符");
        }
        String topicPrefix = request.mqttTopicPrefix() == null
                ? oldMqtt.topicPrefix() : validateTopicPrefix(request.mqttTopicPrefix());

        boolean clearPassword = Boolean.TRUE.equals(request.clearMqttPassword());
        String newPassword = request.mqttPassword();
        if (clearPassword && StringUtils.hasText(newPassword)) {
            throw new BizException(400, "不能同时清空和设置 MQTT 密码");
        }
        if (newPassword != null && StringUtils.hasText(newPassword)) {
            if (newPassword.length() > 128) {
                throw new BizException(400, "MQTT 密码最长 128 位");
            }
            if (containsControl(newPassword)) {
                throw new BizException(400, "MQTT 密码包含非法字符");
            }
        }

        boolean mediaEnabled = request.mediaEnabled() == null ? oldMedia.enabled() : request.mediaEnabled();
        String mediaPublicUrl = request.mediaPublicUrl() == null
                ? oldMedia.publicUrl() : validateMediaUrl(request.mediaPublicUrl());
        if (mediaEnabled && !StringUtils.hasText(mediaPublicUrl)) {
            throw new BizException(400, "启用媒体网关时必须填写访问地址");
        }

        Map<String, String> values = new LinkedHashMap<>();
        values.put(SettingsService.MQTT_ENABLED, String.valueOf(mqttEnabled));
        values.put(SettingsService.MQTT_BROKER_URL, brokerUrl);
        values.put(SettingsService.MQTT_USERNAME, mqttUsername);
        values.put(SettingsService.MQTT_TOPIC_PREFIX, topicPrefix);
        values.put(SettingsService.MEDIA_ENABLED, String.valueOf(mediaEnabled));
        values.put(SettingsService.MEDIA_PUBLIC_URL, mediaPublicUrl);
        settingsService.update(values);

        boolean passwordChanged = false;
        if (clearPassword) {
            settingsService.clearMqttPassword();
            passwordChanged = StringUtils.hasText(oldMqtt.password());
        } else if (StringUtils.hasText(newPassword)) {
            settingsService.setMqttPassword(newPassword);
            passwordChanged = !Objects.equals(newPassword, oldMqtt.password());
        }

        boolean mqttChanged = mqttEnabled != oldMqtt.enabled()
                || !Objects.equals(brokerUrl, oldMqtt.brokerUrl())
                || !Objects.equals(mqttUsername, oldMqtt.username())
                || !Objects.equals(topicPrefix, oldMqtt.topicPrefix())
                || passwordChanged;

        List<String> changed = new ArrayList<>();
        if (mqttEnabled != oldMqtt.enabled()) {
            changed.add("mqttEnabled");
        }
        if (!Objects.equals(brokerUrl, oldMqtt.brokerUrl())) {
            changed.add("mqttBrokerUrl");
        }
        if (!Objects.equals(mqttUsername, oldMqtt.username())) {
            changed.add("mqttUsername");
        }
        if (!Objects.equals(topicPrefix, oldMqtt.topicPrefix())) {
            changed.add("mqttTopicPrefix");
        }
        if (passwordChanged) {
            changed.add("mqttPassword");
        }
        if (mediaEnabled != oldMedia.enabled()) {
            changed.add("mediaEnabled");
        }
        if (!Objects.equals(mediaPublicUrl, oldMedia.publicUrl())) {
            changed.add("mediaPublicUrl");
        }

        if (mqttChanged) {
            mqttGateway.reload();
        }
        auditService.log("SETTINGS_UPDATE", "SETTINGS", null, Map.of("changed", changed));
        return view();
    }

    private String validateBrokerUrl(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (!StringUtils.hasText(value)) {
            throw new BizException(400, "MQTT 地址不能为空");
        }
        if (value.length() > 255) {
            throw new BizException(400, "MQTT 地址过长");
        }
        URI uri;
        try {
            uri = new URI(value);
        } catch (Exception e) {
            throw new BizException(400, "MQTT 地址格式不正确");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!MQTT_SCHEMES.contains(scheme)) {
            throw new BizException(400, "MQTT 地址仅支持 tcp://、ssl://、ws://、wss://");
        }
        if (!StringUtils.hasText(uri.getHost())) {
            throw new BizException(400, "MQTT 地址缺少主机名");
        }
        if (uri.getPort() < 1 || uri.getPort() > 65535) {
            throw new BizException(400, "MQTT 地址需要合法端口，例如 tcp://127.0.0.1:1883");
        }
        if (uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new BizException(400, "MQTT 地址不能包含用户信息、查询参数或锚点");
        }
        if (!"ws".equals(scheme) && !"wss".equals(scheme)
                && StringUtils.hasText(uri.getRawPath()) && !"/".equals(uri.getRawPath())) {
            throw new BizException(400, "tcp/ssl 地址不能包含路径");
        }
        return value;
    }

    private String validateTopicPrefix(String raw) {
        String value = raw == null ? "" : raw.trim().replaceAll("^/+|/+$", "");
        if (!StringUtils.hasText(value)) {
            throw new BizException(400, "MQTT 主题前缀不能为空");
        }
        if (!TOPIC_PREFIX.matcher(value).matches() || value.contains("//")) {
            throw new BizException(400, "MQTT 主题前缀只能包含字母、数字、斜杠、下划线和短横线");
        }
        return value;
    }

    private String validateMediaUrl(String raw) {
        String value = raw == null ? "" : raw.trim();
        if (!StringUtils.hasText(value)) {
            return "";
        }
        if (value.length() > 255) {
            throw new BizException(400, "媒体网关访问地址过长");
        }
        URI uri;
        try {
            uri = new URI(value);
        } catch (Exception e) {
            throw new BizException(400, "媒体网关访问地址格式不正确");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new BizException(400, "媒体网关访问地址仅支持 http:// 或 https://");
        }
        if (!StringUtils.hasText(uri.getHost())) {
            throw new BizException(400, "媒体网关访问地址缺少主机名");
        }
        if (uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new BizException(400, "媒体网关访问地址不能包含用户信息、查询参数或锚点");
        }
        return value.replaceAll("/+$", "");
    }

    private boolean containsControl(String value) {
        if (value == null) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c == 0x7f) {
                return true;
            }
        }
        return false;
    }
}
