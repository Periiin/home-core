<template>
  <div class="page-stack">
    <PageHeader title="系统设置" subtitle="MQTT 设备接入与 go2rtc 媒体网关配置">
      <el-button :icon="Refresh" @click="loadAll">刷新</el-button>
    </PageHeader>

    <section v-loading="loading" class="m3-card settings-card">
      <div class="section-head">
        <div>
          <div class="m3-title">MQTT 设备接入</div>
          <div class="m3-label text-muted section-desc">
            设备状态上报到 <span class="mono">{前缀}/{设备标识}/state</span>，
            平台指令发布到 <span class="mono">{前缀}/{设备标识}/set</span>。
          </div>
        </div>
        <div class="mqtt-status">
          <StatusChip :status="mqttChipStatus" :text="mqttChipText" />
          <el-button size="small" :loading="statusLoading" @click="loadMqttStatus">
            刷新状态
          </el-button>
        </div>
      </div>

      <div v-if="mqttStatus" class="mqtt-meta m3-label text-muted">
        <span>地址：<span class="mono">{{ mqttStatus.brokerUrl }}</span></span>
        <span>主题前缀：<span class="mono">{{ mqttStatus.topicPrefix }}</span></span>
        <span v-if="mqttStatus.error" class="error-inline">最近错误：{{ mqttStatus.error }}</span>
      </div>

      <el-form label-position="top" class="settings-form">
        <div class="form-grid">
          <el-form-item label="启用 MQTT">
            <el-switch v-model="mqttForm.enabled" />
          </el-form-item>
          <el-form-item label="主题前缀">
            <el-input v-model="mqttForm.topicPrefix" maxlength="64" placeholder="home" />
          </el-form-item>
        </div>
        <div class="field-hint m3-label text-muted">
          主题前缀只能包含字母、数字、斜杠、下划线和短横线，例如 <span class="mono">home</span> 或 <span class="mono">home/livingroom</span>。
        </div>

        <el-form-item label="Broker 地址">
          <el-input v-model="mqttForm.brokerUrl" maxlength="255" placeholder="tcp://127.0.0.1:1883" />
          <div class="field-hint m3-label text-muted">支持 tcp://、ssl://、ws://、wss://，必须包含端口。</div>
        </el-form-item>

        <div class="form-grid">
          <el-form-item label="用户名">
            <el-input v-model="mqttForm.username" maxlength="64" placeholder="可选" autocomplete="off" />
          </el-form-item>
          <el-form-item label="密码">
            <el-input
              v-model="mqttForm.password"
              type="password"
              show-password
              maxlength="128"
              :disabled="mqttForm.clearPassword"
              :placeholder="settings?.mqtt.hasPassword ? '已保存，留空保持不变' : '可选'"
              autocomplete="new-password"
              @input="mqttForm.clearPassword = false"
            />
          </el-form-item>
        </div>
        <el-checkbox
          v-if="settings?.mqtt.hasPassword"
          v-model="mqttForm.clearPassword"
          @change="onClearPasswordChange"
        >
          清除已保存的 MQTT 密码
        </el-checkbox>
        <div class="field-hint m3-label text-muted">
          密码使用 AES-GCM 加密存储，接口只返回掩码；留空表示保持原密码不变。
        </div>

        <div class="settings-actions">
          <el-button type="primary" :loading="savingMqtt" @click="saveMqtt">保存 MQTT 设置</el-button>
        </div>
      </el-form>
    </section>

    <section v-loading="loading" class="m3-card settings-card">
      <div class="m3-title">媒体网关 go2rtc</div>
      <p class="m3-label text-muted section-desc">
        配置后，摄像头页面会通过 <span class="mono">{访问地址}/stream.html?src=cam-{id}</span> 嵌入实时画面。
        该地址必须在浏览器所在的 VPN / 内网环境中可访问。
      </p>

      <el-form label-position="top" class="settings-form">
        <div class="form-grid">
          <el-form-item label="启用媒体网关">
            <el-switch v-model="mediaForm.enabled" />
          </el-form-item>
          <el-form-item label="访问地址">
            <el-input
              v-model="mediaForm.publicUrl"
              maxlength="255"
              placeholder="https://media.turtlewiki.com"
            />
          </el-form-item>
        </div>
        <div class="field-hint m3-label text-muted">
          仅支持 http:// 或 https://，不能包含用户名、密码、查询参数或锚点；末尾斜杠会自动去除。
        </div>
        <div class="settings-actions">
          <el-button type="primary" :loading="savingMedia" @click="saveMedia">保存媒体网关设置</el-button>
        </div>
      </el-form>
    </section>

    <section class="m3-card settings-card">
      <div class="m3-title">安全提醒</div>
      <ul class="tips m3-body text-muted">
        <li>平台默认只监听 <span class="mono">127.0.0.1:8080</span>，由 Nginx 在 VPN / 内网侧提供 HTTPS 访问，不要把端口直接暴露到公网。</li>
        <li>Mosquitto 与 go2rtc 只监听本机或内网地址；摄像头与 IoT 设备建议放在独立 VLAN，仅允许中枢访问。</li>
        <li>生产环境务必通过环境变量覆盖 <span class="mono">APP_SECRET_KEY</span> 与 <span class="mono">APP_ADMIN_PASSWORD</span>；修改 APP_SECRET_KEY 会导致已保存的 MQTT 密码和摄像头凭据无法解密。</li>
        <li>摄像头只接受内网 / 私有地址（10/8、172.16/12、192.168/16、100.64/10、IPv6 ULA），用于避免 SSRF 探测。</li>
        <li>导出给 go2rtc 的媒体配置 YAML 含摄像头明文 RTSP 凭据，只放在 go2rtc 私有目录并设置权限 600。</li>
        <li>所有写操作与设备控制都会写入审计日志；普通用户无法访问本设置页与用户管理。</li>
      </ul>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusChip from '@/components/StatusChip.vue'
