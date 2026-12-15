<template>
  <div class="page-stack">
    <PageHeader title="设备" subtitle="按房间管理 MQTT 设备，在线查看状态并下发指令">
      <el-button :icon="Refresh" @click="load">刷新</el-button>
      <el-button v-if="auth.isAdmin" @click="openRoomDialog">房间管理</el-button>
      <el-button v-if="auth.isAdmin" type="primary" :icon="Plus" @click="openCreate">
        添加设备
      </el-button>
    </PageHeader>

    <section class="m3-card">
      <div class="toolbar table-toolbar">
        <el-select
          v-model="filters.roomId"
          placeholder="全部房间"
          clearable
          style="width: 160px"
          @change="loadDevices"
        >
          <el-option v-for="room in rooms" :key="room.id" :label="room.name" :value="room.id" />
        </el-select>
        <el-select
          v-model="filters.category"
          placeholder="全部分类"
          clearable
          style="width: 140px"
          @change="loadDevices"
        >
          <el-option
            v-for="item in categoryOptions"
            :key="item.value"
            :label="item.label"
            :value="item.value"
          />
        </el-select>
        <el-input
          v-model="filters.keyword"
          placeholder="搜索设备名称或标识"
          clearable
          style="max-width: 240px"
          @keyup.enter="loadDevices"
          @clear="loadDevices"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
        <el-button @click="loadDevices">搜索</el-button>
        <el-button text @click="resetFilters">重置</el-button>
        <div class="spacer"></div>
        <span class="m3-label text-dim">共 {{ devices.length }} 个设备</span>
      </div>

      <el-table v-if="loading || devices.length" v-loading="loading" :data="devices">
        <el-table-column label="设备" min-width="220">
          <template #default="{ row }">
            <div class="device-cell">
              <span class="device-icon">
                <el-icon><component :is="categoryIcon(row.category)" /></el-icon>
              </span>
              <div class="device-cell-text">
                <div class="device-name">{{ row.name }}</div>
                <div class="m3-label text-dim mono">{{ row.identifier }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="房间" width="110">
          <template #default="{ row }">{{ row.roomName || '—' }}</template>
        </el-table-column>
        <el-table-column label="分类" width="90">
          <template #default="{ row }">
            <el-tag effect="light" round>{{ categoryLabel(row.category) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="140">
          <template #default="{ row }">
            <div class="status-cell">
              <StatusChip :status="row.online === 1 ? 'ONLINE' : 'OFFLINE'" />
              <el-tag v-if="row.enabled !== 1" type="info" effect="plain" round size="small">已禁用</el-tag>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="当前状态" min-width="190">
          <template #default="{ row }">
            <el-tooltip :content="compactJson(row.state)" placement="top" :show-after="300">
              <span class="state-text mono m3-label text-muted">{{ compactJson(row.state) }}</span>
            </el-tooltip>
          </template>
        </el-table-column>
        <el-table-column label="最近上报" width="120">
          <template #default="{ row }">{{ relativeTime(row.lastSeenAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="210">
          <template #default="{ row }">
            <el-button text size="small" :disabled="row.enabled !== 1" @click="openCommand(row)">
              控制
            </el-button>
            <template v-if="auth.isAdmin">
              <el-button text size="small" @click="openEdit(row)">编辑</el-button>
              <el-button text size="small" type="danger" @click="removeDevice(row)">删除</el-button>
            </template>
          </template>
        </el-table-column>
      </el-table>

      <EmptyState
        v-else
        :icon="Monitor"
        title="还没有设备"
        description="管理员可以先把设备添加到房间，设备通过 MQTT 上报状态后即可在这里看到在线情况并发送指令。"
      >
        <el-button v-if="auth.isAdmin" type="primary" :icon="Plus" @click="openCreate">
          添加设备
        </el-button>
      </EmptyState>
    </section>

    <!-- 设备创建 / 编辑 -->
    <el-dialog v-model="dialogVisible" :title="editing ? '编辑设备' : '添加设备'" width="560px">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <div class="form-grid">
          <el-form-item label="房间" prop="roomId">
            <el-select v-model="form.roomId" placeholder="可不选" clearable style="width: 100%">
              <el-option v-for="room in rooms" :key="room.id" :label="room.name" :value="room.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="分类" prop="category">
            <el-select v-model="form.category" style="width: 100%">
              <el-option
                v-for="item in categoryOptions"
                :key="item.value"
                :label="item.label"
                :value="item.value"
              />
            </el-select>
          </el-form-item>
        </div>
        <el-form-item label="设备名称" prop="name">
          <el-input v-model="form.name" maxlength="64" placeholder="例如：客厅主灯" />
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="协议" prop="protocol">
            <el-input v-model="form.protocol" maxlength="32" placeholder="MQTT" />
          </el-form-item>
          <el-form-item label="设备标识" prop="identifier">
            <el-input v-model="form.identifier" maxlength="64" placeholder="livingroom/light" />
          </el-form-item>
        </div>
        <div class="field-hint m3-label text-muted">
          设备状态主题：<span class="mono">主题前缀/{{ form.identifier || 'device-id' }}/state</span>，
          指令主题：<span class="mono">主题前缀/{{ form.identifier || 'device-id' }}/set</span>。
          标识只能包含字母、数字、斜杠、下划线和短横线。
        </div>
        <div class="form-grid switch-grid">
          <el-form-item label="启用设备">
            <el-switch v-model="form.enabled" />
          </el-form-item>
          <el-form-item label="备注" prop="remark">
            <el-input v-model="form.remark" maxlength="128" placeholder="可选" />
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveDevice">保存</el-button>
      </template>
    </el-dialog>

    <!-- 房间管理 -->
    <el-dialog v-model="roomDialogVisible" title="房间管理" width="680px" @closed="resetRoomForm">
      <p class="m3-label text-muted room-tip">
        房间用于归类设备与摄像头；删除前需先将房间内的设备与摄像头移出。
      </p>
      <div class="room-form">
        <el-input v-model="roomForm.name" maxlength="32" placeholder="房间名称，如：客厅" />
        <el-input v-model="roomForm.icon" maxlength="32" placeholder="图标，如 HomeFilled" />
        <el-input-number
          v-model="roomForm.sortOrder"
          :min="0"
          :max="9999"
          controls-position="right"
          style="width: 130px"
        />
        <el-input v-model="roomForm.remark" maxlength="128" placeholder="备注（可选）" />
        <el-button type="primary" :loading="roomSaving" @click="saveRoom">
          {{ editingRoomId ? '保存修改' : '添加房间' }}
        </el-button>
        <el-button v-if="editingRoomId" @click="resetRoomForm">取消编辑</el-button>
      </div>

      <el-table :data="rooms" size="small">
        <el-table-column label="房间" min-width="130">
          <template #default="{ row }">
            <div class="room-name">{{ row.name }}</div>
            <div class="m3-label text-dim">{{ row.icon }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="sortOrder" label="排序" width="70" />
        <el-table-column label="备注" min-width="130">
          <template #default="{ row }">{{ row.remark || '—' }}</template>
        </el-table-column>
        <el-table-column label="操作" width="130">
          <template #default="{ row }">
            <el-button text size="small" @click="editRoom(row)">编辑</el-button>
            <el-button text size="small" type="danger" @click="removeRoom(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button @click="roomDialogVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <DeviceCommandDialog
      v-model="commandVisible"
      :device="commandDevice"
      @success="onCommandSuccess"
    />
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import type { Component } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { Monitor, Odometer, Plus, Refresh, Search, Sunny, Switch } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusChip from '@/components/StatusChip.vue'
import EmptyState from '@/components/EmptyState.vue'
import DeviceCommandDialog from '@/components/DeviceCommandDialog.vue'
import { deviceApi } from '@/api/device'
import { roomApi } from '@/api/room'
import { useAuthStore } from '@/stores/auth'
import type { Device, DeviceCategory, Room } from '@/types'
import { compactJson, relativeTime } from '@/utils/format'
import { categoryLabel } from '@/utils/labels'

const auth = useAuthStore()

const categoryOptions: Array<{ label: string; value: DeviceCategory }> = [
  { label: '灯光', value: 'LIGHT' },
  { label: '开关', value: 'SWITCH' },
  { label: '传感器', value: 'SENSOR' },
  { label: '其他', value: 'OTHER' }
]

const devices = ref<Device[]>([])
const rooms = ref<Room[]>([])
const loading = ref(false)
const filters = reactive<{ roomId: number | ''; category: DeviceCategory | ''; keyword: string }>({
  roomId: '',
  category: '',
  keyword: ''
})

const dialogVisible = ref(false)
const saving = ref(false)
const editing = ref<Device | null>(null)
const formRef = ref<FormInstance>()
const form = reactive({
  roomId: undefined as number | undefined,
  name: '',
  category: 'LIGHT' as DeviceCategory,
  protocol: 'MQTT',
  identifier: '',
  enabled: true,
  remark: ''
})

const rules: FormRules = {
  name: [
    { required: true, message: '请输入设备名称', trigger: 'blur' },
    { max: 64, message: '设备名称最长 64 位', trigger: 'blur' }
  ],
  category: [{ required: true, message: '请选择设备分类', trigger: 'change' }],
  identifier: [
    { required: true, message: '请输入设备标识', trigger: 'blur' },
    { max: 64, message: '设备标识最长 64 位', trigger: 'blur' },
    {
      pattern: /^[A-Za-z0-9/_-]+$/,
      message: '只能包含字母、数字、斜杠、下划线和短横线',
      trigger: 'blur'
    }
  ]
}

const commandVisible = ref(false)
const commandDevice = ref<Device | null>(null)

const roomDialogVisible = ref(false)
const roomSaving = ref(false)
const editingRoomId = ref<number | null>(null)
const roomForm = reactive({
  name: '',
  icon: 'HomeFilled',
  sortOrder: 0,
  remark: ''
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

async function loadDevices() {
  loading.value = true
  try {
    devices.value = await deviceApi.list({
      roomId: filters.roomId === '' ? undefined : filters.roomId,
      category: filters.category === '' ? undefined : filters.category,
      keyword: filters.keyword.trim() || undefined
    })
  } finally {
    loading.value = false
  }
}

async function loadRooms() {
  rooms.value = await roomApi.list()
}

async function load() {
  await Promise.all([loadDevices(), loadRooms()])
}

function resetFilters() {
  filters.roomId = ''
  filters.category = ''
  filters.keyword = ''
  loadDevices()
}

function openCreate() {
  editing.value = null
  Object.assign(form, {
    roomId: undefined,
    name: '',
    category: 'LIGHT',
    protocol: 'MQTT',
    identifier: '',
    enabled: true,
    remark: ''
  })
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

function openEdit(device: Device) {
  editing.value = device
  Object.assign(form, {
    roomId: device.roomId,
    name: device.name,
    category: device.category,
    protocol: device.protocol || 'MQTT',
    identifier: device.identifier,
    enabled: device.enabled === 1,
    remark: device.remark || ''
  })
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

async function saveDevice() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  saving.value = true
  try {
    const payload = {
      roomId: form.roomId ?? null,
      name: form.name.trim(),
      category: form.category,
      protocol: form.protocol.trim() || 'MQTT',
      identifier: form.identifier.trim().replace(/^\/+|\/+$/g, ''),
      enabled: form.enabled,
      remark: form.remark.trim()
    }
    if (editing.value) {
      await deviceApi.update(editing.value.id, payload)
      ElMessage.success('设备已更新')
    } else {
      await deviceApi.create(payload)
      ElMessage.success('设备已添加')
    }
    dialogVisible.value = false
    await loadDevices()
  } finally {
    saving.value = false
  }
}

async function removeDevice(device: Device) {
  try {
    await ElMessageBox.confirm(
      `删除后不可恢复，确定删除设备「${device.name}」吗？`,
      '删除设备',
      { type: 'warning', confirmButtonText: '删除', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  await deviceApi.remove(device.id)
  ElMessage.success('设备已删除')
  await loadDevices()
}

function openCommand(device: Device) {
  commandDevice.value = device
  commandVisible.value = true
}

function onCommandSuccess(state: Record<string, unknown>) {
  if (!commandDevice.value) return
  const target = devices.value.find((item) => item.id === commandDevice.value?.id)
  if (target) {
    target.state = state
  }
}

function openRoomDialog() {
  resetRoomForm()
  roomDialogVisible.value = true
}

function resetRoomForm() {
  editingRoomId.value = null
  roomForm.name = ''
  roomForm.icon = 'HomeFilled'
  roomForm.sortOrder = rooms.value.length
  roomForm.remark = ''
}

function editRoom(room: Room) {
  editingRoomId.value = room.id
  roomForm.name = room.name
  roomForm.icon = room.icon || 'HomeFilled'
  roomForm.sortOrder = room.sortOrder
  roomForm.remark = room.remark || ''
}

async function saveRoom() {
  const name = roomForm.name.trim()
  if (!name) {
    ElMessage.warning('请输入房间名称')
    return
  }
  roomSaving.value = true
  try {
    const payload = {
      name,
      icon: roomForm.icon.trim() || 'HomeFilled',
      sortOrder: roomForm.sortOrder,
      remark: roomForm.remark.trim()
    }
    if (editingRoomId.value) {
      await roomApi.update(editingRoomId.value, payload)
      ElMessage.success('房间已更新')
    } else {
      await roomApi.create(payload)
      ElMessage.success('房间已添加')
    }
    resetRoomForm()
    await load()
  } finally {
    roomSaving.value = false
  }
}

async function removeRoom(room: Room) {
  try {
    await ElMessageBox.confirm(
      `确定删除房间「${room.name}」吗？房间内仍有设备或摄像头时无法删除。`,
      '删除房间',
      { type: 'warning', confirmButtonText: '删除', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  await roomApi.remove(room.id)
  ElMessage.success('房间已删除')
  if (editingRoomId.value === room.id) {
    resetRoomForm()
  }
  await load()
}

onMounted(load)
</script>

<style scoped>
.table-toolbar {
  margin-bottom: 16px;
}

.device-cell {
  display: flex;
  align-items: center;
  gap: 12px;
}

.device-icon {
  width: 38px;
  height: 38px;
  border-radius: 12px;
  background: var(--m3-surface-container);
  color: var(--m3-on-surface-variant);
  display: grid;
  place-items: center;
  font-size: 18px;
  flex: none;
}

.device-cell-text {
  min-width: 0;
}

.device-name,
.room-name {
  font-weight: 500;
}

.device-cell-text .mono {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.status-cell {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.state-text {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.switch-grid {
  margin-top: 16px;
}

.field-hint {
  margin: -4px 0 16px;
  line-height: 1.6;
}

.room-tip {
  margin: 0 0 14px;
  line-height: 1.5;
}

.room-form {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}

.room-form > .el-input {
  width: 150px;
}

@media (max-width: 620px) {
  .form-grid {
    grid-template-columns: 1fr;
  }

  .room-form > .el-input {
    width: 100%;
  }
}
</style>
