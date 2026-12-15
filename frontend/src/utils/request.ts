import axios from 'axios'
import { ElMessage } from 'element-plus'

const instance = axios.create({
  baseURL: '/api',
  timeout: 20000
})

instance.interceptors.request.use((config) => {
  const token = localStorage.getItem('home_token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

instance.interceptors.response.use(
  (response) => {
    const body = response.data
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code !== 0) {
        return Promise.reject(new Error(body.message || '请求失败'))
      }
      return body.data
    }
    return body
  },
  (error) => {
    const status = error.response?.status
    const message = error.response?.data?.message || error.message || '请求失败'
    const silent = (error.config as { silent?: boolean } | undefined)?.silent

    if (status === 401) {
      localStorage.removeItem('home_token')
      if (!location.pathname.startsWith('/login')) {
        const redirect = encodeURIComponent(location.pathname + location.search)
        location.href = `/login?redirect=${redirect}`
      }
      ElMessage.warning('登录已过期，请重新登录')
    } else if (status === 403) {
      ElMessage.error('没有权限执行该操作')
    } else if (!silent) {
      ElMessage.error(message)
    }
    return Promise.reject(new Error(message))
  }
)

export async function get<T>(url: string, params?: Record<string, unknown>): Promise<T> {
  return (await instance.get(url, { params })) as unknown as T
}

export async function post<T>(url: string, data?: unknown): Promise<T> {
  return (await instance.post(url, data)) as unknown as T
}

export async function put<T>(url: string, data?: unknown): Promise<T> {
  return (await instance.put(url, data)) as unknown as T
}

export async function del<T>(url: string): Promise<T> {
  return (await instance.delete(url)) as unknown as T
}

export default instance
