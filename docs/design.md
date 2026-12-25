# home-core 设计说明

> 面向个人 / 小团队的自托管智能家居管理平台，与 frp-admin 保持同一套技术栈与 Material 3 视觉风格。
> 部署形态：2C2G 单机、单体 Spring Boot + SQLite + Vue3；**只在内网 / VPN 中访问，不对公网暴露**。

## 1. 设计目标与原则

1. **安全优先**：默认假设外围不可信。后端只监听 `127.0.0.1`，由 Nginx 在 VPN / 内网侧提供 HTTPS；RBAC、全量审计、登录防爆破、凭据加密、摄像头地址 SSRF 防护全部内置。
2. **轻量单体**：一个 Spring Boot 进程 + 一个 SQLite 文件（WAL），无 Redis / MySQL / 消息队列依赖，2C2G 足够。
3. **前后端分离但同源部署**：Vue3 构建产物由 Nginx 托管，`/api/` 反代到本机后端，无跨域。
4. **控制面清晰**：设备侧只约定极简的 MQTT 主题；摄像头侧只约定 RTSP；媒体互通用 go2rtc 承担，平台不自己做转码/推流。
5. **先可用再演进**：首版聚焦「设备控制 + 场景 + 摄像头查看 + 用户/审计/设置」，自动化规则等放到 P1。

## 2. 技术栈

| 层 | 选型 |
| --- | --- |
| 后端 | Spring Boot 3.4.1、Java 17、MyBatis-Plus 3.5.9 + jsqlparser、SQLite（sqlite-jdbc，WAL） |
| 认证 / 加密 | Sa-Token 1.39.0（Bearer Token）、spring-security-crypto（BCrypt）、AES-256-GCM 自定义 `CryptoService` |
| 设备接入 | Eclipse Paho MQTT v3（`MqttAsyncClient`，自动重连、QoS 1 指令） |
| 媒体 | go2rtc（RTSP → 浏览器 WebRTC/MSE，`stream.html` 内嵌播放） |
| 前端 | Vue 3.5 + TypeScript + Vite 6 + Element Plus 2.9 + Pinia + Vue Router，自定义 Material 3 主题 |
| 部署 | Nginx（TLS + 静态 + 反代）、systemd、Mosquitto、go2rtc、VPN（WireGuard / Tailscale 等） |

## 3. 功能模块划分

### 3.1 后端（`com.turtlewiki.homecore`）

| 包 | 职责 | 关键接口 / 说明 |
| --- | --- | --- |
| `common` | 统一返回 `ApiResult`、分页、异常处理、客户端 IP、当前用户工具、健康检查 | `GlobalExceptionHandler` 将业务错误映射为对应 HTTP 状态 |
| `config` | 配置属性、Sa-Token 拦截器、SQLite 分页插件、字段自动填充、首启初始化 | 除 `/api/auth/login`、`/api/health` 外全部要求登录 |
| `crypto` | AES-256-GCM 加解密、掩码、随机 Token / 密码 | 密钥来自 `APP_SECRET_KEY`（Base64 32 字节） |
| `auth` | 登录 / 退出 / 当前用户 / 修改密码；登录失败锁定（5 次 / 15 分钟） | 修改密码后注销全部会话 |
| `user` | 用户 CRUD、角色 `ADMIN` / `USER`、禁用 / 重置密码 / 删除 | 至少保留一个启用的管理员；禁止删除或禁用自己 |
| `room` | 房间 CRUD；房间内仍有设备或摄像头时禁止删除 | |
| `device` | 设备 CRUD；状态 JSON 存储；指令校验并发布到 MQTT；乐观合并指令到 state | 普通用户可读/控，管理员可改配置 |
| `scene` | 场景 CRUD；顺序执行多个设备指令，逐动作返回成功/失败 | 普通用户可执行 |
| `camera` | 摄像头 CRUD；用户名/密码加密；RTSP 地址拼装；TCP 可达性探测（定时 + 手动）；go2rtc YAML 导出；播放地址 | 摄像头主机仅允许内网/私有地址；密码永不出参 |
| `xiaomi` | 米家 MIoT 设备接入：纯 Java miIO UDP 客户端、MIoT-Spec 拉取/解析/缓存、token 加密、属性读写、动作执行、原始调试、定时轮询、token 批量导入、局域网广播自动发现与自动添加/更新 | 主机仅允许内网/私有地址；原始调试与导入/扫描仅管理员；token 永不出参 |
| `mqtt` | Paho 客户端生命周期；订阅 `{prefix}/#`；接收 `.../state` 更新设备；发布 `.../set`；定时重连与离线标记 | 配置保存后按需 `reload()` |
| `settings` | `sys_config` 读写；MQTT / 媒体配置管理（密码加密、返回掩码）；保存后重连 MQTT | 仅管理员 |
| `audit` | 审计写入与分页查询 | 仅管理员可查，普通用户 Dashboard 不返回审计 |
| `dashboard` | 聚合概览：房间/设备/摄像头/场景统计、MQTT/媒体状态、设备与场景列表、最近审计（仅管理员） | |

