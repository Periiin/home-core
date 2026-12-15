<template>
  <div v-loading="loading" class="page-stack">
    <PageHeader title="仪表盘" subtitle="家庭设备、场景与摄像头概览">
      <el-button :icon="Refresh" @click="load">刷新</el-button>
      <el-button v-if="auth.isAdmin" type="primary" @click="router.push('/admin/settings')">
        系统设置
      </el-button>
    </PageHeader>

    <el-alert
      v-if="auth.isAdmin && summary?.mqttEnabled && !summary?.mqttConnected"
      type="warning"
      :closable="false"
      show-icon
      title="MQTT 已启用但尚未连接，设备指令暂时无法下发，请检查 Broker 与账号配置。"
    />

    <div class="grid-stats">
      <StatCard
        :icon="Monitor"
        label="设备在线"
        :value="`${summary?.deviceOnline ?? 0}/${summary?.deviceCount ?? 0}`"
        :hint="`${summary?.roomCount ?? 0} 个房间`"
      />
      <StatCard
        :icon="VideoCamera"
        label="摄像头在线"
        :value="`${summary?.cameraOnline ?? 0}/${summary?.cameraCount ?? 0}`"
        :hint="summary?.mediaConfigured ? '媒体网关已配置' : '媒体网关未配置'"
        tone="tertiary"
      />
      <StatCard
        :icon="MagicStick"
        label="场景"
        :value="summary?.sceneCount ?? 0"
        hint="一键联动执行"
        tone="success"
      />
      <StatCard
        :icon="Connection"
        label="MQTT 服务"
        :value="mqttText"
        :hint="summary?.mqttEnabled ? '设备消息通道' : '可在系统设置中启用'"
        :tone="mqttTone"
      />
    </div>

    <div class="grid-2">
      <section class="m3-card">
        <div class="card-head">
          <div>
            <div class="m3-title">设备速览</div>
            <div class="m3-label text-muted">点击「控制」发送 MQTT 指令</div>
          </div>
          <el-button text size="small" @click="router.push('/devices')">全部设备</el-button>
        </div>

        <div v-if="devices.length" class="device-list">
          <div v-for="device in devices" :key="device.id" class="device-row">
            <span class="device-icon">
              <el-icon><component :is="categoryIcon(device.category)" /></el-icon>
            </span>
            <div class="device-info">
              <div class="device-name">{{ device.name }}</div>
              <div class="m3-label text-dim">
                {{ device.roomName || '未分配房间' }} · {{ categoryLabel(device.category) }}
              </div>
            </div>
            <StatusChip :status="device.online === 1 ? 'ONLINE' : 'OFFLINE'" />
            <el-button
              size="small"
              :disabled="device.enabled !== 1"
              @click="openCommand(device)"
            >
              控制
            </el-button>
          </div>
        </div>
        <EmptyState
          v-else
          :icon="Monitor"
          title="还没有设备"
          description="管理员可以添加房间与 MQTT 设备，设备上报状态后会显示在线情况。"
        >
          <el-button v-if="auth.isAdmin" type="primary" @click="router.push('/devices')">
            去添加设备
          </el-button>
        </EmptyState>
      </section>

      <section class="m3-card">
        <div class="card-head">
          <div>
            <div class="m3-title">快捷场景</div>
            <div class="m3-label text-muted">一键执行多个设备动作</div>
          </div>
          <el-button text size="small" @click="router.push('/scenes')">全部场景</el-button>
        </div>

        <div v-if="scenes.length" class="scene-list">
          <div v-for="scene in scenes" :key="scene.id" class="scene-row">
            <span class="scene-icon">
              <el-icon><MagicStick /></el-icon>
            </span>
            <div class="scene-info">
              <div class="scene-name">{{ scene.name }}</div>
              <div class="m3-label text-dim">
                {{ scene.actions.length }} 个动作 · {{ scene.enabled === 1 ? '已启用' : '已禁用' }}
              </div>
            </div>
            <el-button
              type="primary"
              size="small"
              :loading="runningSceneId === scene.id"
              :disabled="scene.enabled !== 1"
              @click="runScene(scene)"
            >
              执行
            </el-button>
          </div>
        </div>
        <EmptyState
          v-else
          :icon="MagicStick"
          title="还没有场景"
          description="把多个设备指令组合成场景，一键执行回家、离家等联动。"
        >
          <el-button v-if="auth.isAdmin" type="primary" @click="router.push('/scenes')">
            新建场景
          </el-button>
        </EmptyState>
      </section>
    </div>

    <section class="m3-card">
      <div class="card-head">
        <div>
          <div class="m3-title">摄像头</div>
          <div class="m3-label text-muted">实时画面由内网 go2rtc 提供，仅限 VPN / 内网访问</div>
        </div>
        <el-button text size="small" @click="router.push('/cameras')">查看画面</el-button>
      </div>

      <div v-if="cameras.length" class="camera-grid">
        <div v-for="camera in cameras" :key="camera.id" class="camera-mini">
          <div class="camera-mini-head">
            <span class="camera-name">{{ camera.name }}</span>
            <StatusChip :status="camera.status" />
          </div>
          <div class="m3-label text-dim">
            {{ camera.roomName || '未分配房间' }} · {{ camera.host }}:{{ camera.port }}
          </div>
          <div class="m3-label text-dim">最近检测：{{ relativeTime(camera.lastCheckedAt) }}</div>
          <el-button size="small" @click="router.push('/cameras')">打开</el-button>
        </div>
      </div>
      <EmptyState
        v-else
        :icon="VideoCamera"
        title="还没有摄像头"
        description="管理员可以添加 RTSP 摄像头，并通过 go2rtc 在浏览器内查看实时画面。"
      >
        <el-button v-if="auth.isAdmin" type="primary" @click="router.push('/cameras')">
          添加摄像头
        </el-button>
      </EmptyState>
    </section>

    <section v-if="auth.isAdmin" class="m3-card">
      <div class="card-head">
        <div class="m3-title">最近操作</div>
        <el-button text size="small" @click="router.push('/admin/audit')">查看全部</el-button>
      </div>

      <div v-if="audits.length" class="audit-list">
        <div v-for="item in audits" :key="item.id" class="audit-row">
          <div class="audit-action">{{ actionLabel(item.action) }}</div>
          <div class="audit-meta m3-label text-muted">
            {{ item.username || '系统' }} · {{ targetLabel(item.targetType) }}
            <template v-if="item.targetId"> #{{ item.targetId }}</template>
            · {{ item.ip || '-' }}
          </div>
          <div class="audit-time m3-label text-dim">{{ relativeTime(item.createdAt) }}</div>
        </div>
      </div>
      <EmptyState
        v-else
        :icon="Document"
        title="暂无操作记录"
        description="登录、设备控制、配置变更等操作会记录在这里。"
      />
    </section>

    <DeviceCommandDialog
      v-model="commandVisible"
      :device="commandDevice"
      @success="onCommandSuccess"
    />

    <el-dialog v-model="runVisible" :title="`场景执行结果 · ${runSceneName}`" width="480px">
      <div class="run-results">
        <div
          v-for="(item, index) in runResults"
          :key="index"
          class="run-result-row"
        >
          <StatusChip :status="item.success ? 'ONLINE' : 'OFFLINE'" :text="item.success ? '成功' : '失败'" />
          <div class="run-result-info">
            <div class="run-device">{{ item.deviceName || `设备 #${item.deviceId}` }}</div>
            <div class="m3-label text-muted">{{ item.message || '-' }}</div>
          </div>
        </div>
      </div>
      <template #footer>
        <el-button type="primary" @click="runVisible = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import type { Component } from 'vue'
