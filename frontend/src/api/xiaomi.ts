import { del, get, post, put } from '@/utils/request'
import type {
  XiaomiDevice,
  XiaomiDevicePayload,
  XiaomiDiscoveredItem,
  XiaomiDiscoverResponse,
  XiaomiImportResponse,
  XiaomiOperationResponse,
  XiaomiRawResponse,
  XiaomiSpec
} from '@/types'

export const xiaomiApi = {
  list: () => get<XiaomiDevice[]>('/xiaomi/devices'),
  get: (id: number) => get<XiaomiDevice>(`/xiaomi/devices/${id}`),
  create: (data: XiaomiDevicePayload) => post<XiaomiDevice>('/xiaomi/devices', data),
  update: (id: number, data: XiaomiDevicePayload) => put<XiaomiDevice>(`/xiaomi/devices/${id}`, data),
  remove: (id: number) => del<void>(`/xiaomi/devices/${id}`),
  refresh: (id: number) => post<XiaomiDevice>(`/xiaomi/devices/${id}/refresh`),
  spec: (id: number) => get<XiaomiSpec>(`/xiaomi/devices/${id}/spec`),
  previewSpec: (model: string) => get<XiaomiSpec>('/xiaomi/spec', { model }),
  setProperty: (id: number, siid: number, piid: number, value: unknown) =>
    put<XiaomiOperationResponse>(`/xiaomi/devices/${id}/properties/${siid}/${piid}`, { value }),
  callAction: (id: number, siid: number, aiid: number, params: unknown[]) =>
    post<XiaomiOperationResponse>(`/xiaomi/devices/${id}/actions/${siid}/${aiid}`, { in: params }),
  raw: (id: number, method: string, params: unknown) =>
    post<XiaomiRawResponse>(`/xiaomi/devices/${id}/raw`, { method, params }),
  importDevices: (content: string) =>
    post<XiaomiImportResponse>('/xiaomi/import', { content }),
  discover: () => post<XiaomiDiscoverResponse>('/xiaomi/discover')
}

export type { XiaomiDiscoveredItem }