### 3.2 前端页面（`frontend/src/views`）

| 路由 | 页面 | 权限 | 功能 |
| --- | --- | --- | --- |
| `/login` | 登录 | 公开 | 账号密码登录 |
| `/` | 仪表盘 | 已登录 | 在线统计、MQTT/媒体状态、设备速览控制、快捷场景、摄像头概览、最近操作（管理员） |
| `/devices` | 设备 | 已登录 / 管理员写 | 按房间/分类/关键词筛选、发送 JSON 指令、状态查看；管理员：设备 CRUD、房间管理 |
| `/cameras` | 摄像头 | 已登录 / 管理员写 | 摄像头卡片、在线状态、内嵌 go2rtc 实时画面；管理员：CRUD、TCP 探测、导出 go2rtc YAML |
| `/scenes` | 场景 | 已登录 / 管理员写 | 场景卡片、动作预览与执行结果；管理员：场景 CRUD（动作编辑器） |
| `/xiaomi` | 米家设备 | 已登录 / 管理员写 | 米家设备列表、绑定 IP+token、属性读写、动作执行；管理员：CRUD、原始调试台 |
| `/admin/users` | 用户管理 | 管理员 | 用户 CRUD、角色/状态、重置密码 |
| `/admin/audit` | 审计日志 | 管理员 | 按用户名/动作筛选分页 |
| `/admin/settings` | 系统设置 | 管理员 | MQTT 接入、go2rtc 地址、连接状态、安全提醒 |
| `/profile` | 个人中心 | 已登录 | 查看账号信息、修改密码 |

## 4. 数据模型（SQLite）

时间统一为 epoch 毫秒；布尔用 0/1；JSON 用 TEXT。

| 表 | 关键字段 | 说明 |
| --- | --- | --- |
| `sys_user` | username(unique), password_hash, display_name, role, status, last_login_at | BCrypt 存储密码 |
| `sys_config` | key(PK), value | MQTT / 媒体配置；敏感项用 `enc:` 前缀 + AES-GCM |
| `audit_log` | user_id, username, action, target_type, target_id, detail, ip, user_agent, created_at | 登录、CRUD、控制、导出等 |
| `room` | name(unique), icon, sort_order, remark | 房间 |
| `device` | room_id, name, category, protocol, identifier(unique), state(JSON), online, last_seen_at, enabled | 设备 |
| `camera` | room_id, name, protocol, host, port, path, username_cipher, password_cipher, enabled, status, last_checked_at | 摄像头 |
| `scene` | name, icon, description, actions(JSON), enabled, last_run_at | 场景动作数组 |
| `xiaomi_device` | room_id, name, model, host, token_cipher, did, firmware, hardware, enabled, poll_interval_seconds, online, last_seen_at, last_poll_at, last_error, spec_model, spec_json, state_json | 米家设备；token 加密；Spec 与最新属性缓存 |
| `xiaomi_credential` | did(PK), name, model, mac, token_cipher, last_ip | token 库；批量导入 / 账号同步写入，局域网发现按 did 匹配后自动添加/更新设备 |

## 5. 设备接入约定（MQTT）

- 主题前缀默认 `home`，可在系统设置修改（仅允许字母、数字、`/`、`_`、`-`）。
- 平台订阅 `{prefix}/#`：
  - 设备上报状态：`{prefix}/{identifier}/state`，payload 为任意 JSON；平台原样作为最新状态保存（非对象包装为 `{"value": ...}`），并标记 `online=1`、刷新 `last_seen_at`。
