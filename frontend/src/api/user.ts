import { del, get, post, put } from '@/utils/request'
import type { PageResult, Role, User } from '@/types'

export const userApi = {
  page: (params: { page?: number; size?: number; keyword?: string }) =>
    get<PageResult<User>>('/users', params),
  create: (data: { username: string; password: string; displayName?: string; role: Role }) =>
    post<User>('/users', data),
  update: (id: number, data: { displayName?: string; role: Role }) =>
    put<User>(`/users/${id}`, data),
  updateStatus: (id: number, status: 'ACTIVE' | 'DISABLED') =>
    put<void>(`/users/${id}/status`, { status }),
  resetPassword: (id: number) => post<{ password: string }>(`/users/${id}/reset-password`),
  remove: (id: number) => del<void>(`/users/${id}`)
}
