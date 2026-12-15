import { get } from '@/utils/request'
import type { AuditLog, PageResult } from '@/types'

export const auditApi = {
  page: (params: { page?: number; size?: number; action?: string; username?: string }) =>
    get<PageResult<AuditLog>>('/audit-logs', params)
}
