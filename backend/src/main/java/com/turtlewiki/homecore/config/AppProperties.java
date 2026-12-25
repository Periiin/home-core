package com.turtlewiki.homecore.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    /** AES-GCM 主密钥，Base64 编码的 32 字节。 */
    private String secretKey;

    /** 首次启动创建 admin 时使用的密码。 */
    private String adminInitPassword = "admin123";

    private Mqtt mqtt = new Mqtt();
    private Camera camera = new Camera();
    private Xiaomi xiaomi = new Xiaomi();

    @Data
    public static class Mqtt {
        /** 设备超过多久没有状态上报视为离线（秒）。 */
        private long offlineAfterSeconds = 300;
        /** MQTT 未连接时的重连检查间隔（毫秒）。 */
        private long reconnectIntervalMs = 30_000;
    }

    @Data
    public static class Camera {
        /** 摄像头 TCP 可达性探测间隔（毫秒）。 */
        private long checkIntervalMs = 60_000;
        /** TCP 探测超时（毫秒）。 */
        private int connectTimeoutMs = 2_000;
    }

    @Data
    public static class Xiaomi {
        /** miIO UDP 单次请求超时（毫秒）。 */
        private int timeoutMs = 2_500;
        /** 轮询调度检查间隔（毫秒）。 */
        private long pollTickMs = 5_000;
        /** 是否开启后台局域网自动发现。 */
        private boolean discoveryEnabled = true;
        /** 局域网自动发现间隔（毫秒）。 */
        private long discoveryIntervalMs = 60_000;
        /** 单次局域网广播发现等待响应时间（毫秒）。 */
        private long discoveryTimeoutMs = 1_500;
    }
}
