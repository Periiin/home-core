import { get, post, put } from '@/utils/request'
import type { User } from '@/types'

export const authApi = {
  login: (data: { username: string; password: string }) =>
    post<{ token: string; user: User }>('/auth/login', data),
  logout: () => post<void>('/auth/logout'),
  me: () => get<User>('/auth/me'),
  changePassword: (data: { oldPassword: string; newPassword: string }) =>
    put<void>('/auth/password', data)
}
