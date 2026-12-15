<template>
  <div class="page-stack">
    <PageHeader title="场景" subtitle="把多个设备指令组合成一键联动">
      <el-button :icon="Refresh" @click="load">刷新</el-button>
      <el-button v-if="auth.isAdmin" type="primary" :icon="Plus" @click="openCreate">
        新建场景
      </el-button>
    </PageHeader>

    <section v-if="loading || scenes.length" v-loading="loading" class="scene-grid">
      <article v-for="scene in scenes" :key="scene.id" class="m3-card scene-card">
        <div class="scene-head">
          <div class="scene-title">
            <span class="scene-icon">
              <el-icon><MagicStick /></el-icon>
            </span>
            <div class="scene-title-text">
              <div class="scene-name">{{ scene.name }}</div>
              <div class="m3-label text-dim">{{ scene.actions.length }} 个动作</div>
            </div>
          </div>
          <StatusChip
            :status="scene.enabled === 1 ? 'ENABLED' : 'DISABLED'"
            :text="scene.enabled === 1 ? '已启用' : '已禁用'"
          />
        </div>

        <p v-if="scene.description" class="m3-body text-muted scene-desc">{{ scene.description }}</p>

        <div class="action-list">
          <div v-for="(action, index) in scene.actions" :key="index" class="action-row">
            <div class="action-device">{{ action.deviceName || `设备 #${action.deviceId}` }}</div>
            <code class="action-command mono">{{ compactJson(action.command) }}</code>
          </div>
        </div>

        <div class="m3-label text-dim">最近执行：{{ relativeTime(scene.lastRunAt) }}</div>

        <div class="scene-actions">
          <el-button
            type="primary"
            size="small"
            :loading="runningId === scene.id"
            :disabled="scene.enabled !== 1"
            @click="runScene(scene)"
          >
            执行场景
          </el-button>
          <template v-if="auth.isAdmin">
            <el-button size="small" @click="openEdit(scene)">编辑</el-button>
            <el-button size="small" type="danger" text @click="removeScene(scene)">删除</el-button>
          </template>
        </div>
      </article>
    </section>

    <section v-else class="m3-card">
      <EmptyState
        :icon="MagicStick"
        title="还没有场景"
        description="把开灯、开开关等多个设备指令组合成「回家模式」「离家模式」等场景，一键执行。"
      >
        <el-button v-if="auth.isAdmin" type="primary" :icon="Plus" @click="openCreate">
          新建场景
        </el-button>
      </EmptyState>
    </section>

    <!-- 创建 / 编辑场景 -->
    <el-dialog v-model="dialogVisible" :title="editing ? '编辑场景' : '新建场景'" width="680px">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <div class="form-grid">
          <el-form-item label="场景名称" prop="name">
            <el-input v-model="form.name" maxlength="64" placeholder="例如：回家模式" />
          </el-form-item>
          <el-form-item label="图标" prop="icon">
            <el-input v-model="form.icon" maxlength="32" placeholder="MagicStick" />
          </el-form-item>
        </div>
        <el-form-item label="描述" prop="description">
          <el-input v-model="form.description" maxlength="128" placeholder="可选" />
        </el-form-item>
        <el-form-item label="启用场景">
          <el-switch v-model="form.enabled" />
        </el-form-item>

        <div class="actions-head">
          <div>
            <div class="m3-label text-muted actions-title">动作列表（按顺序执行，最多 20 个）</div>
            <div class="m3-label text-dim">指令为 JSON 对象，例如 {"power": "on"}</div>
          </div>
          <el-button size="small" :icon="Plus" :disabled="form.actions.length >= 20" @click="addAction">
            添加动作
          </el-button>
        </div>

        <div v-if="form.actions.length" class="action-editor-list">
          <div v-for="(action, index) in form.actions" :key="index" class="action-editor-row">
            <div class="action-editor-index m3-label text-dim">{{ index + 1 }}</div>
            <div class="action-editor-fields">
              <el-select v-model="action.deviceId" placeholder="选择设备" style="width: 100%">
                <el-option
                  v-for="device in devices"
                  :key="device.id"
                  :label="deviceOptionLabel(device)"
                  :value="device.id"
                />
              </el-select>
              <el-input
                v-model="action.command"
                maxlength="4096"
                class="mono"
                placeholder='{"power": "on"}'
              />
            </div>
            <el-button text type="danger" size="small" @click="removeAction(index)">移除</el-button>
          </div>
        </div>
        <div v-else class="no-action m3-label text-dim">还没有动作，请点击「添加动作」。</div>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveScene">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="runVisible" :title="`场景执行结果 · ${runSceneName}`" width="480px">
      <div class="run-results">
        <div v-for="(item, index) in runResults" :key="index" class="run-result-row">
          <StatusChip
            :status="item.success ? 'ONLINE' : 'OFFLINE'"
            :text="item.success ? '成功' : '失败'"
          />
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
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { MagicStick, Plus, Refresh } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusChip from '@/components/StatusChip.vue'
import EmptyState from '@/components/EmptyState.vue'
import { sceneApi } from '@/api/scene'
import { deviceApi } from '@/api/device'
import { useAuthStore } from '@/stores/auth'
import type { Device, Scene, SceneRunResult } from '@/types'
import { compactJson, relativeTime } from '@/utils/format'

