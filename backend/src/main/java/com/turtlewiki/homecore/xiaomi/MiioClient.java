package com.turtlewiki.homecore.xiaomi;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 纯 Java 实现的 miIO 局域网 UDP 协议客户端（端口 54321）。
 * 参考 python-miio 的协议实现：
 * - 包头 16 字节 + 校验/token 16 字节 + AES-CBC 加密 JSON（末尾 0x00，PKCS7 填充）
 * - key = MD5(token)，iv = MD5(key + token)
 * - 校验 = MD5(header + token + encryptedPayload)
 */
public class MiioClient {

    private static final int PORT = 54321;
    private static final byte[] HELLO = hex("21310020ffffffffffffffffffffffffffffffffffffffffffffffffffffffff");

    private final String host;
    private final byte[] token;
    private final byte[] key;
    private final byte[] iv;
    private final int timeoutMs;
    private final int maxRetries;
    private final ObjectMapper objectMapper;

    private int sequence = 1;
    private byte[] deviceId;
    private long deviceTs;

    public MiioClient(String host, String tokenHex, int timeoutMs, int maxRetries, ObjectMapper objectMapper) {
        this.host = host;
        this.token = parseToken(tokenHex);
        this.timeoutMs = timeoutMs;
        this.maxRetries = Math.max(0, maxRetries);
        this.objectMapper = objectMapper;
        try {
            MessageDigest md5 = MessageDigest.getInstance("MD5");
            this.key = md5.digest(this.token);
            md5.reset();
            md5.update(this.key);
            md5.update(this.token);
            this.iv = md5.digest();
        } catch (Exception e) {
            throw new IllegalStateException("初始化 miIO 加密参数失败", e);
        }
    }

    public JsonNode info() {
        return send("miIO.info", List.of());
    }

    public JsonNode getProperties(List<Map<String, Object>> properties) {
        return send("get_properties", properties);
    }

