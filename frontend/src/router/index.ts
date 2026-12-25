import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/login/LoginView.vue'),
      meta: { public: true }
    },
    {
      path: '/',
      component: () => import('@/layouts/AdminLayout.vue'),
      children: [
        {
          path: '',
          name: 'dashboard',
          component: () => import('@/views/dashboard/DashboardView.vue'),
          meta: { title: '仪表盘' }
        },
        {
          path: 'devices',
          name: 'devices',
          component: () => import('@/views/devices/DevicesView.vue'),
          meta: { title: '设备' }
        },
        {
          path: 'cameras',
          name: 'cameras',
          component: () => import('@/views/cameras/CamerasView.vue'),
          meta: { title: '摄像头' }
        },
        {
          path: 'scenes',
          name: 'scenes',
          component: () => import('@/views/scenes/ScenesView.vue'),
          meta: { title: '场景' }
        },
        {
          path: 'xiaomi',
          name: 'xiaomi',
          component: () => import('@/views/xiaomi/XiaomiView.vue'),
          meta: { title: '米家设备' }
        },
        {
          path: 'admin/users',
          name: 'users',
          component: () => import('@/views/admin/users/UserListView.vue'),
          meta: { title: '用户管理', admin: true }
        },
        {
          path: 'admin/audit',
          name: 'audit',
          component: () => import('@/views/admin/audit/AuditLogView.vue'),
          meta: { title: '审计日志', admin: true }
        },
        {
          path: 'admin/settings',
          name: 'settings',
          component: () => import('@/views/admin/settings/SettingsView.vue'),
          meta: { title: '系统设置', admin: true }
        },
        {
          path: 'profile',
          name: 'profile',
          component: () => import('@/views/profile/ProfileView.vue'),
          meta: { title: '个人中心' }
        }
      ]
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: () => import('@/views/NotFoundView.vue'),
      meta: { public: true }
    }
  ]
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()

  if (to.meta.public) {
    return true
  }
  if (!auth.token) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (!auth.user) {
    try {
      await auth.fetchMe()
    } catch {
      auth.clear()
      return { name: 'login', query: { redirect: to.fullPath } }
    }
  }
  if (to.meta.admin && auth.user?.role !== 'ADMIN') {
    return { name: 'dashboard' }
  }
  return true
})

export default router