interface ActionForm {
  deviceId: number | undefined
  command: string
}

const auth = useAuthStore()

const scenes = ref<Scene[]>([])
const devices = ref<Device[]>([])
const loading = ref(false)

const dialogVisible = ref(false)
const saving = ref(false)
const editing = ref<Scene | null>(null)
const formRef = ref<FormInstance>()
const form = reactive({
  name: '',
  icon: 'MagicStick',
  description: '',
  enabled: true,
  actions: [] as ActionForm[]
})

const rules: FormRules = {
  name: [
    { required: true, message: '请输入场景名称', trigger: 'blur' },
    { max: 64, message: '场景名称最长 64 位', trigger: 'blur' }
  ]
}

const runningId = ref<number | null>(null)
const runVisible = ref(false)
const runSceneName = ref('')
const runResults = ref<SceneRunResult[]>([])

function deviceOptionLabel(device: Device): string {
  const room = device.roomName ? ` · ${device.roomName}` : ''
  const disabled = device.enabled === 1 ? '' : '（已禁用）'
  return `${device.name}${room}${disabled}`
}

async function load() {
  loading.value = true
  try {
    const [sceneList, deviceList] = await Promise.all([sceneApi.list(), deviceApi.list()])
    scenes.value = sceneList
    devices.value = deviceList
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editing.value = null
  Object.assign(form, {
    name: '',
    icon: 'MagicStick',
    description: '',
    enabled: true,
    actions: [{ deviceId: undefined, command: '{"power": "on"}' }]
  })
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

function openEdit(scene: Scene) {
  editing.value = scene
  Object.assign(form, {
    name: scene.name,
    icon: scene.icon || 'MagicStick',
    description: scene.description || '',
    enabled: scene.enabled === 1,
    actions: scene.actions.map((action) => ({
      deviceId: action.deviceId,
      command: compactJson(action.command)
    }))
  })
  dialogVisible.value = true
  formRef.value?.clearValidate()
}

function addAction() {
  if (form.actions.length >= 20) {
    ElMessage.warning('动作最多 20 个')
    return
  }
  if (devices.value.length === 0) {
    ElMessage.warning('请先在「设备」页面添加设备')
    return
  }
  form.actions.push({ deviceId: undefined, command: '' })
}

function removeAction(index: number) {
  form.actions.splice(index, 1)
}

function parseActionCommand(text: string): Record<string, unknown> | null {
  const trimmed = text.trim()
  if (!trimmed) return null
  try {
    const parsed = JSON.parse(trimmed)
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) return null
    if (Object.keys(parsed as Record<string, unknown>).length === 0) return null
    return parsed as Record<string, unknown>
  } catch {
    return null
  }
}

async function saveScene() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  if (form.actions.length === 0) {
    ElMessage.warning('请至少添加一个动作')
    return
  }
  const actions: Array<{ deviceId: number; command: Record<string, unknown> }> = []
  for (let i = 0; i < form.actions.length; i++) {
    const action = form.actions[i]
    if (!action.deviceId) {
      ElMessage.warning(`第 ${i + 1} 个动作还没有选择设备`)
      return
    }
    const command = parseActionCommand(action.command)
    if (!command) {
      ElMessage.warning(`第 ${i + 1} 个动作的指令不是合法的非空 JSON 对象`)
      return
    }
    actions.push({ deviceId: action.deviceId, command })
  }

  saving.value = true
  try {
    const payload = {
      name: form.name.trim(),
      icon: form.icon.trim() || undefined,
      description: form.description.trim(),
      enabled: form.enabled,
      actions
    }
    if (editing.value) {
      await sceneApi.update(editing.value.id, payload)
      ElMessage.success('场景已更新')
    } else {
      await sceneApi.create(payload)
      ElMessage.success('场景已创建')
    }
    dialogVisible.value = false
    await load()
  } finally {
    saving.value = false
  }
}

