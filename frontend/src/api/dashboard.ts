import { get } from '@/utils/request'
import type { DashboardOverview } from '@/types'

export const dashboardApi = {
  overview: () => get<DashboardOverview>('/dashboard/overview')
}