import {
  Connection,
  Document,
  MagicStick,
  Monitor,
  Odometer,
  Refresh,
  Sunny,
  Switch,
  VideoCamera
} from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import StatusChip from '@/components/StatusChip.vue'
import EmptyState from '@/components/EmptyState.vue'
import DeviceCommandDialog from '@/components/DeviceCommandDialog.vue'
import { dashboardApi } from '@/api/dashboard'
import { sceneApi } from '@/api/scene'
import { useAuthStore } from '@/stores/auth'
import type { DashboardOverview, Device, DeviceCategory, Scene, SceneRunResult } from '@/types'
import { relativeTime } from '@/utils/format'
import { actionLabel, categoryLabel, targetLabel } from '@/utils/labels'

const auth = useAuthStore()
const router = useRouter()

const loading = ref(true)
const overview = ref<DashboardOverview | null>(null)
const commandVisible = ref(false)
const commandDevice = ref<Device | null>(null)

const runningSceneId = ref<number | null>(null)
const runVisible = ref(false)
const runSceneName = ref('')
const runResults = ref<SceneRunResult[]>([])

const summary = computed(() => overview.value?.summary)
const devices = computed(() => overview.value?.devices ?? [])
const cameras = computed(() => overview.value?.cameras ?? [])
const scenes = computed(() => overview.value?.scenes ?? [])
const audits = computed(() => overview.value?.recentAudits ?? [])

