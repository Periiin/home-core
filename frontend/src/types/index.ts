export type Role = 'ADMIN' | 'USER'

export interface User {
  id: number
  username: string
  displayName?: string
  role: Role
  status: string
  lastLoginAt?: number
  createdAt?: number
}

export interface PageResult<T> {
  list: T[]
  total: number
  page: number
  size: number
}

export interface Room {
  id: number
  name: string
  icon?: string
  sortOrder: number
  remark?: string
  createdAt?: number
}

export interface RoomPayload {
  name: string
  icon?: string
  sortOrder?: number
  remark?: string
}

export type DeviceCategory = 'LIGHT' | 'SWITCH' | 'SENSOR' | 'OTHER'

export interface Device {
  id: number
  roomId?: number
  roomName?: string
  name: string
  category: DeviceCategory
  protocol: string
  identifier: string
  state: Record<string, unknown>
  online: number
  lastSeenAt?: number
  enabled: number
  remark?: string
  createdAt?: number
}

export interface DevicePayload {
  roomId?: number | null
  name: string
  category: DeviceCategory
  protocol?: string
  identifier: string
  enabled?: boolean
  remark?: string
}

export interface DeviceCommandResult {
  ok: boolean
  message: string
  state: Record<string, unknown>
}

export interface Camera {
  id: number
  roomId?: number
  roomName?: string
  name: string
  protocol: string
  host: string
  port: number
  path: string
  hasUsername: boolean
  hasPassword: boolean
  enabled: number
  status: string
  lastCheckedAt?: number
  remark?: string
  createdAt?: number
}

export interface CameraPayload {
  roomId?: number | null
  name: string
  protocol?: string
  host: string
  port?: number | null
  path: string
  username?: string
  password?: string
  clearCredentials?: boolean
  enabled?: boolean
  remark?: string
}

export interface CameraTestResult {
  ok: boolean
  status: string
  message?: string
  checkedAt: number
}

export interface CameraStream {
  streamName: string
  configured: boolean
  playerUrl?: string
  message?: string
}

export interface MediaConfig {
  filename: string
  yaml: string
  cameraCount: number
}

export interface SceneAction {
  deviceId: number
  deviceName?: string
  command: Record<string, unknown>
}

export interface Scene {
  id: number
  name: string
  icon?: string
  description?: string
  enabled: number
  actions: SceneAction[]
  lastRunAt?: number
  createdAt?: number
}

export interface ScenePayload {
  name: string
  icon?: string
  description?: string
  enabled?: boolean
  actions: Array<{ deviceId: number; command: Record<string, unknown> }>
}

export interface SceneRunResult {
  deviceId: number
  deviceName?: string
  success: boolean
  message?: string
}

export interface SceneRunResponse {
  results: SceneRunResult[]
}

export interface AuditLog {
  id: number
  userId?: number
  username?: string
  action: string
  targetType?: string
  targetId?: number
  detail?: string
  ip?: string
  userAgent?: string
  createdAt: number
}

export interface DashboardSummary {
  roomCount: number
  deviceCount: number
  deviceOnline: number
  cameraCount: number
  cameraOnline: number
  sceneCount: number
  mqttEnabled: boolean
  mqttConnected: boolean
  mediaConfigured: boolean
  mediaPublicUrl?: string
}

export interface DashboardOverview {
  summary: DashboardSummary
  devices: Device[]
  cameras: Camera[]
  scenes: Scene[]
  recentAudits: AuditLog[]
}

export interface MqttView {
  enabled: boolean
  brokerUrl: string
  username: string
  hasPassword: boolean
  passwordMasked: string
  topicPrefix: string
}

export interface MediaView {
  enabled: boolean
  publicUrl: string
}

export interface SettingsResponse {
  mqtt: MqttView
  media: MediaView
}

export interface SettingsUpdatePayload {
  mqttEnabled?: boolean
  mqttBrokerUrl?: string
  mqttUsername?: string
  mqttPassword?: string
  clearMqttPassword?: boolean
  mqttTopicPrefix?: string
  mediaEnabled?: boolean
  mediaPublicUrl?: string
}

export interface MqttStatus {
  enabled: boolean
  connected: boolean
  brokerUrl: string
  topicPrefix: string
  error?: string
}

export interface XiaomiValueOption {
  value: string | number | boolean
  description?: string
  label?: string
}

export interface XiaomiProperty {
  siid: number
  piid: number
  slug?: string
  name?: string
  label?: string
  format: string
  access: string[]
  unit?: string
  valueRange?: number[]
  valueList?: XiaomiValueOption[]
}

export interface XiaomiActionParam {
  siid: number
  piid: number
  slug?: string
  name?: string
  label?: string
  format: string
  access?: string[]
  unit?: string
  valueRange?: number[]
  valueList?: XiaomiValueOption[]
}

export interface XiaomiAction {
  siid: number
  aiid: number
  slug?: string
  name?: string
  label?: string
  inputs: XiaomiActionParam[]
}

export interface XiaomiService {
  siid: number
  slug?: string
  name?: string
  label?: string
  properties: XiaomiProperty[]
  actions: XiaomiAction[]
}

export interface XiaomiSpec {
  model: string
  specType: string
  description?: string
  services: XiaomiService[]
}

export interface XiaomiDevice {
  id: number
  roomId?: number
  roomName?: string
  name: string
  model?: string
  host: string
  hasToken: boolean
  did?: string
  firmware?: string
  hardware?: string
  enabled: number
  pollIntervalSeconds: number
  online: number
  lastSeenAt?: number
  lastPollAt?: number
  lastError?: string
  specAvailable: boolean
  state: Record<string, unknown>
  remark?: string
  createdAt?: number
}

export interface XiaomiDevicePayload {
  roomId?: number | null
  name: string
  host: string
  token?: string
  model?: string
  pollIntervalSeconds?: number
  enabled?: boolean
  remark?: string
}

export interface XiaomiOperationResponse {
  ok: boolean
  message: string
  state: Record<string, unknown>
  result?: unknown
}

export interface XiaomiRawResponse {
  method: string
  result: unknown
}

export interface XiaomiImportResponse {
  total: number
  created: number
  updated: number
  stored: number
  skipped: number
  errors: string[]
}

export interface XiaomiDiscoveredItem {
  did: string
  ip: string
  known: boolean
  name?: string
  added: boolean
}

export interface XiaomiDiscoverResponse {
  discovered: number
  added: number
  updated: number
  unknown: number
  items: XiaomiDiscoveredItem[]
}