- 平台下发指令：发布到 `{prefix}/{identifier}/set`，payload 为 JSON 对象（最多 20 个字段、序列化后 ≤ 4096 字节），QoS 1。
- 指令同时乐观合并到 `device.state`，因此界面会立即看到变化；以设备后续上报的 `state` 为准。
- 离线判定：定时任务每 30 秒检查，超过 `MQTT_OFFLINE_AFTER_SECONDS`（默认 300 秒）未上报的设备标记为离线；每 30 秒尝试重连 Broker。
- 认证：支持用户名/密码；Broker 关闭匿名访问。建议 Mosquitto ACL 允许平台读写 `home/#`，设备只能写自己的 `state`、读自己的 `set`（见 `deploy/mosquitto-aclfile.example`）。

## 6. 摄像头与实时查看

1. **配置**：管理员填写名称、房间、主机、端口（默认 554）、RTSP 路径、可选用户名/密码。凭据使用 AES-GCM 加密入库，接口仅返回 `hasUsername` / `hasPassword`。
2. **SSRF 防护**：`SafeHostValidator` 只接受内网/私有地址：
   - IPv4：`10/8`、`172.16/12`、`192.168/16`、`100.64/10`（Tailscale 等）；
   - IPv6：ULA `fc00::/7`；
   - 拒绝 loopback、link-local（含云元数据 169.254.169.254）、多播、公网 IP；主机名需解析且所有地址均满足；拒绝 URL/端口/路径注入。
3. **可达性探测**：手动「检测」与定时任务（默认 60 秒，连接超时 2 秒）对 `host:port` 建立 TCP 连接，更新 `ONLINE / OFFLINE / UNKNOWN` 与 `last_checked_at`。探测只判断端口可达，不代表视频流正常。
4. **go2rtc 联动**：
   - 管理员在「摄像头」页导出 `go2rtc.streams.yaml`，包含每个启用的摄像头流 `cam-{id}`，内容为 `rtsp://[user:pass@]host:port/path`。
   - 将 YAML 合并到 go2rtc 配置并重启 go2rtc（示例见 `deploy/go2rtc.yaml.example`）。
   - 系统设置中启用媒体网关并填写浏览器可访问的地址（如 `https://media.turtlewiki.com`）。
   - 查看画面时前端调用 `/api/cameras/{id}/stream` 获取 `{playerUrl}`，在 iframe 中加载 `{media_public_url}/stream.html?src=cam-{id}`。
5. **混合内容与 caddy/nginx**：平台走 HTTPS 时，媒体地址也必须是 HTTPS（`deploy/nginx-go2rtc.conf` 提供反代示例）；WebRTC 的 ICE 媒体端口 8555 不经过 Nginx，需要在 go2rtc 配置 `webrtc.candidates` 为浏览器可达的中枢内网/VPN 地址，并只对 VPN/内网放行。
6. **已知边界**：
   - 导出的 YAML 包含明文 RTSP 凭据（go2rtc 需要），只应保存在 go2rtc 私有目录，权限 600；
   - 实时画面目前依赖 go2rtc 自带页面，自身没有做流级鉴权，安全边界依赖 VPN / 内网；需要更强隔离时可在 Nginx 给 go2rtc 增加 Basic Auth / mTLS 或限制来源网段；
   - 首版不做录像、回放、云台控制、ONVIF 自动发现，列在 P1/P2；
   - 摄像头主机名在保存时会 DNS 解析校验；为避免 DNS 重绑定，探测时重新解析并校验后才连接。

## 7. 米家设备接入（miIO / MIoT）

