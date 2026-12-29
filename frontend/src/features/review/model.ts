import { ApiError } from '../../api'
import type { Holding } from '../portfolio/model'
import { statusLabel, type InvestmentHorizon } from '../product/model'

export const materialFields = [
  ['feature', '组合特色', '说明组合特点与适用人群'],
  ['strategy', '策略说明', '说明投资目标与配置方法'],
  ['warning', '风险提示', '说明主要风险及可能损失'],
  ['manager', '负责人简介', '填写可对外展示的负责人介绍'],
  ['rationale', '评级依据', '结合成份风险、目标比例、期限和品种说明申报理由'],
] as const

export type Materials = Record<typeof materialFields[number][0], string>
export type Decision = 'APPROVE' | 'REJECT'
export type Action = 'initial' | 'final' | 'retry' | 'stop' | 'delist'

export interface Snapshot {
  code: string
  name: string
  riskLevel: string
  strategyName: string
  featureName: string
  investmentHorizon: InvestmentHorizon | null
  dualRecordingRequired: boolean | null
  caRequired: boolean | null
  materials: Materials
  terms: { minimum: string; dailyLimit: string; hours: string; fee: string; benchmark: string }
  funds: Holding[]
  cashWeight: string
  concentrationNote: string
}

interface Review {
  reviewer: string
  at: string
  decision: Decision
  reason: string
  riskLevel: string | null
}

export interface Round {
  submittedVersion: number
  submittedAt: string
  submittedBy: string
  snapshot: Snapshot
  initial: Review | null
  finalReview: Review | null
}

interface State {
  productId: string
  version: number
  status: string
}

export interface QueueItem extends State {
  code: string
  name: string
  riskLevel: string
  submittedVersion: number
  submittedBy: string
  submittedAt: string
  pending: boolean
}

export interface Detail extends State {
  rounds: Round[]
  listing: {
    version: number
    listedAt: string
    syncedVersion: number | null
    publishedAt: string | null
    stoppedAt: string | null
  } | null
  events: { version: number; actor: string; result: string; reason: string; at: string }[]
}

export const eventLabels: Record<string, string> = {
  SYNC_FAILED: '同步失败', PUBLISHED: '已同步并发布', STOPPED: '已停售', DELISTED: '已下架',
}

export function stateLabel(detail: Detail) {
  if (detail.status !== 'LISTED') return statusLabel(detail.status)
  if (!detail.listing) return '已上架 · 暂无发布记录'
  if (detail.listing.stoppedAt) return '已上架 · 已停售'
  return detail.listing.publishedAt ? '已上架 · 已发布' : '已上架 · 待同步'
}

export function rejection(round?: Round) {
  const review = round?.finalReview ?? round?.initial
  return review?.decision === 'REJECT' ? review.reason : ''
}

export function roundLabel(round: Round) {
  if (rejection(round)) return round.finalReview ? '终审驳回' : '初审驳回'
  if (round.finalReview) return '终审通过'
  return round.initial ? '等待终审' : '等待初审'
}

export function reviewError(error: unknown) {
  if (!(error instanceof ApiError)) return '暂时无法连接服务器，请稍后重试。'
  if (error.code === 'INVALID_ALLOCATION') {
    const data = error.data as { errors?: { message: string }[] } | null
    return data?.errors?.map(item => item.message).join('；') || error.message
  }
  if (error.status === 409 && error.code === 'CONFLICT') return '该产品已变更或此操作已处理，请重新加载。'
  return error.message
}

export function decisionError(action: Action, decision: Decision | undefined, reason: string, risk: string) {
  if (decision === 'REJECT' && !reason.trim()) return '请填写驳回理由'
  if (action === 'final' && decision === 'APPROVE' && !risk) return '请选择会签风险等级'
  if ((action === 'stop' || action === 'delist') && !reason.trim()) return '请填写操作理由'
  return ''
}

export function formatTime(value: string) {
  return new Date(value).toLocaleString('zh-CN', {
    year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false,
  })
}