async function removeScene(scene: Scene) {
  try {
    await ElMessageBox.confirm(
      `删除后不可恢复，确定删除场景「${scene.name}」吗？`,
      '删除场景',
      { type: 'warning', confirmButtonText: '删除', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  await sceneApi.remove(scene.id)
  ElMessage.success('场景已删除')
  await load()
}

async function runScene(scene: Scene) {
  runningId.value = scene.id
  try {
    const result = await sceneApi.run(scene.id)
    runSceneName.value = scene.name
    runResults.value = result.results
    runVisible.value = true
    const target = scenes.value.find((item) => item.id === scene.id)
    if (target) {
      target.lastRunAt = Date.now()
    }
  } finally {
    runningId.value = null
  }
}

onMounted(load)
</script>

<style scoped>
.scene-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(340px, 1fr));
  gap: 16px;
  min-height: 120px;
}

.scene-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 20px;
}

.scene-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 10px;
}

.scene-title {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.scene-icon {
  width: 40px;
  height: 40px;
  border-radius: 12px;
  background: var(--m3-primary-container);
  color: var(--m3-on-primary-container);
  display: grid;
  place-items: center;
  font-size: 20px;
  flex: none;
}

.scene-name {
  font-weight: 600;
}

.scene-desc {
  margin: 0;
  line-height: 1.5;
}

.action-list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  max-height: 160px;
  overflow: auto;
  padding: 10px;
  border-radius: var(--m3-radius-md);
  background: var(--m3-surface-container);
}

.action-row {
  display: flex;
  align-items: baseline;
  gap: 8px;
  flex-wrap: wrap;
}

.action-device {
  font-size: 13px;
  font-weight: 500;
}

.action-command {
  font-size: 12px;
  color: var(--m3-on-surface-variant);
  word-break: break-all;
}

.scene-actions {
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

.actions-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 12px;
  margin: 8px 0 12px;
}

.actions-title {
  color: var(--m3-on-surface-variant);
  margin-bottom: 2px;
}

.action-editor-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.action-editor-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.action-editor-index {
  width: 20px;
  height: 32px;
  display: grid;
  place-items: center;
  flex: none;
}

.action-editor-fields {
  flex: 1;
  min-width: 0;
  display: grid;
  grid-template-columns: 1fr 1.2fr;
  gap: 10px;
}

.no-action {
  padding: 18px;
  text-align: center;
  border: 1px dashed var(--m3-outline-variant);
  border-radius: var(--m3-radius-md);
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

@media (max-width: 620px) {
  .form-grid,
  .action-editor-fields {
    grid-template-columns: 1fr;
  }
}
</style>
