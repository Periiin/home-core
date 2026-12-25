<template>
  <div class="app-shell">
    <div v-if="mobileOpen" class="nav-scrim" @click="mobileOpen = false"></div>

    <aside class="nav-drawer" :class="{ collapsed, 'mobile-open': mobileOpen }">
      <div class="brand">
        <div class="brand-logo">H</div>
        <div v-if="!collapsed" class="brand-text">
          <div class="brand-name">home-core</div>
          <div class="brand-sub">智能家居中枢</div>
        </div>
      </div>

      <nav class="nav-list">
        <div v-if="!collapsed" class="nav-section-label">工作台</div>
        <router-link
          v-for="item in mainNav"
          :key="item.to"
          :to="item.to"
          class="nav-item"
          :class="{ active: isActive(item.to) }"
        >
          <el-icon><component :is="item.icon" /></el-icon>
          <span v-if="!collapsed" class="nav-label">{{ item.label }}</span>
        </router-link>

        <template v-if="auth.isAdmin">
          <div v-if="!collapsed" class="nav-section-label">管理</div>
          <router-link
            v-for="item in adminNav"
            :key="item.to"
            :to="item.to"
            class="nav-item"
            :class="{ active: isActive(item.to) }"
          >
            <el-icon><component :is="item.icon" /></el-icon>
            <span v-if="!collapsed" class="nav-label">{{ item.label }}</span>
          </router-link>
        </template>
      </nav>

      <div class="nav-footer">
        <router-link to="/profile" class="nav-item" :class="{ active: isActive('/profile') }">
          <el-icon><User /></el-icon>
          <span v-if="!collapsed" class="nav-label">个人中心</span>
        </router-link>
      </div>
    </aside>

    <div class="main-column">
      <header class="top-app-bar">
        <button class="icon-button" aria-label="切换菜单" @click="toggleNav">
          <el-icon><Fold v-if="!collapsed" /><Expand v-else /></el-icon>
        </button>
        <div class="top-title m3-title">{{ pageTitle }}</div>
        <div class="spacer"></div>
        <button class="icon-button" :aria-label="isDark ? '切换浅色' : '切换深色'" @click="toggleTheme">
          <el-icon><Sunny v-if="isDark" /><Moon v-else /></el-icon>
        </button>
        <el-dropdown trigger="click" @command="onCommand">
          <button class="user-button">
            <span class="avatar">{{ initial }}</span>
            <span class="user-name">{{ auth.user?.displayName || auth.user?.username }}</span>
            <el-icon class="user-caret"><ArrowDown /></el-icon>
          </button>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="profile">个人中心</el-dropdown-item>
              <el-dropdown-item command="logout" divided>退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </header>

      <main class="content">
        <div class="content-inner">
          <router-view />
        </div>
      </main>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowDown,
  Cpu,
  Document,
  Expand,
  Fold,
  MagicStick,
  Monitor,
  Moon,
  Odometer,
  Setting,
  Sunny,
  User,
  VideoCamera
} from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useTheme } from '@/composables/useTheme'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const { isDark, toggleTheme } = useTheme()

const mainNav = [
  { label: '仪表盘', to: '/', icon: Odometer },
  { label: '设备', to: '/devices', icon: Monitor },
  { label: '摄像头', to: '/cameras', icon: VideoCamera },
  { label: '场景', to: '/scenes', icon: MagicStick },
  { label: '米家设备', to: '/xiaomi', icon: Cpu }
]

const adminNav = [
  { label: '用户管理', to: '/admin/users', icon: User },
  { label: '审计日志', to: '/admin/audit', icon: Document },
  { label: '系统设置', to: '/admin/settings', icon: Setting }
]

const collapsed = ref(localStorage.getItem('home_nav_collapsed') === '1')
const mobileOpen = ref(false)

const pageTitle = computed(() => (route.meta.title as string) || 'home-core')
const initial = computed(() => {
  const name = auth.user?.displayName || auth.user?.username || '?'
  return name.slice(0, 1).toUpperCase()
})

function isActive(path: string) {
  if (path === '/') return route.path === '/'
  return route.path === path || route.path.startsWith(`${path}/`)
}

function toggleNav() {
  if (window.innerWidth <= 900) {
    mobileOpen.value = !mobileOpen.value
    return
  }
  collapsed.value = !collapsed.value
  localStorage.setItem('home_nav_collapsed', collapsed.value ? '1' : '0')
}

async function onCommand(command: string) {
  if (command === 'profile') {
    await router.push('/profile')
  } else if (command === 'logout') {
    try {
      await auth.logout()
    } finally {
      await router.push('/login')
    }
  }
}

watch(() => route.fullPath, () => {
  mobileOpen.value = false
})
</script>

<style scoped>
.app-shell {
  display: flex;
  height: 100vh;
  overflow: hidden;
  background: var(--m3-surface);
}

