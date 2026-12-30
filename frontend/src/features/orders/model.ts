export interface ProductSummary {
  productId: string
  productCode: string
  version: number
  name: string
  riskLevel: string
}

export interface ConfirmationDocument {
  code: string
  title: string
  content: string
}

export interface SuitabilityCheck {
  productId: string
  version: number
  productCode: string
  productName: string
  customerRiskLevel: string
  productRiskLevel: string
  otcEnabled: boolean
  riskProfileValid: boolean
  riskMatched: boolean
  termMatched: boolean
  typesMatched: boolean
  differences: string[]
  blockingReasons: string[]
  requiredConfirmations: ConfirmationDocument[]
  eligible: boolean
  suitabilityResult: string
}

export interface ConfirmationAcknowledgement {
  code: string
  title: string
  agreedAt: string
}

export interface SignOrder {
  id: string
  productId: string
  version: number
  productName: string
  status: string
  suitabilityResult: string
  receiptCode: string
  receiptMessage: string
  createdAt: string
  confirmations: ConfirmationAcknowledgement[]
}

export interface SubmitOrderInput {
  productId: string
  version: number
  idempotencyKey: string
  confirmedCodes: string[]
}

export function missingConfirmations(
  check: SuitabilityCheck | null,
  confirmedCodes: readonly string[],
): ConfirmationDocument[] {
  if (!check) return []
  const confirmed = new Set(confirmedCodes)
  return check.requiredConfirmations.filter(document => !confirmed.has(document.code))
}

export function readyToSubmit(
  check: SuitabilityCheck | null,
  confirmedCodes: readonly string[],
): boolean {
  return Boolean(check?.eligible && missingConfirmations(check, confirmedCodes).length === 0)
}

export function signature(productId: string, version: number): string {
  return `${productId}@${version}`
}

export function hasSignedRecord(
  records: readonly SignOrder[],
  productId: string,
  version: number,
): boolean {
  return records.some(record => record.productId === productId && record.version === version)
}

export function newIdempotencyKey(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `${Date.now().toString(36)}-${Math.random().toString(36).slice(2)}`
}

export function formatTime(iso: string): string {
  const date = new Date(iso)
  return Number.isNaN(date.getTime()) ? iso : date.toLocaleString('zh-CN', { hour12: false })
}

export function statusLabel(status: string): string {
  if (status === 'ACCEPTED') return '已受理（模拟）'
  return status
}

export function suitabilityLabel(result: string): string {
  if (result === 'MATCH') return '风险等级匹配'
  if (result === 'WARNING') return '存在差异，需确认'
  if (result === 'BLOCKED') return '暂不可签约'
  return result
}
