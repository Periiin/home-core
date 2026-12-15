package com.turtlewiki.homecore.mqtt;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.turtlewiki.homecore.common.BizException;
import com.turtlewiki.homecore.config.AppProperties;
import com.turtlewiki.homecore.device.Device;
import com.turtlewiki.homecore.device.DeviceMapper;
import com.turtlewiki.homecore.settings.SettingsService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttActionListener;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.IMqttToken;
import org.eclipse.paho.client.mqttv3.MqttAsyncClient;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class MqttGateway {

    private final SettingsService settingsService;
    private final DeviceMapper deviceMapper;
    private final AppProperties properties;
    private final ObjectMapper objectMapper;

    private final Object lock = new Object();
    private volatile MqttAsyncClient client;
    private volatile boolean connected;
    private volatile String lastError;

    @PostConstruct
    public void init() {
        reload();
    }

    /**
     * 按当前配置重连。设置页保存后调用。
     */
    public void reload() {
        synchronized (lock) {
            closeClient();
            SettingsService.MqttConfig config = settingsService.mqttConfig();
            if (!config.enabled() || !StringUtils.hasText(config.brokerUrl())) {
                log.info("MQTT disabled");
                return;
            }
            connect(config);
        }
    }

    private void connect(SettingsService.MqttConfig config) {
        try {
            String clientId = "home-core-" + UUID.randomUUID().toString().substring(0, 8);
            MqttAsyncClient newClient = new MqttAsyncClient(
                    config.brokerUrl().trim(), clientId, new MemoryPersistence());
            newClient.setCallback(new CallbackHandler(config.topicPrefix()));
            MqttConnectOptions options = new MqttConnectOptions();
            options.setAutomaticReconnect(true);
            options.setCleanSession(true);
            options.setConnectionTimeout(5);
            options.setKeepAliveInterval(30);
            if (StringUtils.hasText(config.username())) {
                options.setUserName(config.username());
                options.setPassword(config.password() == null ? new char[0] : config.password().toCharArray());
            }
            client = newClient;
            newClient.connect(options, null, new IMqttActionListener() {
                @Override
                public void onSuccess(IMqttToken asyncActionToken) {
                    connected = true;
                    lastError = null;
                    log.info("MQTT connecting to {}", config.brokerUrl());
                }

                @Override
                public void onFailure(IMqttToken asyncActionToken, Throwable exception) {
                    connected = false;
                    lastError = exception == null ? "connect failed" : exception.getMessage();
                    log.warn("MQTT connect failed: {}", lastError);
                }
            });
        } catch (Exception e) {
            connected = false;
            lastError = e.getMessage();
            log.warn("MQTT client init failed: {}", e.getMessage());
        }
    }

    public boolean isConnected() {
        MqttAsyncClient current = client;
        return connected && current != null && current.isConnected();
    }

    public MqttStatus status() {
        SettingsService.MqttConfig config = settingsService.mqttConfig();
        return new MqttStatus(config.enabled(), isConnected(), config.brokerUrl(),
                config.topicPrefix(), lastError);
    }

    public void publishCommand(Device device, Map<String, Object> command) {
        MqttAsyncClient current = client;
        if (!isConnected() || current == null) {
            throw new BizException(503, "MQTT 未启用或未连接");
        }
        String prefix = cleanPrefix(settingsService.get(SettingsService.MQTT_TOPIC_PREFIX, "home"));
        try {
            String payload = objectMapper.writeValueAsString(command);
            MqttMessage message = new MqttMessage(payload.getBytes(StandardCharsets.UTF_8));
            message.setQos(1);
            message.setRetained(false);
            current.publish(prefix + "/" + device.getIdentifier() + "/set", message)
                    .waitForCompletion(3000);
        } catch (Exception e) {
            throw new BizException(503, "MQTT 发布失败：" + e.getMessage());
        }
    }

    /**
     * 定期重连 + 标记超时离线设备。
     */
    @Scheduled(fixedDelayString = "${app.mqtt.reconnect-interval-ms:30000}", initialDelayString = "15000")
    public void healthTick() {
        SettingsService.MqttConfig config = settingsService.mqttConfig();
        if (config.enabled() && !isConnected()) {
            reload();
        }
        long cutoff = System.currentTimeMillis() - properties.getMqtt().getOfflineAfterSeconds() * 1000L;
        deviceMapper.update(null, new LambdaUpdateWrapper<Device>()
                .eq(Device::getOnline, 1)
                .lt(Device::getLastSeenAt, cutoff)
                .set(Device::getOnline, 0)
                .set(Device::getUpdatedAt, System.currentTimeMillis()));
    }

    @PreDestroy
    public void shutdown() {
        synchronized (lock) {
            closeClient();
        }
    }

    private void closeClient() {
        MqttAsyncClient current = client;
        client = null;
        connected = false;
        if (current != null) {
            try {
                if (current.isConnected()) {
                    current.disconnect(500);
                }
            } catch (Exception ignored) {
                // ignore
            }
            try {
                current.close(true);
            } catch (Exception ignored) {
                // ignore
            }
        }
    }

    private String normalizeState(String payload) {
        if (!StringUtils.hasText(payload)) {
            return "{}";
        }
        try {
            JsonNode node = objectMapper.readTree(payload);
            if (node.isObject()) {
                return payload;
            }
            ObjectNode wrapper = objectMapper.createObjectNode();
            wrapper.set("value", node);
            return wrapper.toString();
        } catch (Exception e) {
            ObjectNode wrapper = objectMapper.createObjectNode();
            wrapper.put("raw", payload.length() > 2048 ? payload.substring(0, 2048) : payload);
            return wrapper.toString();
        }
    }

    private String cleanPrefix(String value) {
        String prefix = value == null ? "home" : value.trim();
        prefix = prefix.replaceAll("^/+|/+$", "");
        return prefix.isEmpty() ? "home" : prefix;
    }

    private class CallbackHandler implements MqttCallbackExtended {

        private final String topicPrefix;

        CallbackHandler(String topicPrefix) {
            this.topicPrefix = cleanPrefix(topicPrefix);
        }

        @Override
        public void connectComplete(boolean reconnect, String serverURI) {
            connected = true;
            lastError = null;
            try {
                MqttAsyncClient current = client;
                if (current != null) {
                    current.subscribe(topicPrefix + "/#", 1);
                    log.info("MQTT connected to {}, subscribed {}", serverURI, topicPrefix + "/#");
                }
            } catch (Exception e) {
                log.warn("MQTT subscribe failed: {}", e.getMessage());
            }
        }

        @Override
        public void connectionLost(Throwable cause) {
            connected = false;
            lastError = cause == null ? "connection lost" : cause.getMessage();
            log.warn("MQTT connection lost: {}", lastError);
        }

        @Override
        public void messageArrived(String topic, MqttMessage message) {
            try {
                String prefix = topicPrefix;
                if (!topic.startsWith(prefix + "/") || !topic.endsWith("/state")) {
                    return;
                }
                String identifier = topic.substring(prefix.length() + 1, topic.length() - "/state".length());
                if (identifier.isEmpty()) {
                    return;
                }
                Device device = deviceMapper.selectOne(new LambdaQueryWrapper<Device>()
                        .eq(Device::getIdentifier, identifier));
                if (device == null) {
                    return;
                }
                String payload = new String(message.getPayload(), StandardCharsets.UTF_8);
                if (payload.length() > 16_384) {
                    payload = payload.substring(0, 16_384);
                }
                long now = System.currentTimeMillis();
                deviceMapper.update(null, new LambdaUpdateWrapper<Device>()
                        .eq(Device::getId, device.getId())
                        .set(Device::getState, normalizeState(payload))
                        .set(Device::getOnline, 1)
                        .set(Device::getLastSeenAt, now)
                        .set(Device::getUpdatedAt, now));
            } catch (Exception e) {
                log.warn("handle MQTT message failed: {}", e.getMessage());
            }
        }

        @Override
        public void deliveryComplete(IMqttDeliveryToken token) {
            // no-op
        }
    }

    public record MqttStatus(boolean enabled, boolean connected, String brokerUrl,
                             String topicPrefix, String error) {
    }
}