const mqttText = computed(() => {
  if (!summary.value?.mqttEnabled) return '未启用'
  return summary.value.mqttConnected ? '已连接' : '未连接'
})

const mqttTone = computed<'success' | 'warning' | 'info'>(() => {
  if (!summary.value?.mqttEnabled) return 'info'
  return summary.value.mqttConnected ? 'success' : 'warning'
})

function categoryIcon(category: DeviceCategory): Component {
  const map: Record<string, Component> = {
    LIGHT: Sunny,
    SWITCH: Switch,
    SENSOR: Odometer,
    OTHER: Monitor
  }
  return map[category] || Monitor
}

async function load() {
  loading.value = true
  try {
    overview.value = await dashboardApi.overview()
  } finally {
    loading.value = false
  }
}

function openCommand(device: Device) {
  commandDevice.value = device
  commandVisible.value = true
}

function onCommandSuccess(state: Record<string, unknown>) {
  if (!commandDevice.value || !overview.value) return
  const target = overview.value.devices.find((item) => item.id === commandDevice.value?.id)
  if (target) {
    target.state = state
  }
}

async function runScene(scene: Scene) {
  runningSceneId.value = scene.id
  try {
    const result = await sceneApi.run(scene.id)
    runSceneName.value = scene.name
    runResults.value = result.results
    runVisible.value = true
    const target = overview.value?.scenes.find((item) => item.id === scene.id)
    if (target) {
      target.lastRunAt = Date.now()
    }
  } finally {
    runningSceneId.value = null
  }
}

onMounted(load)
</script>

<style scoped>
.card-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
}

.device-list,
.scene-list,
.audit-list {
  display: flex;
  flex-direction: column;
}

.device-row,
.scene-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 4px;
  border-bottom: 1px solid var(--m3-surface-container-high);
}

.device-row:last-child,
.scene-row:last-child,
.audit-row:last-child {
  border-bottom: none;
}

.device-icon,
.scene-icon {
  width: 38px;
  height: 38px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  flex: none;
  font-size: 18px;
  background: var(--m3-surface-container);
  color: var(--m3-on-surface-variant);
}

.scene-icon {
  background: var(--m3-primary-container);
  color: var(--m3-on-primary-container);
}

.device-info,
.scene-info {
  flex: 1;
  min-width: 0;
}

.device-name,
.scene-name {
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.camera-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 12px;
}

.camera-mini {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 6px;
  padding: 16px;
  border-radius: var(--m3-radius-lg);
  background: var(--m3-surface-container);
}

.camera-mini-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  width: 100%;
}

.camera-name {
  font-weight: 600;
}

.audit-row {
  display: grid;
  grid-template-columns: minmax(120px, 1fr) minmax(0, 2fr) auto;
  gap: 16px;
  align-items: center;
  padding: 14px 4px;
  border-bottom: 1px solid var(--m3-surface-container-high);
}

.audit-action {
  font-weight: 600;
}

.audit-meta {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.audit-time {
  white-space: nowrap;
}

.run-results {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.run-result-row {
  display: flex;
  align-items: flex-start;
  gap: 12px;
}

.run-result-info {
  min-width: 0;
}

.run-device {
  font-weight: 500;
}

@media (max-width: 720px) {
  .audit-row {
    grid-template-columns: 1fr auto;
  }

  .audit-meta {
    grid-column: 1 / -1;
    order: 3;
  }
}
</style>
