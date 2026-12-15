import { del, get, post, put } from '@/utils/request'
import type { Device, DeviceCategory, DeviceCommandResult, DevicePayload } from '@/types'

export const deviceApi = {
  list: (params?: { roomId?: number; category?: string; keyword?: string }) =>
    get<Device[]>('/devices', params),
  create: (data: DevicePayload) => post<Device>('/devices', data),
  update: (id: number, data: DevicePayload) => put<Device>(`/devices/${id}`, data),
  remove: (id: number) => del<void>(`/devices/${id}`),
  command: (id: number, command: Record<string, unknown>) =>
    post<DeviceCommandResult>(`/devices/${id}/command`, { command })
}

export type { DeviceCategory }
