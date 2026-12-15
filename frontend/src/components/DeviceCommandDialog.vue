<template>
  <el-dialog
    :model-value="modelValue"
    :title="device ? `发送指令 · ${device.name}` : '发送指令'"
    width="560px"
    @update:model-value="onVisibleChange"
  >
    <template v-if="device">
      <div class="device-meta">
        <div class="meta-row">
          <span class="m3-label text-dim">设备标识</span>
          <span class="mono">{{ device.identifier }}</span>
        </div>
        <div class="meta-row">
          <span class="m3-label text-dim">当前状态</span>
          <pre class="state-box mono">{{ prettyJson(device.state) }}</pre>
        </div>
      </div>

      <div v-if="presets.length" class="preset-row">
        <span class="m3-label text-dim">快捷指令</span>
        <el-button
          v-for="preset in presets"
          :key="preset.label"
          size="small"
          @click="commandText = prettyJson(preset.value)"
        >
          {{ preset.label }}
        </el-button>
      </div>

      <div class="editor-label m3-label text-muted">指令内容（JSON 对象）</div>
      <el-input
        v-model="commandText"
        type="textarea"
        :rows="6"
        class="mono"
        placeholder='{"power": "on"}'
        @input="error = ''"
      />
      <div v-if="error" class="error-text m3-label">{{ error }}</div>
      <div class="hint m3-label text-dim">
        指令通过 MQTT 发布到主题前缀/{{ device.identifier }}/set，设备在线时才会生效。
      </div>
    </template>

    <template #footer>
      <el-button @click="close">取消</el-button>
      <el-button type="primary" :loading="sending" @click="send">发送</el-button>
    </template>
  </el-dialog>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { deviceApi } from '@/api/device'
import type { Device } from '@/types'
import { prettyJson } from '@/utils/format'

const props = defineProps<{
  modelValue: boolean
  device: Device | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'success', state: Record<string, unknown>): void
}>()

const commandText = ref('')
const error = ref('')
const sending = ref(false)

const presets = computed(() => {
  if (!props.device) return []
  if (props.device.category === 'LIGHT') {
    return [
      { label: '开灯', value: { power: 'on' } },
      { label: '关灯', value: { power: 'off' } },
      { label: '亮度 50%', value: { power: 'on', brightness: 50 } }
    ]
  }
  if (props.device.category === 'SWITCH') {
    return [
      { label: '打开', value: { power: 'on' } },
      { label: '关闭', value: { power: 'off' } }
    ]
  }
  return []
})

watch(
  () => [props.modelValue, props.device?.id] as const,
  ([visible]) => {
    if (!visible) return
    error.value = ''
    commandText.value = props.device?.category === 'SENSOR' ? prettyJson({ refresh: true }) : ''
  }
)

function onVisibleChange(value: boolean) {
  emit('update:modelValue', value)
}

function close() {
  emit('update:modelValue', false)
}

function parseCommand(): Record<string, unknown> | null {
  const text = commandText.value.trim()
  if (!text) {
    error.value = '请输入 JSON 格式的指令'
    return null
  }
  let parsed: unknown
  try {
    parsed = JSON.parse(text)
  } catch {
    error.value = '指令不是合法的 JSON'
    return null
  }
  if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
    error.value = '指令必须是一个 JSON 对象'
    return null
  }
  if (Object.keys(parsed as Record<string, unknown>).length === 0) {
    error.value = '指令不能为空对象'
    return null
  }
  return parsed as Record<string, unknown>
}

async function send() {
  if (!props.device) return
  const command = parseCommand()
  if (!command) return

  sending.value = true
  try {
    const result = await deviceApi.command(props.device.id, command)
    ElMessage.success(result.message || '指令已下发')
    emit('success', result.state)
    close()
  } catch {
    // 错误提示由 request 拦截器统一处理
  } finally {
    sending.value = false
  }
}
</script>

<style scoped>
.device-meta {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-bottom: 16px;
}

.meta-row {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.state-box {
  margin: 0;
  padding: 12px;
  border-radius: var(--m3-radius-md);
  background: var(--m3-surface-container);
  font-size: 12px;
  max-height: 140px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
}

.preset-row {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.editor-label {
  margin-bottom: 6px;
}

.error-text {
  color: var(--m3-error);
  margin-top: 6px;
}

.hint {
  margin-top: 8px;
  line-height: 1.5;
}
</style>