    public JsonNode setProperty(int siid, int piid, Object value) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("did", "set-" + siid + "-" + piid);
        item.put("siid", siid);
        item.put("piid", piid);
        item.put("value", value);
        return send("set_properties", List.of(item));
    }

    public JsonNode callAction(int siid, int aiid, List<Object> in) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("did", "call-" + siid + "-" + aiid);
        item.put("siid", siid);
        item.put("aiid", aiid);
        item.put("in", in == null ? List.of() : in);
        return send("action", item);
    }

    public JsonNode raw(String method, Object params) {
        return send(method, params == null ? List.of() : params);
    }

    public JsonNode send(String method, Object params) {
        MiioException last = null;
        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                if (deviceId == null) {
                    handshake();
                }
                return sendOnce(method, params);
            } catch (MiioException e) {
                last = e;
                if (!e.retryable || attempt >= maxRetries) {
                    throw e;
                }
                deviceId = null;
                sequence = nextSequence(sequence + 100);
                sleepQuietly(100);
            }
        }
        throw last == null ? new MiioException(false, "miIO 请求失败") : last;
    }

    public String deviceIdHex() {
        return deviceId == null ? null : toHex(deviceId);
    }

    private void handshake() {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(timeoutMs);
            InetAddress address = InetAddress.getByName(host);
            byte[] hello = HELLO.clone();
            socket.send(new DatagramPacket(hello, hello.length, address, PORT));
            byte[] buffer = new byte[1024];
            DatagramPacket response = new DatagramPacket(buffer, buffer.length);
            socket.receive(response);
            byte[] data = Arrays.copyOf(response.getData(), response.getLength());
            if (data.length < 32) {
                throw new MiioException(false, "设备握手响应过短");
            }
            int magic = readU16(data, 0);
            if (magic != 0x2131) {
                throw new MiioException(false, "设备握手响应格式不正确");
            }
            int totalLength = readU16(data, 2);
            if (totalLength < 32) {
                throw new MiioException(false, "设备握手响应长度不正确");
            }
            deviceId = Arrays.copyOfRange(data, 8, 12);
            deviceTs = readU32(data, 12);
        } catch (SocketTimeoutException e) {
            throw new MiioException(true, "设备无响应（请检查 IP、局域网连通性、token 或设备局域网控制开关）");
        } catch (IOException e) {
            throw new MiioException(true, "无法连接设备：" + e.getMessage());
        }
    }

    private JsonNode sendOnce(String method, Object params) {
        int requestId = nextSequence(sequence);
        sequence = requestId;
        try {
            ObjectNode request = objectMapper.createObjectNode();
            request.put("id", requestId);
            request.put("method", method);
            if (params == null) {
                request.set("params", objectMapper.createArrayNode());
            } else {
                request.set("params", objectMapper.valueToTree(params));
            }
            byte[] json = objectMapper.writeValueAsBytes(request);
            byte[] plain = new byte[json.length + 1];
            System.arraycopy(json, 0, plain, 0, json.length);
            plain[json.length] = 0;

            Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
            byte[] encrypted = cipher.doFinal(plain);

            byte[] header = new byte[16];
            writeU16(header, 0, 0x2131);
            writeU16(header, 2, 32 + encrypted.length);
            writeU32(header, 4, 0);
            System.arraycopy(deviceId, 0, header, 8, 4);
            writeU32(header, 12, (deviceTs + 1) & 0xffffffffL);

            byte[] checksum = md5(concat(header, token, encrypted));
            byte[] packet = concat(header, checksum, encrypted);

            byte[] responseBytes;
            try (DatagramSocket socket = new DatagramSocket()) {
                socket.setSoTimeout(timeoutMs);
                InetAddress address = InetAddress.getByName(host);
                socket.send(new DatagramPacket(packet, packet.length, address, PORT));
                byte[] buffer = new byte[8192];
                DatagramPacket response = new DatagramPacket(buffer, buffer.length);
                socket.receive(response);
                responseBytes = Arrays.copyOf(response.getData(), response.getLength());
            }

            if (responseBytes.length < 32) {
                throw new MiioException(false, "设备响应过短");
            }
            int magic = readU16(responseBytes, 0);
            if (magic != 0x2131) {
                throw new MiioException(false, "设备响应格式不正确");
            }
            int totalLength = readU16(responseBytes, 2);
            int actualLength = Math.min(responseBytes.length, totalLength >= 32 ? totalLength : responseBytes.length);
            byte[] responseHeader = Arrays.copyOfRange(responseBytes, 0, 16);
            byte[] responseChecksum = Arrays.copyOfRange(responseBytes, 16, 32);
            byte[] responseData = Arrays.copyOfRange(responseBytes, 32, actualLength);
            if (responseData.length == 0) {
                throw new MiioException(false, "设备返回了空响应");
            }
            byte[] expectedChecksum = md5(concat(responseHeader, token, responseData));
            if (!MessageDigest.isEqual(expectedChecksum, responseChecksum)) {
                throw new MiioException(false, "设备响应校验失败，token 可能不正确");
            }
            deviceTs = readU32(responseBytes, 12);

            byte[] decrypted;
            try {
                Cipher decryptCipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
                decryptCipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
                decrypted = decryptCipher.doFinal(responseData);
            } catch (Exception e) {
                throw new MiioException(false, "设备响应解密失败，token 可能不正确");
            }
            decrypted = trimTrailingZeros(decrypted);
            JsonNode payload;
            try {
                payload = objectMapper.readTree(new String(decrypted, StandardCharsets.UTF_8));
            } catch (Exception e) {
                throw new MiioException(false, "设备响应不是合法 JSON");
            }
            if (payload.has("error") && !payload.get("error").isNull()) {
                JsonNode error = payload.get("error");
                int code = error.path("code").asInt();
                String message = error.path("message").asText("");
                boolean retryable = code == -30001 || code == -9999;
                throw new MiioException(retryable,
                        "设备返回错误（code=" + code + (message.isBlank() ? "" : "，" + message) + "）");
            }
            if (payload.has("result")) {
                return payload.get("result");
            }
            return payload;
        } catch (MiioException e) {
            throw e;
        } catch (SocketTimeoutException e) {
            throw new MiioException(true, "设备无响应（请求超时，请检查 token、IP 与局域网控制开关）");
        } catch (IOException e) {
            throw new MiioException(true, "miIO 通信失败：" + e.getMessage());
        } catch (Exception e) {
            throw new MiioException(false, "miIO 请求构造失败：" + e.getMessage());
        }
    }

    private static int nextSequence(int value) {
        int next = value + 1;
        if (next >= 9999) {
            next = 1;
        }
        return next;
    }

    private static byte[] parseToken(String tokenHex) {
        if (tokenHex == null) {
            throw new IllegalArgumentException("token 不能为空");
        }
        String value = tokenHex.trim();
        if (!value.matches("^[0-9a-fA-F]{32}$")) {
            throw new IllegalArgumentException("token 必须是 32 位十六进制字符串");
        }
        return hex(value);
    }

    private static byte[] hex(String value) {
        int length = value.length();
        byte[] out = new byte[length / 2];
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

    private static byte[] md5(byte[] data) {
        try {
            return MessageDigest.getInstance("MD5").digest(data);
        } catch (Exception e) {
            throw new IllegalStateException("MD5 不可用", e);
        }
    }

    private static byte[] concat(byte[]... arrays) {
        int total = 0;
        for (byte[] array : arrays) {
            total += array.length;
        }
        byte[] out = new byte[total];
        int offset = 0;
        for (byte[] array : arrays) {
            System.arraycopy(array, 0, out, offset, array.length);
            offset += array.length;
        }
        return out;
    }

    private static byte[] trimTrailingZeros(byte[] data) {
        int end = data.length;
        while (end > 0 && data[end - 1] == 0) {
            end--;
        }
        return end == data.length ? data : Arrays.copyOf(data, end);
    }

    private static int readU16(byte[] data, int offset) {
        return ((data[offset] & 0xff) << 8) | (data[offset + 1] & 0xff);
    }

    private static long readU32(byte[] data, int offset) {
        return ((long) (data[offset] & 0xff) << 24)
                | ((long) (data[offset + 1] & 0xff) << 16)
                | ((long) (data[offset + 2] & 0xff) << 8)
                | (data[offset + 3] & 0xff);
    }

    private static void writeU16(byte[] data, int offset, int value) {
        data[offset] = (byte) ((value >> 8) & 0xff);
        data[offset + 1] = (byte) (value & 0xff);
    }

    private static void writeU32(byte[] data, int offset, long value) {
        data[offset] = (byte) ((value >> 24) & 0xff);
        data[offset + 1] = (byte) ((value >> 16) & 0xff);
        data[offset + 2] = (byte) ((value >> 8) & 0xff);
        data[offset + 3] = (byte) (value & 0xff);
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public static class MiioException extends RuntimeException {

        private final boolean retryable;

        public MiioException(boolean retryable, String message) {
            super(message);
            this.retryable = retryable;
        }

        public boolean isRetryable() {
            return retryable;
        }
    }
}
