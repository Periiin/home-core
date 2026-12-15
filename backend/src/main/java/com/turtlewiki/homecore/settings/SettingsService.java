package com.turtlewiki.homecore.settings;

import com.turtlewiki.homecore.common.BizException;
import com.turtlewiki.homecore.crypto.CryptoService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class SettingsService {

    public static final String MQTT_ENABLED = "mqtt_enabled";
    public static final String MQTT_BROKER_URL = "mqtt_broker_url";
    public static final String MQTT_USERNAME = "mqtt_username";
    public static final String MQTT_PASSWORD_ENC = "mqtt_password_enc";
    public static final String MQTT_TOPIC_PREFIX = "mqtt_topic_prefix";
    public static final String MEDIA_ENABLED = "media_enabled";
    public static final String MEDIA_PUBLIC_URL = "media_public_url";

    private static final String ENC_PREFIX = "enc:";
    private static final String DEFAULT_BROKER = "tcp://127.0.0.1:1883";
    private static final String DEFAULT_PREFIX = "home";
    private static final Set<String> ALLOWED_KEYS = Set.of(
            MQTT_ENABLED, MQTT_BROKER_URL, MQTT_USERNAME, MQTT_TOPIC_PREFIX,
            MEDIA_ENABLED, MEDIA_PUBLIC_URL);

    private final SysConfigMapper configMapper;
    private final CryptoService cryptoService;

    public void ensureDefaults() {
        putIfAbsent(MQTT_ENABLED, "false");
        putIfAbsent(MQTT_BROKER_URL, DEFAULT_BROKER);
        putIfAbsent(MQTT_USERNAME, "");
        putIfAbsent(MQTT_TOPIC_PREFIX, DEFAULT_PREFIX);
        putIfAbsent(MEDIA_ENABLED, "false");
        putIfAbsent(MEDIA_PUBLIC_URL, "");
    }

    public String get(String key, String defaultValue) {
        SysConfig config = configMapper.selectById(key);
        return config == null || config.getValue() == null ? defaultValue : config.getValue();
    }

    public boolean getBoolean(String key, boolean defaultValue) {
        String value = get(key, String.valueOf(defaultValue));
        return "true".equalsIgnoreCase(value) || "1".equals(value.trim());
    }

    public void update(Map<String, String> values) {
        if (values == null) {
            return;
        }
        values.forEach((key, value) -> {
            if (!ALLOWED_KEYS.contains(key)) {
                throw new BizException("不支持的配置项：" + key);
            }
            upsert(key, value == null ? "" : value.trim());
        });
    }

    public String getMqttPassword() {
        String raw = get(MQTT_PASSWORD_ENC, "");
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        if (!raw.startsWith(ENC_PREFIX)) {
            return raw;
        }
        try {
            return cryptoService.decrypt(raw.substring(ENC_PREFIX.length()));
        } catch (Exception e) {
            return "";
        }
    }

    public void setMqttPassword(String plain) {
        upsert(MQTT_PASSWORD_ENC, ENC_PREFIX + cryptoService.encrypt(plain));
    }

    public void clearMqttPassword() {
        upsert(MQTT_PASSWORD_ENC, "");
    }

    public MqttConfig mqttConfig() {
        return new MqttConfig(
                getBoolean(MQTT_ENABLED, false),
                get(MQTT_BROKER_URL, DEFAULT_BROKER),
                get(MQTT_USERNAME, ""),
                getMqttPassword(),
                get(MQTT_TOPIC_PREFIX, DEFAULT_PREFIX));
    }

    public MediaConfig mediaConfig() {
        return new MediaConfig(
                getBoolean(MEDIA_ENABLED, false),
                get(MEDIA_PUBLIC_URL, ""));
    }

    private void putIfAbsent(String key, String value) {
        if (configMapper.selectById(key) == null) {
            upsert(key, value);
        }
    }

    private void upsert(String key, String value) {
        SysConfig existing = configMapper.selectById(key);
        if (existing == null) {
            SysConfig config = new SysConfig();
            config.setKey(key);
            config.setValue(value);
            configMapper.insert(config);
        } else {
            existing.setValue(value);
            configMapper.updateById(existing);
        }
    }

    public record MqttConfig(boolean enabled, String brokerUrl, String username,
                             String password, String topicPrefix) {
    }

    public record MediaConfig(boolean enabled, String publicUrl) {
    }
}
