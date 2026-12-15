import { del, get, post, put } from '@/utils/request'
import type { Room, RoomPayload } from '@/types'

export const roomApi = {
  list: () => get<Room[]>('/rooms'),
  create: (data: RoomPayload) => post<Room>('/rooms', data),
  update: (id: number, data: RoomPayload) => put<Room>(`/rooms/${id}`, data),
  remove: (id: number) => del<void>(`/rooms/${id}`)
}