1. **接入方式**：后端直接用纯 Java 实现的小米 miIO 局域网 UDP 协议（端口 54321）与设备通信，不依赖米家云、Home Assistant 或 Python 服务。要求 `home-core` 主机与设备在同一局域网 / VLAN 路由可达。
2. **协议细节**：32 字节包头（magic `0x2131`、长度、device_id、时间戳、token/校验），AES-128-CBC 加密 JSON（key=MD5(token)，iv=MD5(key+token)，PKCS7 填充，末尾 `\0`）；校验 = MD5(header + token + encrypted)。支持 `miIO.info`、`get_properties`、`set_properties`、`action` 以及原始 method/params。
3. **token**：首次从米家账号/备份通过 `python-miio` / `Xiaomi-cloud-tokens-extractor` 导出（32 位十六进制），在 Web 表单填写后 AES-GCM 加密入库；接口只返回 `hasToken`，日志不打印。修改 `APP_SECRET_KEY` 后需重新填写。
4. **MIoT-Spec**：刷新时先 `miIO.info` 获取 `model`，再通过 `miot-spec.org` 的 instances/instance 接口拉取对应 Spec（按型号取最高版本），解析为服务 / 属性 / 动作（含中文 `comment`、类型、读写权限、范围、枚举值），缓存在 `xiaomi_device.spec_json`，避免每次请求外网。
5. **属性读写与动作**：
   - 只读属性定时轮询（按设备 `poll_interval_seconds`，默认 15 秒，每次最多 10 个属性一批），写入 `state_json`（键为 `siid.piid`）。
   - 写属性前校验属性存在、可写、类型/范围/枚举匹配；动作按 Spec 校验参数数量与类型（如喂食 1–3 份）。
   - 所有写入、动作、原始调试均写入审计日志（不记录 token）。
6. **Web 调试台**：
   - 属性调试：按 Spec 自动渲染开关、下拉、数字输入、文本，并显示当前值、单位与只读状态；
   - 动作面板：按 Spec 自动生成参数控件，执行后展示原始返回结果并刷新属性；
   - 原始调试（管理员）：发送 `get_properties` / `set_properties` / `action` / `miIO.info` 或任意合法 method，查看原始响应，便于适配新设备。
7. **安全**：host 复用 `SafeHostValidator`（只允许 10/8、172.16/12、192.168/16、100.64/10、IPv6 ULA，拒绝回环、link-local、公网）；原始调试仅管理员；轮询间隔限制 5–3600 秒，避免 UDP 请求过频；不保存小米账号密码。
8. **token 批量导入**：管理员在「导入设备」粘贴 `Xiaomi-cloud-tokens-extractor` 导出内容（支持嵌套 JSON、扁平数组、JSONL、控制台文本块 `NAME/ID/IP/TOKEN/MODEL`、did 映射对象），平台解析后按 did 加密写入 `xiaomi_credential`，有内网 IP 的设备立即创建/更新 `xiaomi_device`，无 IP 的仅存 token 等待发现；接口只返回统计与错误摘要，不回显 token。
9. **局域网自动发现**：后台按 `XIAOMI_DISCOVERY_INTERVAL_MS`（默认 60 秒）向 255.255.255.255 及各网卡广播地址发 UDP 54321 hello，收集设备 ID 与 IP（只接受私有地址）；用 did 匹配 token 库：
   - 未建档 + 有 token → 自动创建设备（备注「自动发现」）并立即刷新型号/属性；
   - 已建档 → 自动更新 IP / token；
   - 无 token → 仅在手动「扫描局域网」结果中标为未知；少数设备 hello 响应携带 token 时先通过 `miIO.info` 验证再入库。
   - 手动「扫描局域网」调用 `POST /api/xiaomi/discover`，返回发现列表、新增/更新/未知统计。
10. **边界**：少数新固件可能限制本地控制或仅云端可用；首次拉取 Spec 需外网访问 `miot-spec.org`；新款设备 hello 不返回 token，因此需要先导入一次 token（或后续增加小米账号云同步）；局域网广播可能受 AP 隔离/多网段影响；当前米家设备独立在「米家设备」页，尚未接入场景与仪表盘统一设备列表（P1）。

## 8. 场景

- 场景由有序动作 `[{deviceId, command}]` 组成，最多 20 个动作；每个动作复用设备指令通道逐一发布 MQTT。
- 单个动作失败不会中断后续动作；执行返回每个设备的成功/失败与原因，并写入 `SCENE_RUN` 审计。
- 被禁用或已不存在的设备会在执行时失败并体现在结果中。

## 9. 安全设计

### 9.1 访问边界

```
Internet ──(不开放任何 home-core 端口)── ✕
VPN 客户端 ──► WireGuard/Tailscale ──► Nginx(TLS, 仅内网/VPN 网段) ──► 静态前端 + /api ──► Spring Boot 127.0.0.1:8080
                                                                                        ├── SQLite 文件
                                                                                        ├── Mosquitto 127.0.0.1:1883（设备经 VPN / IoT VLAN 接入）
                                                                                        └── go2rtc 127.0.0.1:1984（Nginx 反代为 media HTTPS）
```

