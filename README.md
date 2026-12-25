# home-core

自托管智能家居与摄像头管理平台：管理 MQTT 设备、米家（MIoT）设备、场景联动与 RTSP 摄像头实时查看。
与 [frp-admin](../frp-admin) 同款技术栈与 Material 3 视觉风格。**仅设计为内网 / VPN 访问，请勿直接暴露到公网。**

- 技术栈：Spring Boot 3.4.1（Java 17）+ MyBatis-Plus + SQLite（WAL）+ Sa-Token + Paho MQTT；Vue 3 + TypeScript + Vite + Element Plus + Pinia。
- 设计文档：[docs/design.md](docs/design.md)

> **部署位置建议**：`home-core`、Mosquitto、go2rtc 放在家庭内网的一台常开主机上（鱼缸 miIO、摄像头 RTSP、MQTT 设备都在局域网，延迟最低且断外网仍可用）；云服务器只保留 frp-admin 与 WireGuard/Tailscale 入口，用于远程访问。

## 已实现功能

- **认证与权限**：账号密码登录（防爆破锁定）、`ADMIN` / `USER` 角色、修改密码、个人中心。
- **房间与设备**：房间管理；MQTT 设备 CRUD；按房间/分类/关键词筛选；设备在线状态；JSON 指令下发（`{prefix}/{identifier}/set`）；状态订阅（`.../state`）与超时离线判定。
- **场景**：多设备动作组合、逐动作执行结果、审计。
- **摄像头**：RTSP 配置（凭据 AES-GCM 加密）、内网/私有地址 SSRF 校验、手动 + 定时 TCP 可达性探测、go2rtc YAML 导出（`cam-{id}` 流）、内嵌 `stream.html` 实时画面。
- **米家设备（MIoT）**：通过局域网 miIO UDP（54321）直连，不经过米家云；token AES-GCM 加密保存；自动识别型号并拉取 MIoT-Spec 缓存；属性读写、动作执行、原始调试台、定时轮询；支持小米鱼缸、智能插座等 MIoT 设备；支持 token 批量导入、后台局域网自动发现与自动添加/更新 IP。
- **系统设置**：MQTT Broker / 用户名 / 密码（加密 + 掩码）/ 主题前缀；go2rtc 访问地址；保存后自动重连 MQTT。
- **审计**：登录、设备控制、配置变更、媒体配置导出等全量记录，仅管理员可查。
- **仪表盘**：设备/摄像头在线统计、MQTT 与媒体网关状态、设备速览控制、快捷场景、最近操作。
- **部署与安全**：后端默认仅监听 `127.0.0.1`；提供 Nginx（平台 + go2rtc）、systemd（含加固）、Mosquitto / ACL、go2rtc 示例配置。

## 目录结构

```
home-core/
├── backend/                 Spring Boot 单体后端
├── frontend/                Vue3 + Vite 前端
├── deploy/                  Nginx / systemd / Mosquitto / go2rtc 示例
│   ├── env.example
│   ├── home-core.service
│   ├── nginx-home-core.conf
│   ├── nginx-go2rtc.conf
│   ├── mosquitto.conf.example
│   ├── mosquitto-aclfile.example
│   └── go2rtc.yaml.example
├── docs/design.md           架构、模块划分、安全设计与路线图
└── README.md
```

## 本地开发

前置：JDK 17、Maven 3.9+、Node.js 20+。

```bash
# 1) 后端（默认监听 127.0.0.1:8080，数据库 ./data/home-core.db）
cd backend
mvn spring-boot:run

# 2) 前端（http://localhost:5173，/api 代理到 127.0.0.1:8080）
cd frontend
npm install
npm run dev
# 后端换了端口时：VITE_API_TARGET=http://127.0.0.1:8090 npm run dev
```

首次启动会创建管理员 `admin / admin123`（`APP_ADMIN_PASSWORD` 可覆盖），登录后请立即在「个人中心」修改密码。

环境变量（后端，见 `backend/src/main/resources/application.yml`）：

