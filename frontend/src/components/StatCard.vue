<template>
  <div class="m3-card stat-card">
    <div
      class="stat-icon"
      :style="{
        background: `var(--m3-${tone}-container)`,
        color: `var(--m3-on-${tone}-container)`
      }"
    >
      <el-icon><component :is="icon" /></el-icon>
    </div>
    <div class="stat-body">
      <div class="m3-label text-muted">{{ label }}</div>
      <div class="stat-value">{{ value }}</div>
      <div v-if="hint" class="m3-label text-dim stat-hint">{{ hint }}</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import type { Component } from 'vue'

withDefaults(defineProps<{
  icon: Component
  label: string
  value: string | number
  hint?: string
  tone?: 'primary' | 'tertiary' | 'success' | 'warning' | 'info'
}>(), {
  tone: 'primary',
  hint: ''
})
</script>

<style scoped>
.stat-card {
  display: flex;
  align-items: flex-start;
  gap: 16px;
  padding: 20px;
}

.stat-icon {
  width: 48px;
  height: 48px;
  border-radius: 16px;
  display: grid;
  place-items: center;
  font-size: 24px;
  flex: none;
}

.stat-body {
  min-width: 0;
}

.stat-value {
  font-size: 30px;
  line-height: 1.15;
  font-weight: 700;
  letter-spacing: -0.5px;
  margin-top: 2px;
}

.stat-hint {
  margin-top: 4px;
}
</style>