- 后端 `SERVER_ADDRESS` 默认 `127.0.0.1`；数据库、env、go2rtc 配置权限收紧；系统防火墙默认拒绝入站，只放行 VPN 端口与必要的内网端口。
- **部署位置**：`home-core` + Mosquitto + go2rtc 建议放在家庭内网常开主机（米家 miIO、RTSP、MQTT 设备均在本地）；云服务器只做 WireGuard / Tailscale / frp 入口，不承载家庭数据与视频流。
- 建议摄像头、IoT 设备划入独立 VLAN，仅允许与中枢互通，禁止访问办公/个人终端。
- 不要在路由器上给中枢做端口映射；不要把 go2rtc 的 1984 / WebRTC 8555 暴露到公网。

### 9.2 认证与会话

- Sa-Token Bearer Token，默认 24 小时过期、8 小时无操作过期；前端存 `localStorage`。
- BCrypt 存储用户密码；登录失败 5 次锁定 15 分钟（内存计数，按 IP+用户名）；修改密码后所有会话失效。
- 首次启动用 `APP_ADMIN_PASSWORD` 创建 `admin`；生产环境必须覆盖 `APP_SECRET_KEY` 与初始密码并立即修改密码。
- 角色矩阵：

| 能力 | USER | ADMIN |
| --- | --- | --- |
| 查看设备 / 摄像头列表与状态 | ✓ | ✓ |
| 发送设备指令、执行场景 | ✓ | ✓ |
| 查看摄像头播放地址（iframe go2rtc） | ✓ | ✓ |
| 查看 / 刷新米家设备，写属性、执行动作 | ✓ | ✓ |
| 房间 / 设备 / 摄像头 / 场景配置 | ✗ | ✓ |
| 摄像头探测、导出 go2rtc YAML | ✗ | ✓ |
| 添加/编辑/删除米家设备、米家原始调试、Spec 预览、导入 token、扫描局域网 | ✗ | ✓ |
| 用户管理、审计日志、系统设置 | ✗ | ✓ |

### 9.3 数据传输与存储

- 传输：Nginx TLS 1.2/1.3，HSTS；CSP 限制脚本仅同源、iframe 仅允许媒体网关源；`X-Frame-Options: SAMEORIGIN`；`noindex`。
- 存储：MQTT 密码、摄像头用户名/密码、米家设备 token 使用 AES-256-GCM 加密；密钥不入库，由环境变量注入；接口只返回掩码 / 布尔标记。
- 修改 `APP_SECRET_KEY` 会导致历史密文无法解密，需要重新保存 MQTT 密码、摄像头凭据与米家 token。
- 前端不渲染后端返回的任意 HTML；审计详情用文本展示；JSON 指令仅作为文本展示和 JSON 校验。

### 9.4 输入校验与 SSRF

- 设备标识、主题前缀、Broker URL、媒体 URL、RTSP 路径、指令 JSON 都有长度、字符集与结构校验。
- 摄像头主机强制私有网段白名单 + 解析结果校验，阻止把服务端当跳板探测内网元数据、公网或本机回环服务。
- 只读的 `camera test` 需要管理员权限；所有写操作均审计。

### 9.5 审计

记录：登录成功/失败、退出、修改密码、用户管理、房间/设备/摄像头/场景变更、设备指令、场景执行、摄像头探测、媒体配置导出、系统设置修改（不记录明文密码）。审计查询仅管理员可见。

### 9.6 运维安全清单

- [ ] 覆盖 `APP_SECRET_KEY`、`APP_ADMIN_PASSWORD`，`/opt/home-core/config/env` 权限 600。
- [ ] 仅通过 VPN 访问 `home.turtlewiki.com`；防火墙关闭公网 80/443/8080/1883/1984/8555。
- [ ] Mosquitto 关闭匿名，启用密码与 ACL；设备账号最小权限。
- [ ] go2rtc 配置与 SQLite 文件权限 600，定期备份 `/opt/home-core/data/`。
- [ ] Nginx 反代配置 `allow` 仅 VPN/内网网段，配置 TLS 证书与 CSP `frame-src`。
- [ ] 摄像头在独立 VLAN；默认密码已修改；RTSP 仅允许中枢访问。
- [ ] 米家设备 token 仅通过 Web 表单 / 导入内容填写并加密存储；miIO UDP 54321 不对公网开放；自动发现仅接受私有地址响应。
- [ ] 关注 go2rtc / Mosquitto / Java 依赖安全更新。