| 变量 | 默认 | 说明 |
| --- | --- | --- |
| `SERVER_ADDRESS` | `127.0.0.1` | 监听地址 |
| `SERVER_PORT` | `8080` | 监听端口 |
| `APP_DB_PATH` | `./data/home-core.db` | SQLite 文件路径 |
| `APP_SECRET_KEY` | 仅开发默认值 | AES-GCM 主密钥，生产必须 `openssl rand -base64 32` |
| `APP_ADMIN_PASSWORD` | `admin123` | 首次启动管理员密码 |
| `MQTT_OFFLINE_AFTER_SECONDS` | `300` | 设备超时判定离线秒数 |
| `MQTT_RECONNECT_INTERVAL_MS` | `30000` | MQTT 重连检查间隔 |
| `CAMERA_CHECK_INTERVAL_MS` | `60000` | 摄像头定时探测间隔 |
| `CAMERA_CONNECT_TIMEOUT_MS` | `2000` | 摄像头 TCP 探测超时 |
| `XIAOMI_TIMEOUT_MS` | `2500` | miIO UDP 单次请求超时 |
| `XIAOMI_POLL_TICK_MS` | `5000` | 米家设备轮询调度检查间隔 |
| `XIAOMI_DISCOVERY_ENABLED` | `true` | 是否开启后台局域网自动发现 |
| `XIAOMI_DISCOVERY_INTERVAL_MS` | `60000` | 局域网自动发现间隔 |
| `XIAOMI_DISCOVERY_TIMEOUT_MS` | `1500` | 单次广播发现等待响应时间 |

## 构建

```bash
cd backend && mvn -DskipTests package       # backend/target/home-core-0.1.0.jar
cd frontend && npm ci && npm run build      # frontend/dist/
```

## 生产部署（VPN / 内网单机）

> 建议部署在家庭内网主机：`home-core`、Mosquitto、go2rtc 同机；云服务器只做 VPN / frp 入口。鱼缸等米家设备必须与 `home-core` 处于可直连的同一局域网 / VPN 网段。

以下示例目录为 `/opt/home-core`，域名 `home.turtlewiki.com`，媒体域名 `media.turtlewiki.com`，请按实际修改。

### 1. 准备系统与目录

```bash
sudo useradd --system --home-dir /opt/home-core --shell /usr/sbin/nologin homecore
sudo mkdir -p /opt/home-core/{config,data,dist} /opt/go2rtc
sudo cp backend/target/home-core-0.1.0.jar /opt/home-core/app.jar
sudo cp -r frontend/dist/. /opt/home-core/dist/
sudo chown -R homecore:homecore /opt/home-core
sudo chmod 750 /opt/home-core /opt/home-core/config /opt/home-core/data
```

### 2. 环境变量

```bash
sudo cp deploy/env.example /opt/home-core/config/env
sudo nano /opt/home-core/config/env   # 必须替换 APP_SECRET_KEY、APP_ADMIN_PASSWORD
sudo chown root:homecore /opt/home-core/config/env
sudo chmod 640 /opt/home-core/config/env
openssl rand -base64 32               # 生成 APP_SECRET_KEY
```

### 3. systemd

```bash
sudo cp deploy/home-core.service /etc/systemd/system/home-core.service
sudo systemctl daemon-reload
sudo systemctl enable --now home-core
sudo systemctl status home-core
curl -s http://127.0.0.1:8080/api/health
```

服务默认 `-Xmx256m`，只允许写 `/opt/home-core/data`，并开启 `NoNewPrivileges`、`ProtectSystem=strict` 等加固项。

### 4. Nginx（平台）

```bash
sudo cp deploy/nginx-home-core.conf /etc/nginx/conf.d/home-core.conf
# 修改 server_name、证书路径、allow 网段（仅 VPN/内网），以及 CSP frame-src 里的媒体源
sudo nginx -t && sudo systemctl reload nginx
```

- 静态文件根目录 `/opt/home-core/dist`，`/api/` 反代到 `http://127.0.0.1:8080`。
- 不要对公网开放 80/443；公网入口只保留 VPN。
- 准备证书（自签或内网 CA 均可，需被客户端信任）：
  ```bash
  sudo mkdir -p /etc/nginx/certs
  sudo openssl req -x509 -nodes -days 3650 -newkey rsa:2048 \
    -keyout /etc/nginx/certs/home.turtlewiki.com.key \
    -out /etc/nginx/certs/home.turtlewiki.com.pem \
    -subj "/CN=home.turtlewiki.com" \
    -addext "subjectAltName=DNS:home.turtlewiki.com,DNS:media.turtlewiki.com"
  sudo chmod 600 /etc/nginx/certs/home.turtlewiki.com.key
  ```

### 5. Mosquitto（设备接入）

```bash
sudo cp deploy/mosquitto.conf.example /etc/mosquitto/conf.d/home-core.conf
sudo cp deploy/mosquitto-aclfile.example /etc/mosquitto/aclfile
sudo mosquitto_passwd -c /etc/mosquitto/passwd home-core
# 按需继续为每个设备创建账号，或把监听地址改为 VPN / 内网地址
sudo systemctl restart mosquitto
```

