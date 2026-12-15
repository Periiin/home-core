<template>
  <div class="page-stack">
    <PageHeader title="个人中心" subtitle="账号信息与登录密码" />

    <div class="grid-2">
      <section class="m3-card">
        <div class="profile-head">
          <div class="profile-avatar">{{ initial }}</div>
          <div>
            <div class="m3-headline">{{ user?.displayName || user?.username }}</div>
            <div class="m3-label text-muted">@{{ user?.username }}</div>
          </div>
        </div>

        <div class="info-grid">
          <div class="info-item">
            <span class="m3-label text-dim">角色</span>
            <div>{{ user?.role === 'ADMIN' ? '管理员' : '普通用户' }}</div>
          </div>
          <div class="info-item">
            <span class="m3-label text-dim">状态</span>
            <div><StatusChip :status="user?.status || 'ACTIVE'" /></div>
          </div>
          <div class="info-item">
            <span class="m3-label text-dim">最近登录</span>
            <div>{{ formatTime(user?.lastLoginAt) }}</div>
          </div>
          <div class="info-item">
            <span class="m3-label text-dim">创建时间</span>
            <div>{{ formatTime(user?.createdAt) }}</div>
          </div>
        </div>

        <div class="perm-note m3-label text-muted">
          <template v-if="user?.role === 'ADMIN'">
            管理员可以管理房间、设备、摄像头、场景、用户与系统设置。
          </template>
          <template v-else>
            普通用户可以查看设备与摄像头画面、发送设备指令、执行场景。
          </template>
        </div>
      </section>

      <section class="m3-card">
        <div class="m3-title">修改密码</div>
        <p class="m3-label text-muted pwd-hint">修改成功后所有会话会失效，需要重新登录。</p>
        <el-form ref="formRef" :model="form" :rules="rules" label-position="top" class="pwd-form">
          <el-form-item label="原密码" prop="oldPassword">
            <el-input v-model="form.oldPassword" type="password" show-password />
          </el-form-item>
          <el-form-item label="新密码" prop="newPassword">
            <el-input v-model="form.newPassword" type="password" show-password placeholder="至少 8 位" />
          </el-form-item>
          <el-form-item label="确认新密码" prop="confirmPassword">
            <el-input v-model="form.confirmPassword" type="password" show-password />
          </el-form-item>
          <el-button type="primary" :loading="saving" @click="save">更新密码</el-button>
        </el-form>
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import PageHeader from '@/components/PageHeader.vue'
import StatusChip from '@/components/StatusChip.vue'
import { authApi } from '@/api/auth'
import { useAuthStore } from '@/stores/auth'
import { formatTime } from '@/utils/format'

const auth = useAuthStore()
const router = useRouter()

const user = computed(() => auth.user)
const initial = computed(() => {
  const name = user.value?.displayName || user.value?.username || '?'
  return name.slice(0, 1).toUpperCase()
})

const formRef = ref<FormInstance>()
const saving = ref(false)
const form = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})

const rules: FormRules = {
  oldPassword: [{ required: true, message: '请输入原密码', trigger: 'blur' }],
  newPassword: [
    { required: true, message: '请输入新密码', trigger: 'blur' },
    { min: 8, max: 64, message: '密码长度需为 8-64 位', trigger: 'blur' }
  ],
  confirmPassword: [
    {
      validator: (_rule, value, callback) => {
        if (!value) {
          callback(new Error('请再次输入新密码'))
        } else if (value !== form.newPassword) {
          callback(new Error('两次输入的密码不一致'))
        } else {
          callback()
        }
      },
      trigger: 'blur'
    }
  ]
}

async function save() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  saving.value = true
  try {
    await authApi.changePassword({
      oldPassword: form.oldPassword,
      newPassword: form.newPassword
    })
    ElMessage.success('密码已更新，请重新登录')
    auth.clear()
    await router.replace('/login')
  } finally {
    saving.value = false
  }
}
</script>

<style scoped>
.profile-head {
  display: flex;
  align-items: center;
  gap: 18px;
  margin-bottom: 28px;
}

.profile-avatar {
  width: 64px;
  height: 64px;
  border-radius: 22px;
  background: var(--m3-primary-container);
  color: var(--m3-on-primary-container);
  display: grid;
  place-items: center;
  font-size: 26px;
  font-weight: 800;
}

.info-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 20px 24px;
}

.info-item {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.perm-note {
  margin-top: 24px;
  padding-top: 16px;
  border-top: 1px solid var(--m3-surface-container-high);
  line-height: 1.6;
}

.pwd-hint {
  margin: 6px 0 20px;
}

.pwd-form {
  max-width: 380px;
}

@media (max-width: 520px) {
  .info-grid {
    grid-template-columns: 1fr;
  }
}
</style>
