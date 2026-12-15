<template>
  <div class="page-stack">
    <PageHeader title="摄像头" subtitle="RTSP 摄像头、在线探测与内网实时画面">
      <el-button :icon="Refresh" @click="load">刷新</el-button>
      <el-button v-if="auth.isAdmin" @click="openMediaConfig">媒体配置</el-button>
      <el-button v-if="auth.isAdmin" type="primary" :icon="Plus" @click="openCreate">
        添加摄像头
      </el-button>
    </PageHeader>

    <section v-if="loading || cameras.length" v-loading="loading" class="camera-grid">
      <article v-for="camera in cameras" :key="camera.id" class="m3-card camera-card">
        <div class="camera-head">
          <div class="camera-title">
            <span class="camera-icon">
              <el-icon><VideoCamera /></el-icon>
            </span>
            <div class="camera-title-text">
              <div class="camera-name">{{ camera.name }}</div>
              <div class="m3-label text-dim">{{ camera.roomName || '未分配房间' }} · {{ camera.protocol }}</div>
            </div>
          </div>
          <StatusChip :status="camera.status" />
        </div>

        <div class="camera-address mono m3-label">{{ rtspDisplay(camera) }}</div>

        <div class="camera-tags">
          <el-tag v-if="camera.enabled !== 1" type="info" effect="plain" round size="small">已禁用</el-tag>
          <el-tag v-if="camera.hasUsername || camera.hasPassword" type="success" effect="plain" round size="small">
            已保存凭据
          </el-tag>
          <el-tag v-else type="info" effect="plain" round size="small">无凭据</el-tag>
        </div>

        <div v-if="camera.remark" class="camera-remark m3-label text-muted">{{ camera.remark }}</div>
        <div class="m3-label text-dim">最近检测：{{ relativeTime(camera.lastCheckedAt) }}</div>

        <div class="camera-actions">
          <el-button type="primary" size="small" :icon="VideoPlay" @click="openLive(camera)">
            查看画面
          </el-button>
          <template v-if="auth.isAdmin">
            <el-button
              size="small"
              :loading="testingId === camera.id"
              @click="testCamera(camera)"
            >
              检测
            </el-button>
            <el-button size="small" @click="openEdit(camera)">编辑</el-button>
            <el-button size="small" type="danger" text @click="removeCamera(camera)">删除</el-button>
          </template>
        </div>
      </article>
    </section>

    <section v-else class="m3-card">
      <EmptyState
        :icon="VideoCamera"
        title="还没有摄像头"
        description="添加 RTSP 摄像头并配置 go2rtc 媒体网关后，就可以在浏览器中查看实时画面。所有访问仅限 VPN / 内网。"
      >
        <el-button v-if="auth.isAdmin" type="primary" :icon="Plus" @click="openCreate">
          添加摄像头
        </el-button>
      </EmptyState>
    </section>

    <!-- 创建 / 编辑摄像头 -->
    <el-dialog v-model="dialogVisible" :title="editing ? '编辑摄像头' : '添加摄像头'" width="600px">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <div class="form-grid">
          <el-form-item label="房间" prop="roomId">
            <el-select v-model="form.roomId" placeholder="可不选" clearable style="width: 100%">
              <el-option v-for="room in rooms" :key="room.id" :label="room.name" :value="room.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="摄像头名称" prop="name">
            <el-input v-model="form.name" maxlength="64" placeholder="例如：门口摄像头" />
          </el-form-item>
        </div>

        <div class="form-grid host-grid">
          <el-form-item label="主机（内网 IP 或主机名）" prop="host">
            <el-input v-model="form.host" maxlength="255" placeholder="192.168.1.50" />
          </el-form-item>
          <el-form-item label="RTSP 端口" prop="port">
            <el-input-number
              v-model="form.port"
              :min="1"
              :max="65535"
              controls-position="right"
              style="width: 100%"
            />
          </el-form-item>
        </div>
        <div class="field-hint m3-label text-muted">
          仅允许 10/8、172.16/12、192.168/16、100.64/10（Tailscale 等）或 IPv6 ULA 地址，摄像头应放置在独立 VLAN。
        </div>

        <el-form-item label="RTSP 路径" prop="path">
          <el-input v-model="form.path" maxlength="255" placeholder="/stream1" />
        </el-form-item>

        <div class="form-grid">
          <el-form-item label="用户名" prop="username">
            <el-input
              v-model="form.username"
              maxlength="64"
              :disabled="form.clearCredentials"
              :placeholder="editing?.hasUsername ? '留空保持原用户名' : '可选'"
            />
          </el-form-item>
          <el-form-item label="密码" prop="password">
            <el-input
              v-model="form.password"
              type="password"
              show-password
              maxlength="128"
              :disabled="form.clearCredentials"
              :placeholder="editing?.hasPassword ? '留空保持原密码' : '可选'"
            />
          </el-form-item>
        </div>

        <el-checkbox
          v-if="editing && (editing.hasUsername || editing.hasPassword)"
          v-model="form.clearCredentials"
        >
          清除已保存的凭据
        </el-checkbox>
        <el-alert
          v-if="editing && (editing.hasUsername || editing.hasPassword) && form.clearCredentials"
          type="warning"
          :closable="false"
          show-icon
          title="保存后将清除已保存的用户名与密码"
          class="clear-alert"
        />

        <div class="form-grid switch-grid">
          <el-form-item label="启用摄像头">
            <el-switch v-model="form.enabled" />
          </el-form-item>
          <el-form-item label="备注" prop="remark">
            <el-input v-model="form.remark" maxlength="128" placeholder="可选" />
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveCamera">保存</el-button>
      </template>
    </el-dialog>

    <!-- 实时画面 -->
    <el-dialog
      v-model="liveVisible"
      :title="liveCamera ? `实时画面 · ${liveCamera.name}` : '实时画面'"
      width="860px"
      class="live-dialog"
      destroy-on-close
    >
      <div v-loading="liveLoading" class="live-body">
        <template v-if="!liveLoading && streamInfo?.configured && streamInfo.playerUrl">
          <iframe
            :src="streamInfo.playerUrl"
            class="live-frame"
            allow="autoplay; fullscreen; picture-in-picture"
            allowfullscreen
            referrerpolicy="no-referrer"
          ></iframe>
          <div class="live-hint m3-label text-dim">
            <span>流名称：<span class="mono">{{ streamInfo.streamName }}</span></span>
            <span>画面由内网 go2rtc 提供，浏览器需能通过 VPN / 内网访问媒体网关。</span>
          </div>
        </template>
        <EmptyState
          v-else-if="!liveLoading"
          :icon="VideoCamera"
          title="暂无法播放实时画面"
          :description="streamInfo?.message || '未获取到媒体网关配置，请联系管理员检查 go2rtc 设置。'"
        >
          <el-button
            v-if="auth.isAdmin"
            type="primary"
            @click="goMediaSettings"
          >
            前往系统设置
          </el-button>
        </EmptyState>
      </div>
      <template #footer>
        <el-button @click="liveVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- go2rtc 媒体配置 -->
    <el-dialog v-model="mediaVisible" title="go2rtc 媒体配置" width="760px">
      <div v-loading="mediaLoading" class="media-body">
        <el-alert
          type="warning"
          :closable="false"
          show-icon
          title="此 YAML 包含摄像头明文 RTSP 凭据，仅用于写入 go2rtc 私有目录（权限 600），请勿上传到公开位置或聊天工具。"
        />
        <template v-if="mediaConfig">
          <div class="media-meta m3-label text-muted">
            文件：<span class="mono">{{ mediaConfig.filename }}</span>
            · 摄像头：{{ mediaConfig.cameraCount }} 个
          </div>
          <pre class="config-pre">{{ mediaConfig.yaml }}</pre>
        </template>
      </div>
      <template #footer>
        <el-button @click="mediaVisible = false">关闭</el-button>
        <el-button :disabled="!mediaConfig" @click="copyMediaConfig">复制 YAML</el-button>
        <el-button type="primary" :disabled="!mediaConfig" @click="downloadMediaConfig">
          下载 YAML
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Plus, Refresh, VideoCamera, VideoPlay } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusChip from '@/components/StatusChip.vue'
import EmptyState from '@/components/EmptyState.vue'
import { cameraApi } from '@/api/camera'
import { roomApi } from '@/api/room'
import { useAuthStore } from '@/stores/auth'
import type { Camera, CameraStream, MediaConfig, Room } from '@/types'
import { copyText, downloadText, relativeTime } from '@/utils/format'

