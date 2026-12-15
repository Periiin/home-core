<template>
  <span class="status-chip" :class="`status-chip--${tone}`">{{ label }}</span>
</template>

<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{
  status: string
  text?: string
}>()

const statusMap: Record<string, { tone: string; label: string }> = {
  ONLINE: { tone: 'success', label: '在线' },
  OFFLINE: { tone: 'error', label: '离线' },
  UNKNOWN: { tone: 'neutral', label: '未知' },
  ACTIVE: { tone: 'success', label: '启用' },
  DISABLED: { tone: 'neutral', label: '禁用' },
  ENABLED: { tone: 'success', label: '已启用' },
  CONNECTED: { tone: 'success', label: '已连接' },
  DISCONNECTED: { tone: 'error', label: '未连接' }
}

const meta = computed(() => statusMap[props.status] ?? { tone: 'neutral', label: props.status })
const tone = computed(() => meta.value.tone)
const label = computed(() => props.text ?? meta.value.label)
</script>