## 10. API 一览

所有 `/api/**`（除登录、健康检查）需要 `Authorization: Bearer <token>`；返回 `{code, message, data}`，`code=0` 成功。

| 模块 | 方法与路径 | 权限 |
| --- | --- | --- |
| 认证 | `POST /api/auth/login`、`POST /api/auth/logout`、`GET /api/auth/me`、`PUT /api/auth/password` | 登录 / 公开 |
| 用户 | `GET/POST /api/users`、`PUT /api/users/{id}`、`PUT /api/users/{id}/status`、`POST /api/users/{id}/reset-password`、`DELETE /api/users/{id}` | ADMIN |
| 房间 | `GET /api/rooms`、`POST /api/rooms`、`PUT/DELETE /api/rooms/{id}` | 读：登录；写：ADMIN |
| 设备 | `GET /api/devices?roomId=&category=&keyword=`、`POST/PUT/DELETE` | 读：登录；写：ADMIN |
| 设备控制 | `POST /api/devices/{id}/command` | 登录 |
| 场景 | `GET /api/scenes`、`POST/PUT/DELETE`、`POST /api/scenes/{id}/run` | 读/执行：登录；写：ADMIN |
| 摄像头 | `GET /api/cameras`、`POST /api/cameras`、`PUT/DELETE /api/cameras/{id}`、`GET /api/cameras/{id}/stream`、`POST /api/cameras/{id}/test`、`GET /api/cameras/media-config` | 读/播放：登录；写/探测/导出：ADMIN |
| 米家设备 | `GET /api/xiaomi/devices`、`POST /api/xiaomi/devices`、`PUT/DELETE /api/xiaomi/devices/{id}`、`POST /api/xiaomi/devices/{id}/refresh`、`GET /api/xiaomi/devices/{id}/spec`、`PUT /api/xiaomi/devices/{id}/properties/{siid}/{piid}`、`POST /api/xiaomi/devices/{id}/actions/{siid}/{aiid}`、`POST /api/xiaomi/devices/{id}/raw`、`GET /api/xiaomi/spec?model=`、`POST /api/xiaomi/import`、`POST /api/xiaomi/discover` | 读/刷新/写属性/动作：登录；CRUD、原始调试、Spec 预览、导入、扫描：ADMIN |
| 设置 | `GET/PUT /api/settings`、`GET /api/settings/mqtt-status` | ADMIN |
| 审计 | `GET /api/audit-logs?page=&size=&action=&username=` | ADMIN |
| 仪表盘 | `GET /api/dashboard/overview` | 登录 |
| 健康检查 | `GET /api/health` | 公开（建议 Nginx 只内网） |

## 11. 演进路线

- **P1**：自动化规则（时间/设备状态触发场景，支持米家动作）、米家设备接入统一仪表盘与场景、米家账号一键绑定/云端 token 同步（可选，替代一次性导入）、传感器历史曲线、摄像头截图与录制（go2rtc 帧抓取 + 存储配额）、WebSocket/SSE 实时状态推送、设备离线告警（Webhook/钉钉/企业微信）、数据库备份与恢复接口、摄像头探测并发与超时优化。
- **P2**：更多米家协议（BLE / Zigbee 网关、云 MIoT 兜底）、ONVIF 发现与云台控制、MQTT TLS 客户端证书、go2rtc 流鉴权与 Nginx 层访问控制、多家庭/多中枢、移动端 PWA、Home Assistant 双向桥接。
- **收紧项**：对 go2rtc 增加访问控制；登录失败计数落库/跨重启保留；Token 刷新与更短有效期；操作二次确认；审计导出。

## 12. 本地开发

```bash
# 后端（默认 127.0.0.1:8080，SQLite 在 backend/data/）
cd backend && mvn spring-boot:run

# 前端（默认 5173，代理 /api 到 127.0.0.1:8080；可用 VITE_API_TARGET 覆盖）
cd frontend && npm install && npm run dev
```

默认管理员 `admin / admin123`（由 `APP_ADMIN_PASSWORD` 控制）。本地如需调试媒体/摄像头，可运行本地 Mosquitto 与 go2rtc，再在「系统设置」填写地址。
