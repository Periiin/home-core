import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { authApi } from '@/api/auth'
import type { User } from '@/types'

export const useAuthStore = defineStore('auth', () => {
  const token = ref(localStorage.getItem('home_token') || '')
  const user = ref<User | null>(null)
  const isAdmin = computed(() => user.value?.role === 'ADMIN')

  async function login(username: string, password: string) {
    const data = await authApi.login({ username, password })
    token.value = data.token
    user.value = data.user
    localStorage.setItem('home_token', data.token)
  }

  async function fetchMe() {
    user.value = await authApi.me()
  }

  async function logout() {
    try {
      await authApi.logout()
    } catch {
      // 忽略退出接口异常，本地会话仍需清理
    } finally {
      clear()
    }
  }

  function clear() {
    token.value = ''
    user.value = null
    localStorage.removeItem('home_token')
  }

  return { token, user, isAdmin, login, fetchMe, logout, clear }
})
