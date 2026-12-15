import { del, get, post, put } from '@/utils/request'
import type {
  Camera,
  CameraPayload,
  CameraStream,
  CameraTestResult,
  MediaConfig
} from '@/types'

export const cameraApi = {
  list: () => get<Camera[]>('/cameras'),
  create: (data: CameraPayload) => post<Camera>('/cameras', data),
  update: (id: number, data: CameraPayload) => put<Camera>(`/cameras/${id}`, data),
  remove: (id: number) => del<void>(`/cameras/${id}`),
  stream: (id: number) => get<CameraStream>(`/cameras/${id}/stream`),
  test: (id: number) => post<CameraTestResult>(`/cameras/${id}/test`),
  mediaConfig: () => get<MediaConfig>('/cameras/media-config')
}