.nav-drawer {
  width: 264px;
  flex: none;
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 16px 12px;
  background: var(--m3-surface-container-low);
  border-right: 1px solid var(--m3-surface-container-high);
  transition: width 0.2s ease, transform 0.2s ease;
  z-index: 40;
}

.nav-drawer.collapsed {
  width: 88px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 8px 12px 20px;
  min-height: 64px;
}

.nav-drawer.collapsed .brand {
  justify-content: center;
  padding: 8px 0 20px;
}

.brand-logo {
  width: 44px;
  height: 44px;
  border-radius: 14px;
  background: var(--m3-primary);
  color: var(--m3-on-primary);
  display: grid;
  place-items: center;
  font-size: 20px;
  font-weight: 800;
  flex: none;
}

.brand-name {
  font-size: 16px;
  font-weight: 700;
  letter-spacing: -0.2px;
}

.brand-sub {
  font-size: 11px;
  color: var(--m3-outline);
  margin-top: 2px;
}

.nav-list {
  display: flex;
  flex-direction: column;
  gap: 4px;
  overflow-y: auto;
  flex: 1;
}

.nav-section-label {
  margin: 16px 16px 6px;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.8px;
  text-transform: uppercase;
  color: var(--m3-outline);
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 14px;
  height: 48px;
  padding: 0 16px;
  border-radius: 999px;
  color: var(--m3-on-surface-variant);
  text-decoration: none;
  font-size: 14px;
  font-weight: 500;
  transition: background-color 0.15s ease, color 0.15s ease;
  white-space: nowrap;
}

.nav-item:hover {
  background: var(--m3-surface-container);
  color: var(--m3-on-surface);
}

.nav-item.active {
  background: var(--m3-secondary-container);
  color: var(--m3-on-secondary-container);
}

.nav-item .el-icon {
  font-size: 20px;
  flex: none;
}

.nav-drawer.collapsed .nav-item {
  justify-content: center;
  padding: 0;
}

.nav-footer {
  padding-top: 12px;
  border-top: 1px solid var(--m3-surface-container-high);
}

.main-column {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.top-app-bar {
  height: 72px;
  flex: none;
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 0 28px;
  background: color-mix(in srgb, var(--m3-surface) 88%, transparent);
  backdrop-filter: blur(12px);
  position: sticky;
  top: 0;
  z-index: 20;
}

.top-title {
  margin-left: 6px;
}

.icon-button {
  width: 44px;
  height: 44px;
  border: none;
  border-radius: 999px;
  background: transparent;
  color: var(--m3-on-surface-variant);
  display: grid;
  place-items: center;
  cursor: pointer;
  font-size: 20px;
  transition: background-color 0.15s ease;
}

.icon-button:hover {
  background: var(--m3-surface-container);
}

.user-button {
  display: flex;
  align-items: center;
  gap: 8px;
  border: none;
  background: transparent;
  padding: 4px 8px 4px 4px;
  border-radius: 999px;
  cursor: pointer;
  color: var(--m3-on-surface);
  font-family: inherit;
  transition: background-color 0.15s ease;
}

.user-button:hover {
  background: var(--m3-surface-container);
}

.avatar {
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: var(--m3-primary-container);
  color: var(--m3-on-primary-container);
  display: grid;
  place-items: center;
  font-weight: 700;
  font-size: 14px;
}

.user-name {
  font-size: 14px;
  font-weight: 500;
  max-width: 140px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-caret {
  color: var(--m3-outline);
  font-size: 12px;
}

.content {
  flex: 1;
  overflow-y: auto;
  padding: 8px 28px 40px;
}

.content-inner {
  max-width: 1280px;
  margin: 0 auto;
}

.nav-scrim {
  display: none;
}

@media (max-width: 900px) {
  .nav-drawer {
    position: fixed;
    inset: 0 auto 0 0;
    transform: translateX(-100%);
    box-shadow: var(--m3-elevation-3);
  }

  .nav-drawer.mobile-open {
    transform: translateX(0);
  }

  .nav-drawer.collapsed {
    width: 264px;
  }

  .nav-drawer.collapsed .nav-label,
  .nav-drawer.collapsed .brand-text,
  .nav-drawer.collapsed .nav-section-label {
    display: block;
  }

  .nav-drawer.collapsed .nav-item {
    justify-content: flex-start;
    padding: 0 16px;
  }

  .nav-drawer.collapsed .brand {
    justify-content: flex-start;
    padding: 8px 12px 20px;
  }

  .nav-scrim {
    display: block;
    position: fixed;
    inset: 0;
    background: rgba(0, 0, 0, 0.4);
    z-index: 30;
  }

  .top-app-bar {
    padding: 0 12px;
  }

  .content {
    padding: 8px 16px 32px;
  }

  .user-name {
    display: none;
  }
}
</style>
