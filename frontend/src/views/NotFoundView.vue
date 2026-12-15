<template>
  <div class="not-found">
    <div class="code m3-display">404</div>
    <p class="m3-body text-muted">页面不存在或已被移除</p>
    <el-button type="primary" @click="router.push('/')">回到仪表盘</el-button>
  </div>
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router'

const router = useRouter()
</script>

<style scoped>
.not-found {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  background: var(--m3-surface);
}

.code {
  color: var(--m3-primary);
  font-size: 72px;
}

.not-found p {
  margin: 0 0 12px;
}
</style>
