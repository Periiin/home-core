<template>
  <div class="page-stack">
    <PageHeader title="审计日志" subtitle="登录、设备控制、配置变更与敏感操作记录">
      <el-button :icon="Refresh" @click="load(1)">刷新</el-button>
    </PageHeader>

    <section class="m3-card">
      <div class="toolbar table-toolbar">
        <el-input
          v-model="username"
          placeholder="按用户名筛选"
          clearable
          style="max-width: 200px"
          @keyup.enter="load(1)"
          @clear="load(1)"
        />
        <el-input
          v-model="action"
          placeholder="按动作筛选，如 DEVICE_COMMAND"
          clearable
          style="max-width: 280px"
          @keyup.enter="load(1)"
          @clear="load(1)"
        />
        <el-button @click="load(1)">搜索</el-button>
        <el-button text @click="reset">重置</el-button>
        <div class="spacer"></div>
        <span class="m3-label text-dim">共 {{ total }} 条</span>
      </div>

      <el-table v-loading="loading" :data="logs">
        <el-table-column label="时间" width="170">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="用户" width="130">
          <template #default="{ row }">{{ row.username || '系统' }}</template>
        </el-table-column>
        <el-table-column label="动作" width="170">
          <template #default="{ row }">
            <span class="action-text">{{ actionLabel(row.action) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="对象" width="140">
          <template #default="{ row }">
            {{ targetLabel(row.targetType) }}<template v-if="row.targetId"> #{{ row.targetId }}</template>
          </template>
        </el-table-column>
        <el-table-column label="IP" width="140">
          <template #default="{ row }">
            <span class="mono m3-label">{{ row.ip || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="详情" min-width="220">
          <template #default="{ row }">
            <el-tooltip v-if="row.detail" :content="row.detail" placement="top">
              <span class="detail-text m3-label text-muted">{{ row.detail }}</span>
            </el-tooltip>
            <span v-else class="m3-label text-dim">—</span>
          </template>
        </el-table-column>
      </el-table>

      <div class="pager">
        <el-pagination
          v-model:current-page="page"
          :page-size="size"
          :total="total"
          layout="prev, pager, next"
          @current-change="load"
        />
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Refresh } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import { auditApi } from '@/api/audit'
import type { AuditLog } from '@/types'
import { formatTime } from '@/utils/format'
import { actionLabel, targetLabel } from '@/utils/labels'

const logs = ref<AuditLog[]>([])
const total = ref(0)
const page = ref(1)
const size = 20
const action = ref('')
const username = ref('')
const loading = ref(false)

async function load(targetPage = page.value) {
  page.value = targetPage
  loading.value = true
  try {
    const result = await auditApi.page({
      page: page.value,
      size,
      action: action.value.trim() || undefined,
      username: username.value.trim() || undefined
    })
    logs.value = result.list
    total.value = result.total
  } finally {
    loading.value = false
  }
}

function reset() {
  action.value = ''
  username.value = ''
  load(1)
}

onMounted(() => load(1))
</script>

<style scoped>
.table-toolbar {
  margin-bottom: 16px;
}

.action-text {
  font-weight: 500;
}

.detail-text {
  display: inline-block;
  max-width: 100%;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}
</style>
