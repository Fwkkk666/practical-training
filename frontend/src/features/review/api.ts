import { api } from '../../api'
import { writeApi } from '../session/api'
import type { Action, Decision, Detail, Materials, QueueItem } from './model'

const advisorPath = (id: string) => `/api/products/${encodeURIComponent(id)}/reviews` as const
const reviewerPath = (id: string) => `/api/reviews/${encodeURIComponent(id)}` as const

export const reviewApi = {
  history: (id: string) => api<Detail>(advisorPath(id)),
  submit: (id: string, version: number, materials: Materials) =>
    writeApi<Detail>(advisorPath(id), 'POST', { version, materials }),
  queue: () => api<QueueItem[]>('/api/reviews'),
  detail: (id: string) => api<Detail>(reviewerPath(id)),
  act: (id: string, action: Action, version: number, reason: string, decision?: Decision, risk?: string) =>
    writeApi<Detail>(`${reviewerPath(id)}/${action}`, 'POST', {
      version, decision, reason: reason.trim(), riskLevel: action === 'final' && risk ? risk : undefined,
    }),
}