设备接入方式二选一：经 VPN 连接中枢的 VPN 地址；或设备在独立 IoT VLAN，由防火墙只允许 IoT 网段访问中枢 1883。随后在平台「系统设置」启用 MQTT，Broker 填 `tcp://127.0.0.1:1883`（或实际监听地址），填写用户名与密码。

### 6. go2rtc（摄像头实时查看）

```bash
sudo cp deploy/go2rtc.yaml.example /opt/go2rtc/go2rtc.yaml
# 按实际修改 webrtc.candidates 为浏览器可达的中枢内网/VPN 地址
sudo chmod 700 /opt/go2rtc && sudo chmod 600 /opt/go2rtc/go2rtc.yaml
go2rtc -config /opt/go2rtc/go2rtc.yaml
```

1. 在平台「摄像头」添加 RTSP 摄像头（仅接受内网/私有 IP，凭据加密保存）。
2. 点击「媒体配置」复制/下载 YAML，把 `streams` 段写入 `/opt/go2rtc/go2rtc.yaml` 并重启 go2rtc。
3. 用 `deploy/nginx-go2rtc.conf` 将 go2rtc 反代为 `https://media.turtlewiki.com`（防火墙仅放行 VPN/内网），或仅在内网直接使用 `http://<中枢内网IP>:1984`。
4. 在平台「系统设置 → 媒体网关」启用并填写浏览器可访问的地址，例如 `https://media.turtlewiki.com`。
5. 回到「摄像头」点击「查看画面」。

注意：

- 平台通过 HTTPS 访问时，媒体地址也必须是 HTTPS，否则浏览器会拦截混合内容。
- WebRTC 媒体端口 8555 不经过 Nginx，由 `webrtc.listen` + `webrtc.candidates` 直接连通，只对 VPN/内网放行。
- 摄像头导出配置包含明文 RTSP 凭据，只存放在 go2rtc 私有目录（600）。

### 7. 防火墙 / VPN 建议

- 云安全组与本机防火墙默认拒绝入站；只放行 VPN 端口（如 WireGuard UDP 51820）、内网必要的 443、8555 等。
- 不开放：后端 8080、MQTT 1883、go2rtc 1984 到公网。
- 摄像头与 IoT 设备放独立 VLAN，只允许访问中枢；禁止它们访问个人电脑/办公网。
- 通过 WireGuard / Tailscale 连接后再访问 `https://home.turtlewiki.com`。

### 8. 备份

SQLite 使用 WAL 模式，备份建议用 SQLite 在线备份，而不是直接拷贝主文件：

```bash
sqlite3 /opt/home-core/data/home-core.db ".backup '/opt/home-core/data/backup-$(date +%F).db'"
```

同时妥善保管 `config/env`（含 `APP_SECRET_KEY`，丢失后加密凭据无法解密）。

## 使用说明

### 设备约定

- 状态上报主题：`{prefix}/{identifier}/state`，payload 为 JSON 对象，例如 `{"power":"on","brightness":80}`。
- 指令主题：`{prefix}/{identifier}/set`，payload 为平台下发的 JSON 对象。
- 设备标识 `identifier` 只允许字母、数字、`/`、`_`、`-`，在设备配置里填写；主题前缀在「系统设置」中配置（默认 `home`）。
- 状态超过 `MQTT_OFFLINE_AFTER_SECONDS` 未上报会被标记离线；MQTT 未连接时下发指令会返回 503。

### 场景

管理员在「场景」中把多个设备指令组合起来（最多 20 个动作），任意登录用户可点击执行；结果会逐个动作显示成功/失败原因。

### 米家设备（MIoT）

**推荐流程：导入一次 token + 自动发现**

1. 准备：设备连接 2.4G WiFi，与 `home-core` 主机在同一局域网 / VLAN 路由可达；路由器给设备固定 IP；米家 App 中如有「局域网控制 / 局域网通信协议」开关请打开。
2. 获取 token：用 `Xiaomi-cloud-tokens-extractor` 登录一次小米账号，例如 `python token_extractor.py -o tokens.json`（也可用 `python-miio`）；导出的 JSON 或控制台文本包含 `NAME / ID / IP / TOKEN / MODEL`。
3. 在「米家设备」页点「导入设备」，粘贴导出内容（支持 token-extractor 的 JSON 文件内容、控制台文本块或 JSONL）：
   - 平台按设备 ID 把 token 加密存入 `xiaomi_credential`；
   - 带有效内网 IP 的设备会立即创建；
   - 没有 IP 的设备只保存 token，等待局域网发现。