const auth = useAuthStore()
const router = useRouter()

const cameras = ref<Camera[]>([])
const rooms = ref<Room[]>([])
const loading = ref(false)

const dialogVisible = ref(false)
const saving = ref(false)
const editing = ref<Camera | null>(null)
const formRef = ref<FormInstance>()
const form = reactive({
  roomId: undefined as number | undefined,
  name: '',
  host: '',
  port: 554,
  path: '/',
  username: '',
  password: '',
  clearCredentials: false,
  enabled: true,
  remark: ''
})

const rules: FormRules = {
  name: [
    { required: true, message: '请输入摄像头名称', trigger: 'blur' },
    { max: 64, message: '名称最长 64 位', trigger: 'blur' }
  ],
  host: [
    { required: true, message: '请输入摄像头主机', trigger: 'blur' },
    { max: 255, message: '主机地址过长', trigger: 'blur' }
  ],
  port: [{ required: true, message: '请输入端口', trigger: 'change' }],
  path: [
    { required: true, message: '请输入 RTSP 路径', trigger: 'blur' },
    { pattern: /^\//, message: '路径必须以 / 开头', trigger: 'blur' }
  ]
}

const testingId = ref<number | null>(null)

const liveVisible = ref(false)
const liveLoading = ref(false)
const liveCamera = ref<Camera | null>(null)
const streamInfo = ref<CameraStream | null>(null)

const mediaVisible = ref(false)
const mediaLoading = ref(false)
const mediaConfig = ref<MediaConfig | null>(null)

function rtspDisplay(camera: Camera): string {
  const host = camera.host.includes(':') ? `[${camera.host}]` : camera.host
  const path = camera.path?.startsWith('/') ? camera.path : `/${camera.path || ''}`
  return `rtsp://${camera.hasUsername ? '****@' : ''}${host}:${camera.port}${path}`
}

async function load() {
  loading.value = true
  try {
    const [cameraList, roomList] = await Promise.all([cameraApi.list(), roomApi.list()])
    cameras.value = cameraList
    rooms.value = roomList
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editing.value = null
  Object.assign(form, {
    roomId: undefined,
    name: '',
    host: '',
    port: 554,
    path: '/',
    username: '',
    password: '',
    clearCredentials: false,
    enabled: true,
    remark: ''
  })
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

function openEdit(camera: Camera) {
  editing.value = camera
  Object.assign(form, {
    roomId: camera.roomId,
    name: camera.name,
    host: camera.host,
    port: camera.port || 554,
    path: camera.path || '/',
    username: '',
    password: '',
    clearCredentials: false,
    enabled: camera.enabled === 1,
    remark: camera.remark || ''
  })
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

async function saveCamera() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  saving.value = true
  try {
    const clear = Boolean(editing.value && form.clearCredentials)
    const payload = {
      roomId: form.roomId ?? null,
      name: form.name.trim(),
      protocol: 'RTSP',
      host: form.host.trim(),
      port: form.port,
      path: form.path.trim() || '/',
      username: clear ? undefined : form.username.trim() || undefined,
      password: clear ? undefined : form.password || undefined,
      clearCredentials: clear ? true : undefined,
      enabled: form.enabled,
      remark: form.remark.trim()
    }
    if (editing.value) {
      await cameraApi.update(editing.value.id, payload)
      ElMessage.success('摄像头已更新')
    } else {
      await cameraApi.create(payload)
      ElMessage.success('摄像头已添加')
    }
    dialogVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function removeCamera(camera: Camera) {
  try {
    await ElMessageBox.confirm(
      `删除后不可恢复，确定删除摄像头「${camera.name}」吗？`,
      '删除摄像头',
      { type: 'warning', confirmButtonText: '删除', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  await cameraApi.remove(camera.id)
  ElMessage.success('摄像头已删除')
  await load()
}

async function testCamera(camera: Camera) {
  testingId.value = camera.id
  try {
    const result = await cameraApi.test(camera.id)
    const target = cameras.value.find((item) => item.id === camera.id)
    if (target) {
      target.status = result.status
      target.lastCheckedAt = result.checkedAt
    }
    if (result.ok) {
      ElMessage.success(`摄像头端口可达（${camera.host}:${camera.port}）`)
    } else {
      ElMessage.warning(`摄像头不可达：${result.message || '连接失败'}`)
    }
  } finally {
    testingId.value = null
  }
}

async function openLive(camera: Camera) {
  liveCamera.value = camera
  streamInfo.value = null
  liveVisible.value = true
  liveLoading.value = true
  try {
    streamInfo.value = await cameraApi.stream(camera.id)
  } catch {
    streamInfo.value = null
  } finally {
    liveLoading.value = false
  }
}

function goMediaSettings() {
  liveVisible.value = false
  router.push('/admin/settings')
}

async function openMediaConfig() {
  mediaConfig.value = null
  mediaVisible.value = true
  mediaLoading.value = true
  try {
    mediaConfig.value = await cameraApi.mediaConfig()
  } finally {
    mediaLoading.value = false
  }
}

async function copyMediaConfig() {
  if (!mediaConfig.value) return
  await copyText(mediaConfig.value.yaml)
  ElMessage.success('已复制到剪贴板')
}

function downloadMediaConfig() {
  if (!mediaConfig.value) return
  downloadText(mediaConfig.value.filename, mediaConfig.value.yaml, 'text/yaml;charset=utf-8')
}

onMounted(load)
</script>

<style scoped>
.camera-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 16px;
  min-height: 120px;
}

.camera-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 20px;
}

.camera-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.camera-title {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.camera-icon {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  background: var(--m3-tertiary-container);
  color: var(--m3-on-tertiary-container);
  display: grid;
  place-items: center;
  font-size: 20px;
  flex: none;
}

.camera-title-text {
  min-width: 0;
}

.camera-name {
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.camera-address {
  padding: 8px 10px;
  border-radius: var(--m3-radius-sm);
  background: var(--m3-surface-container);
  word-break: break-all;
}

.camera-tags {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
  min-height: 22px;
}

.camera-remark {
  line-height: 1.5;
}

.camera-actions {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin-top: 4px;
}

.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.host-grid {
  grid-template-columns: minmax(0, 1.6fr) minmax(0, 1fr);
}

.field-hint {
  margin: -4px 0 16px;
  line-height: 1.6;
}

.switch-grid {
  margin-top: 16px;
}

.clear-alert {
  margin-top: 4px;
}

.live-body {
  min-height: 260px;
}

.live-frame {
  display: block;
  width: 100%;
  aspect-ratio: 16 / 9;
  border: none;
  border-radius: var(--m3-radius-lg);
  background: #000;
}

.live-hint {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-top: 10px;
}

.media-meta {
  margin: 14px 0 10px;
}

.host-grid > .el-form-item:first-child {
  min-width: 0;
}

@media (max-width: 620px) {
  .form-grid,
  .host-grid {
    grid-template-columns: 1fr;
  }
}
</style>
