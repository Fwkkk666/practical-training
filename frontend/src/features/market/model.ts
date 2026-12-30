import { api } from '../../api'

export const periods = { '1m': '近1月', '3m': '近3月', '6m': '近6月', '1y': '近1年', '3y': '近3年', all: '本段累计' }
export type Period = keyof typeof periods
export const risks: Record<string, string> = {
  R1: '低风险', R2: '中低风险', R3: '中风险', R4: '中高风险', R5: '高风险',
}
type Decimal = string | null
export interface Card {
  product: {
    id: string; code: string; name: string; type: string; risk: string; version: number
    minimum: string; listedAt: string; source: string
  }
  summary: { asOf: string | null; nav: Decimal; daily: Decimal; year: Decimal }
}
export interface Page { page: number; size: number; total: number; items: Card[] }
export interface Point { date: string; product: string; benchmark: Decimal }
export interface Allocation {
  date: string
  cash: Decimal
  funds: { code: string; name: string; category: string | null; weight: Decimal }[]
}
export interface Detail extends Card {
  terms: {
    strategy: string; feature: string; manager: string; hours: string; fee: string
    dailyLimit: string; warning: string; benchmark: string
  }
  period: Period
  performance: { gain: Decimal; drawdown: Decimal; points: Point[] }
  target: Allocation
  report: Allocation | null
}

export function list(q: string, risk: string, page: number, signal: AbortSignal) {
  const params = new URLSearchParams({ q, risk, page: String(page) })
  return api<Page>(`/api/market?${params}`, { signal })
}
export function detail(id: string, period: Period, signal: AbortSignal) {
  return api<Detail>(`/api/market/${encodeURIComponent(id)}?period=${period}`, { signal })
}

export function pct(value: Decimal | undefined, signed = true) {
  if (value == null) return '—'
  return Number(value).toLocaleString('zh-CN', {
    style: 'percent', minimumFractionDigits: 2, maximumFractionDigits: 2,
    signDisplay: signed ? 'exceptZero' : 'auto',
  })
}
export function direction(value: Decimal) {
  return Number(value) > 0 ? 'gain' : Number(value) < 0 ? 'loss' : ''
}
export function money(value: string) {
  const [yuan, cents = ''] = value.split('.')
  const grouped = yuan.replace(/\B(?=(\d{3})+(?!\d))/g, ',')
  return cents && cents !== '00' ? grouped + '.' + cents : grouped
}
