import { del, get, post, put } from '@/utils/request'
import type { Scene, ScenePayload, SceneRunResponse } from '@/types'

export const sceneApi = {
  list: () => get<Scene[]>('/scenes'),
  create: (data: ScenePayload) => post<Scene>('/scenes', data),
  update: (id: number, data: ScenePayload) => put<Scene>(`/scenes/${id}`, data),
  remove: (id: number) => del<void>(`/scenes/${id}`),
  run: (id: number) => post<SceneRunResponse>(`/scenes/${id}/run`)
}
