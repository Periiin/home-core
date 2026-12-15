<template>
  <div class="login-page">
    <div class="login-orb login-orb--one"></div>
    <div class="login-orb login-orb--two"></div>

    <section class="login-card">
      <div class="login-brand">
        <div class="login-logo">H</div>
        <div>
          <div class="m3-title">home-core</div>
          <div class="m3-label text-muted">智能家居中枢</div>
        </div>
      </div>

      <h1 class="m3-display login-title">欢迎回来</h1>
      <p class="m3-body text-muted login-subtitle">登录以管理家庭设备、场景与摄像头。</p>

      <el-form
        ref="formRef"
        :model="form"
        :rules="rules"
        label-position="top"
        size="large"
        @submit.prevent="onSubmit"
      >
        <el-form-item label="用户名" prop="username">
          <el-input v-model="form.username" placeholder="admin" autocomplete="username" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            placeholder="请输入密码"
            autocomplete="current-password"
            @keyup.enter="onSubmit"
          />
        </el-form-item>
        <el-button type="primary" class="login-button" :loading="loading" @click="onSubmit">
          登录
        </el-button>
      </el-form>

      <div class="login-foot m3-label text-dim">仅限 VPN / 内网访问 · 自托管智能家居平台</div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const formRef = ref<FormInstance>()
const form = reactive({
  username: '',
  password: ''
})
const rules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }]
}
const loading = ref(false)

async function onSubmit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  loading.value = true
  try {
    await auth.login(form.username.trim(), form.password)
    ElMessage.success('登录成功')
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/'
    await router.replace(redirect)
  } catch {
    // 错误提示由 request 拦截器统一处理
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: 24px;
  position: relative;
  overflow: hidden;
  background:
    radial-gradient(circle at 18% 20%, color-mix(in srgb, var(--m3-primary-container) 70%, transparent), transparent 34%),
    radial-gradient(circle at 82% 78%, color-mix(in srgb, var(--m3-tertiary-container) 65%, transparent), transparent 38%),
    var(--m3-surface);
}

.login-orb {
  position: absolute;
  border-radius: 50%;
  filter: blur(2px);
  opacity: 0.55;
  pointer-events: none;
}

.login-orb--one {
  width: 220px;
  height: 220px;
  left: 8%;
  bottom: 10%;
  background: color-mix(in srgb, var(--m3-secondary-container) 80%, transparent);
}

.login-orb--two {
  width: 160px;
  height: 160px;
  right: 12%;
  top: 12%;
  background: color-mix(in srgb, var(--m3-primary-container) 70%, transparent);
}

.login-card {
  position: relative;
  z-index: 1;
  width: 100%;
  max-width: 440px;
  padding: 40px;
  border-radius: 28px;
  background: color-mix(in srgb, var(--m3-surface-container-lowest) 92%, transparent);
  backdrop-filter: blur(18px);
  box-shadow: var(--m3-elevation-2);
}

.login-brand {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 36px;
}

.login-logo {
  width: 48px;
  height: 48px;
  border-radius: 16px;
  background: var(--m3-primary);
  color: var(--m3-on-primary);
  display: grid;
  place-items: center;
  font-size: 22px;
  font-weight: 800;
}

.login-title {
  margin: 0;
}

.login-subtitle {
  margin: 8px 0 28px;
}

.login-button {
  width: 100%;
  margin-top: 8px;
}

.login-foot {
  margin-top: 28px;
  text-align: center;
}

@media (max-width: 520px) {
  .login-card {
    padding: 28px;
  }
}
</style>
