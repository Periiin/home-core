<template>
  <div class="page-stack">
    <PageHeader title="用户管理" subtitle="账号、角色与状态管理">
      <el-button type="primary" :icon="Plus" @click="openCreate">新建用户</el-button>
    </PageHeader>

    <section class="m3-card">
      <div class="toolbar table-toolbar">
        <el-input
          v-model="keyword"
          placeholder="搜索用户名或显示名"
          clearable
          style="max-width: 280px"
          @keyup.enter="load(1)"
          @clear="load(1)"
        >
          <template #prefix>
            <el-icon><Search /></el-icon>
          </template>
        </el-input>
        <el-button @click="load(1)">搜索</el-button>
        <div class="spacer"></div>
        <span class="m3-label text-dim">共 {{ total }} 个用户</span>
      </div>

      <el-table v-loading="loading" :data="users">
        <el-table-column label="用户" min-width="180">
          <template #default="{ row }">
            <div class="user-cell">
              <span class="mini-avatar">{{ (row.displayName || row.username).slice(0, 1).toUpperCase() }}</span>
              <div>
                <div class="user-name">{{ row.displayName || row.username }}</div>
                <div class="m3-label text-dim">@{{ row.username }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="角色" width="100">
          <template #default="{ row }">
            <el-tag :type="row.role === 'ADMIN' ? 'warning' : 'info'" effect="light" round>
              {{ row.role === 'ADMIN' ? '管理员' : '普通用户' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <StatusChip :status="row.status" />
          </template>
        </el-table-column>
        <el-table-column label="最近登录" width="160">
          <template #default="{ row }">{{ formatTime(row.lastLoginAt) }}</template>
        </el-table-column>
        <el-table-column label="创建时间" width="160">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="230">
          <template #default="{ row }">
            <el-button text size="small" @click="openEdit(row)">编辑</el-button>
            <el-button text size="small" @click="toggleStatus(row)">
              {{ row.status === 'ACTIVE' ? '禁用' : '启用' }}
            </el-button>
            <el-dropdown trigger="click" @command="(command: string) => handleCommand(command, row)">
              <el-button text size="small">
                更多<el-icon class="more-icon"><ArrowDown /></el-icon>
              </el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="reset">重置密码</el-dropdown-item>
                  <el-dropdown-item command="delete" divided>删除</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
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

    <el-dialog v-model="dialogVisible" :title="editing ? '编辑用户' : '新建用户'" width="480px">
      <el-form ref="formRef" :model="form" :rules="rules" label-position="top">
        <el-form-item label="用户名" prop="username">
          <el-input v-model="form.username" :disabled="!!editing" placeholder="字母、数字、下划线或短横线" />
        </el-form-item>
        <el-form-item v-if="!editing" label="初始密码" prop="password">
          <el-input v-model="form.password" type="password" show-password placeholder="至少 8 位" />
        </el-form-item>
        <el-form-item label="显示名" prop="displayName">
          <el-input v-model="form.displayName" maxlength="32" placeholder="可选" />
        </el-form-item>
        <el-form-item label="角色" prop="role">
          <el-select v-model="form.role" style="width: 100%">
            <el-option label="普通用户" value="USER" />
            <el-option label="管理员" value="ADMIN" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="passwordVisible" title="新密码" width="420px">
      <p class="m3-body text-muted">请立即保存并告知用户，关闭后将无法再次查看。</p>
      <div class="password-box mono">{{ newPassword }}</div>
      <template #footer>
        <el-button @click="passwordVisible = false">关闭</el-button>
        <el-button type="primary" @click="copyPassword">复制</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { ArrowDown, Plus, Search } from '@element-plus/icons-vue'
import PageHeader from '@/components/PageHeader.vue'
import StatusChip from '@/components/StatusChip.vue'
import { userApi } from '@/api/user'
import type { Role, User } from '@/types'
import { copyText, formatTime } from '@/utils/format'

interface UserForm {
  username: string
  password: string
  displayName: string
  role: Role
}

const users = ref<User[]>([])
const total = ref(0)
const page = ref(1)
const size = 20
const keyword = ref('')
const loading = ref(false)

const dialogVisible = ref(false)
const saving = ref(false)
const editing = ref<User | null>(null)
const formRef = ref<FormInstance>()
const form = reactive<UserForm>(emptyForm())

const passwordVisible = ref(false)
const newPassword = ref('')

const rules = computed<FormRules>(() => ({
  username: [
    { required: true, message: '请输入用户名', trigger: 'blur' },
    { min: 3, max: 32, message: '用户名长度需为 3-32 位', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_-]+$/, message: '只能包含字母、数字、下划线和短横线', trigger: 'blur' }
  ],
  password: editing.value
    ? []
    : [
        { required: true, message: '请输入初始密码', trigger: 'blur' },
        { min: 8, max: 64, message: '密码长度需为 8-64 位', trigger: 'blur' }
      ],
  role: [{ required: true, message: '请选择角色', trigger: 'change' }]
}))

function emptyForm(): UserForm {
  return {
    username: '',
    password: '',
    displayName: '',
    role: 'USER'
  }
}

async function load(targetPage = page.value) {
  page.value = targetPage
  loading.value = true
  try {
    const result = await userApi.page({
      page: page.value,
      size,
      keyword: keyword.value || undefined
    })
    users.value = result.list
    total.value = result.total
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editing.value = null
  Object.assign(form, emptyForm())
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

function openEdit(user: User) {
  editing.value = user
  Object.assign(form, {
    username: user.username,
    password: '',
    displayName: user.displayName ?? '',
    role: user.role
  })
  dialogVisible.value = true
  nextTick(() => formRef.value?.clearValidate())
}

async function save() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  saving.value = true
  try {
    if (editing.value) {
      await userApi.update(editing.value.id, {
        displayName: form.displayName.trim(),
        role: form.role
      })
      ElMessage.success('用户已更新')
    } else {
      await userApi.create({
        username: form.username.trim(),
        password: form.password,
        displayName: form.displayName.trim() || undefined,
        role: form.role
      })
      ElMessage.success('用户已创建')
    }
    dialogVisible.value = false
    await load(editing.value ? page.value : 1)
  } finally {
    saving.value = false
  }
}

async function toggleStatus(user: User) {
  const nextStatus = user.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  try {
    await ElMessageBox.confirm(
      `确定要${nextStatus === 'ACTIVE' ? '启用' : '禁用'}用户 ${user.username} 吗？`,
      '修改状态',
      { type: 'warning' }
    )
  } catch {
    return
  }
  await userApi.updateStatus(user.id, nextStatus)
  ElMessage.success(nextStatus === 'ACTIVE' ? '已启用' : '已禁用')
  await load()
}

async function resetPassword(user: User) {
  try {
    await ElMessageBox.confirm(
      `确定要重置用户 ${user.username} 的密码吗？`,
      '重置密码',
      { type: 'warning' }
    )
  } catch {
    return
  }
  const result = await userApi.resetPassword(user.id)
  newPassword.value = result.password
  passwordVisible.value = true
}

async function remove(user: User) {
  try {
    await ElMessageBox.confirm(
      `删除后不可恢复，确定删除用户 ${user.username} 吗？`,
      '删除用户',
      { type: 'warning', confirmButtonText: '删除', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  await userApi.remove(user.id)
  ElMessage.success('用户已删除')
  await load()
}

function handleCommand(command: string, user: User) {
  if (command === 'reset') {
    resetPassword(user)
  } else if (command === 'delete') {
    remove(user)
  }
}

async function copyPassword() {
  await copyText(newPassword.value)
  ElMessage.success('已复制')
}

onMounted(() => load(1))
</script>

<style scoped>
.table-toolbar {
  margin-bottom: 16px;
}

.user-cell {
  display: flex;
  align-items: center;
  gap: 12px;
}

.mini-avatar {
  width: 36px;
  height: 36px;
  border-radius: 12px;
  background: var(--m3-secondary-container);
  color: var(--m3-on-secondary-container);
  display: grid;
  place-items: center;
  font-weight: 700;
  flex: none;
}

.user-name {
  font-weight: 500;
}

.more-icon {
  margin-left: 2px;
  font-size: 11px;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 16px;
}

.password-box {
  margin-top: 16px;
  padding: 16px;
  border-radius: var(--m3-radius-lg);
  background: var(--m3-surface-container);
  font-size: 18px;
  letter-spacing: 1px;
  text-align: center;
}
</style>