import { settingsApi } from '@/api/settings'
import type { MqttStatus, MqttView, MediaView, SettingsResponse, SettingsUpdatePayload } from '@/types'

const loading = ref(false)
const statusLoading = ref(false)
const savingMqtt = ref(false)
const savingMedia = ref(false)

const settings = ref<SettingsResponse | null>(null)
const mqttStatus = ref<MqttStatus | null>(null)

const mqttForm = reactive({
  enabled: false,
  brokerUrl: '',
  username: '',
  password: '',
  clearPassword: false,
  topicPrefix: 'home'
})

const mediaForm = reactive({
  enabled: false,
  publicUrl: ''
})

const mqttChipStatus = computed(() => {
  if (!mqttStatus.value) return 'UNKNOWN'
  if (!mqttStatus.value.enabled) return 'DISABLED'
  return mqttStatus.value.connected ? 'CONNECTED' : 'DISCONNECTED'
})

const mqttChipText = computed(() => {
  if (!mqttStatus.value) return '未知'
  if (!mqttStatus.value.enabled) return '未启用'
  return mqttStatus.value.connected ? '已连接' : '未连接'
})

function applyMqtt(view: MqttView) {
  mqttForm.enabled = view.enabled
  mqttForm.brokerUrl = view.brokerUrl
  mqttForm.username = view.username
  mqttForm.password = ''
  mqttForm.clearPassword = false
  mqttForm.topicPrefix = view.topicPrefix
}

function applyMedia(view: MediaView) {
  mediaForm.enabled = view.enabled
  mediaForm.publicUrl = view.publicUrl
}

async function loadMqttStatus() {
  statusLoading.value = true
  try {
    mqttStatus.value = await settingsApi.mqttStatus()
  } finally {
    statusLoading.value = false
  }
}

async function loadAll() {
  loading.value = true
  try {
    const [data] = await Promise.all([settingsApi.get(), loadMqttStatus()])
    settings.value = data
    applyMqtt(data.mqtt)
    applyMedia(data.media)
  } finally {
    loading.value = false
  }
}

function onClearPasswordChange(value: string | number | boolean) {
  if (value === true) {
    mqttForm.password = ''
  }
}

async function saveMqtt() {
  if (!mqttForm.brokerUrl.trim()) {
    ElMessage.warning('请填写 MQTT Broker 地址')
    return
  }
  if (!mqttForm.topicPrefix.trim()) {
    ElMessage.warning('请填写主题前缀')
    return
  }
  if (mqttForm.clearPassword && mqttForm.password) {
    ElMessage.warning('不能同时清空和设置 MQTT 密码')
    return
  }

  const payload: SettingsUpdatePayload = {
    mqttEnabled: mqttForm.enabled,
    mqttBrokerUrl: mqttForm.brokerUrl.trim(),
    mqttUsername: mqttForm.username.trim(),
    mqttTopicPrefix: mqttForm.topicPrefix.trim()
  }
  if (mqttForm.clearPassword) {
    payload.clearMqttPassword = true
  } else if (mqttForm.password) {
    payload.mqttPassword = mqttForm.password
  }

  savingMqtt.value = true
  try {
    const data = await settingsApi.update(payload)
    settings.value = data
    applyMqtt(data.mqtt)
    ElMessage.success('MQTT 设置已保存，正在按新配置连接')
    await loadMqttStatus()
  } finally {
    savingMqtt.value = false
  }
}

async function saveMedia() {
  if (mediaForm.enabled && !mediaForm.publicUrl.trim()) {
    ElMessage.warning('启用媒体网关时必须填写访问地址')
    return
  }
  savingMedia.value = true
  try {
    const data = await settingsApi.update({
      mediaEnabled: mediaForm.enabled,
      mediaPublicUrl: mediaForm.publicUrl.trim()
    })
    settings.value = data
    applyMedia(data.media)
    ElMessage.success('媒体网关设置已保存')
  } finally {
    savingMedia.value = false
  }
}

onMounted(loadAll)
</script>

<style scoped>
.settings-card {
  max-width: 900px;
}

.section-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.section-desc {
  margin: 6px 0 0;
  line-height: 1.6;
}

.mqtt-status {
  display: flex;
  align-items: center;
  gap: 8px;
}

.mqtt-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 20px;
  padding: 10px 14px;
  margin-bottom: 18px;
  border-radius: var(--m3-radius-md);
  background: var(--m3-surface-container);
}

.error-inline {
  color: var(--m3-error);
}

.settings-form {
  max-width: 720px;
}

.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.field-hint {
  margin: -8px 0 18px;
  line-height: 1.6;
}

.settings-actions {
  margin-top: 20px;
}

.tips {
  margin: 12px 0 0;
  padding-left: 20px;
  line-height: 1.9;
}

.tips .mono {
  font-size: 12px;
  color: var(--m3-on-surface);
}

@media (max-width: 620px) {
  .form-grid {
    grid-template-columns: 1fr;
  }
}
</style>
