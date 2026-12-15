const categoryLabels: Record<string, string> = {
  LIGHT: '灯光',
  SWITCH: '开关',
  SENSOR: '传感器',
  OTHER: '其他'
}

export function categoryLabel(value?: string): string {
  return categoryLabels[value || ''] || value || '未知'
}

const actionLabels: Record<string, string> = {
  LOGIN: '登录',
  LOGIN_FAILED: '登录失败',
  LOGOUT: '退出登录',
  PASSWORD_CHANGE: '修改密码',
  USER_CREATE: '创建用户',
  USER_UPDATE: '更新用户',
  USER_STATUS: '修改用户状态',
  USER_RESET_PASSWORD: '重置用户密码',
  USER_DELETE: '删除用户',
  ROOM_CREATE: '创建房间',
  ROOM_UPDATE: '更新房间',
  ROOM_DELETE: '删除房间',
  DEVICE_CREATE: '创建设备',
  DEVICE_UPDATE: '更新设备',
  DEVICE_DELETE: '删除设备',
  DEVICE_COMMAND: '设备指令',
  CAMERA_CREATE: '创建摄像头',
  CAMERA_UPDATE: '更新摄像头',
  CAMERA_DELETE: '删除摄像头',
  CAMERA_TEST: '检测摄像头',
  CAMERA_MEDIA_CONFIG: '导出媒体配置',
  SCENE_CREATE: '创建场景',
  SCENE_UPDATE: '更新场景',
  SCENE_DELETE: '删除场景',
  SCENE_RUN: '执行场景',
  SETTINGS_UPDATE: '修改系统设置'
}

export function actionLabel(value?: string): string {
  return actionLabels[value || ''] || value || '未知操作'
}

const targetLabels: Record<string, string> = {
  USER: '用户',
  ROOM: '房间',
  DEVICE: '设备',
  CAMERA: '摄像头',
  SCENE: '场景',
  SETTINGS: '系统设置'
}

export function targetLabel(value?: string): string {
  return targetLabels[value || ''] || value || '系统'
}
