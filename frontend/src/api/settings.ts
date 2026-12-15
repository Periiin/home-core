import { get, put } from '@/utils/request'
import type { MqttStatus, SettingsResponse, SettingsUpdatePayload } from '@/types'

export const settingsApi = {
  get: () => get<SettingsResponse>('/settings'),
  update: (data: SettingsUpdatePayload) => put<SettingsResponse>('/settings', data),
  mqttStatus: () => get<MqttStatus>('/settings/mqtt-status')
}
