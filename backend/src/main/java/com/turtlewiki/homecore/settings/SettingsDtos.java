package com.turtlewiki.homecore.settings;

public final class SettingsDtos {

    private SettingsDtos() {
    }

    public record MqttView(
            boolean enabled,
            String brokerUrl,
            String username,
            boolean hasPassword,
            String passwordMasked,
            String topicPrefix) {
    }

    public record MediaView(boolean enabled, String publicUrl) {
    }

    public record Response(MqttView mqtt, MediaView media) {
    }

    public record UpdateRequest(
            Boolean mqttEnabled,
            String mqttBrokerUrl,
            String mqttUsername,
            String mqttPassword,
            Boolean clearMqttPassword,
            String mqttTopicPrefix,
            Boolean mediaEnabled,
            String mediaPublicUrl) {
    }
}
