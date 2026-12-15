<template>
  <div class="empty-state">
    <div class="empty-icon">
      <el-icon><component :is="icon" /></el-icon>
    </div>
    <h3 class="m3-title">{{ title }}</h3>
    <p class="m3-body text-muted">{{ description }}</p>
    <div v-if="$slots.default" class="empty-action">
      <slot />
    </div>
  </div>
</template>

<script setup lang="ts">
import type { Component } from 'vue'

withDefaults(defineProps<{
  icon: Component
  title: string
  description?: string
}>(), {
  description: ''
})
</script>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  text-align: center;
  padding: 56px 24px;
  gap: 8px;
}

.empty-icon {
  width: 72px;
  height: 72px;
  border-radius: 24px;
  display: grid;
  place-items: center;
  font-size: 34px;
  background: var(--m3-surface-container);
  color: var(--m3-on-surface-variant);
  margin-bottom: 8px;
}

.empty-state h3 {
  margin: 0;
}

.empty-state p {
  margin: 0;
  max-width: 420px;
}

.empty-action {
  margin-top: 16px;
}
</style>