4. 后台每 60 秒（`XIAOMI_DISCOVERY_INTERVAL_MS`）发 UDP 54321 广播发现局域网设备：
   - 用设备 ID（did）匹配 token 库，自动添加新设备、更新已有设备 IP / token；
   - 未知设备（token 库没有）会在手动「扫描局域网」结果中显示为「未知 token」，导入 token 后自动添加；
   - 少数设备 hello 响应携带 token 时会先验证再自动入库。
5. 设备自动添加后首次刷新会通过 `miIO.info` 识别型号并拉取 MIoT-Spec（需要服务器能访问 `miot-spec.org`，之后缓存在本地 SQLite）。

**手动添加（备用）**

也可以点「添加设备」直接填 IP + token；之后点「刷新数据」自动识别型号并生成属性表。

**调试**

点击设备「调试」：

- **属性调试**：查看当前属性值，按 Spec 自动渲染开关 / 下拉 / 数字输入 / 文本并写入；只读属性标为只读。
- **动作**：如鱼缸「喂食（1–3 份）」「切换灯光模式」「重置滤芯」、插座「开关状态切换」等。
- **原始调试（仅管理员）**：直接发送 `get_properties` / `set_properties` / `action` / `miIO.info` 等 miIO JSON 请求并查看原始响应。

说明：

- 小米鱼缸常见型号（如 `xiaomi.fishbowl.m200`、`hfjh.fishbowl.m100`）和常见智能插座（如 `cuco.plug.cp1m`、`chuangmi.plug.v3`）已在 MIoT-Spec 中收录；不同型号的属性和动作自动适配，不需要为每个设备写模块。
- 当前为纯 Java 实现的本地 miIO 客户端，不引入 Python 服务或 Home Assistant，符合单体与 2C2G 约束。
- 少数新固件可能限制本地控制或仅支持云端；若刷新超时且 token/IP 均正确，优先检查局域网控制开关与设备固件。
- 局域网发现依赖设备响应 UDP 广播；如果路由器开启 AP 隔离或设备在另一网段，可能无法自动发现，可手动填 IP 或检查 VLAN 互通。

## 安全清单

- [ ] `APP_SECRET_KEY` 已覆盖为随机 32 字节 Base64，未提交到仓库；`config/env` 权限 640/600。
- [ ] 初始管理员密码已修改；按需为家人创建 `USER` 账号。
- [ ] 仅 VPN / 内网可访问 Nginx；后端 8080、MQTT 1883、go2rtc 1984/8555、miIO UDP 54321 未暴露公网。
- [ ] Mosquitto 已关闭匿名并配置 ACL；设备账号最小权限。
- [ ] 摄像头在独立 VLAN，RTSP 凭据已加密存储，默认密码已改。
- [ ] 米家设备 token 仅在 Web 表单 / 导入内容中填写，AES-GCM 加密存储；原始调试仅管理员可用并写审计。
- [ ] 局域网自动发现仅接受内网/私有地址的响应；miIO UDP 54321 不对公网开放。
- [ ] Nginx 配置了 TLS、HSTS、CSP（`frame-src` 仅媒体源）与来源网段限制。
- [ ] 定期备份 SQLite 与 `APP_SECRET_KEY`；关注依赖安全更新。

## 已知限制（首版）

- 摄像头实时画面依赖 go2rtc 内置 `stream.html`，平台不做流级鉴权；安全边界依赖 VPN / 内网，需进一步加强时在 Nginx 层加鉴权或限制来源。
- 米家设备走本地 miIO，要求 `home-core` 主机与设备同局域网 / 可路由；如果部署在云服务器则无法直连，需要家庭边缘代理（暂未实现）。首次拉取 MIoT-Spec 需要外网访问 `miot-spec.org`，失败时无法自动生成属性表，但已有缓存和原始调试仍可用。
- 米家自动发现需要先有 token 来源（导入 token 导出内容）；新款设备本地 hello 不会返回 token，纯“连上网就自动控制”在没有小米账号绑定（方案 B）的情况下无法实现。局域网广播也可能被 AP 隔离 / 多网段阻断。
- 米家设备目前独立在「米家设备」页调试与轮询，尚未接入现有场景动作与仪表盘统一设备列表（P1）。
- 首版不支持自动化规则、定时任务、录像回放、云台控制、ONVIF 发现、WebSocket 实时推送，详见 [docs/design.md](docs/design.md) 的演进路线。
- 摄像头 TCP 可达性只代表端口可连接，不代表视频流正常。
- 登录失败计数在内存中，重启后清零。
