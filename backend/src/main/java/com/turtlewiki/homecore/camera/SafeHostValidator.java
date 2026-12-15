package com.turtlewiki.homecore.camera;

import com.turtlewiki.homecore.common.BizException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 摄像头主机校验：只允许内网/私有地址，避免通过 RTSP 探测把服务端当作 SSRF 跳板。
 * 允许范围：10/8、172.16/12、192.168/16、100.64/10（Tailscale 等 CGNAT）、IPv6 ULA fc00::/7。
 */
@Component
public class SafeHostValidator {

    private static final Pattern IPV4_LITERAL = Pattern.compile("^\\d{1,3}(\\.\\d{1,3}){3}$");
    private static final Pattern IPV6_CHARS = Pattern.compile("^[0-9A-Fa-f:.]+$");
    private static final Pattern HOSTNAME = Pattern.compile(
            "^(?=.{1,253}$)([A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)"
                    + "(\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)*$");

    public String validateHost(String rawHost) {
        String host = rawHost == null ? "" : rawHost.trim();
        if (!StringUtils.hasText(host)) {
            throw new BizException(400, "摄像头主机不能为空");
        }
        if (containsWhitespaceOrControl(host) || host.contains("/") || host.contains("@")
                || host.contains("://") || host.contains("#") || host.contains("?")) {
            throw new BizException(400, "摄像头主机只能填写 IP 或主机名，不能包含协议、路径或端口");
        }
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        if (IPV4_LITERAL.matcher(host).matches()) {
            String[] parts = host.split("\\.");
            for (String part : parts) {
                if (part.length() > 1 && part.startsWith("0")) {
                    throw new BizException(400, "摄像头主机 IP 格式不正确");
                }
                int octet = Integer.parseInt(part);
                if (octet < 0 || octet > 255) {
                    throw new BizException(400, "摄像头主机 IP 格式不正确");
                }
            }
            return host;
        }
        if (host.contains(":")) {
            if (!IPV6_CHARS.matcher(host).matches()) {
                throw new BizException(400, "摄像头主机 IPv6 格式不正确");
            }
            try {
                InetAddress address = InetAddress.getByName(host);
                if (!(address instanceof java.net.Inet6Address)) {
                    throw new BizException(400, "摄像头主机 IPv6 格式不正确");
                }
            } catch (UnknownHostException e) {
                throw new BizException(400, "摄像头主机 IPv6 格式不正确");
            }
            return host.toLowerCase(Locale.ROOT);
        }
        if (!HOSTNAME.matcher(host).matches()) {
            throw new BizException(400, "摄像头主机只能填写内网 IP 或合法主机名");
        }
        return host.toLowerCase(Locale.ROOT);
    }

    public List<InetAddress> resolve(String rawHost) {
        String host = validateHost(rawHost);
        List<InetAddress> addresses = new ArrayList<>();
        if (IPV4_LITERAL.matcher(host).matches() || host.contains(":")) {
            try {
                addresses.add(InetAddress.getByName(host));
            } catch (UnknownHostException e) {
                throw new BizException(400, "摄像头主机地址不合法");
            }
        } else {
            try {
                for (InetAddress address : InetAddress.getAllByName(host)) {
                    addresses.add(address);
                }
            } catch (UnknownHostException e) {
                throw new BizException(400, "摄像头主机名无法解析：" + host);
            }
        }
        if (addresses.isEmpty()) {
            throw new BizException(400, "摄像头主机名无法解析：" + host);
        }
        for (InetAddress address : addresses) {
            if (!isAllowed(address)) {
                throw new BizException(400, "摄像头主机必须是内网/私有地址（10/8、172.16/12、192.168/16、100.64/10 或 IPv6 ULA）");
            }
        }
        return addresses;
    }

    private boolean isAllowed(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress()
                || address.isLinkLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            int first = bytes[0] & 0xff;
            int second = bytes[1] & 0xff;
            if (first == 10) {
                return true;
            }
            if (first == 172 && second >= 16 && second <= 31) {
                return true;
            }
            if (first == 192 && second == 168) {
                return true;
            }
            // 100.64.0.0/10，Tailscale 等组网地址
            return first == 100 && second >= 64 && second <= 127;
        }
        // IPv6 仅允许 ULA fc00::/7；IPv4-mapped 由上面的 IPv4 分支判断
        if (bytes.length == 16) {
            return (bytes[0] & 0xfe) == 0xfc;
        }
        return false;
    }

    private boolean containsWhitespaceOrControl(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isWhitespace(c) || Character.isISOControl(c)) {
                return true;
            }
        }
        return false;
    }
}
