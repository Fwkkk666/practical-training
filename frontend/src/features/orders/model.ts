export interface ProductSummary {
  productId: string
  versionId: string
  name: string
  riskLevel: string
  term: string
  types: string[]
  hasRestrictedFunds: boolean
  requiresRecording: boolean
  requiresCa: boolean
}

export interface ConfirmationDocument {
  code: string
  title: string
  content: string
}

export interface SuitabilityCheck {
  productId: string
  versionId: string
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
  versionId: string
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
  versionId: string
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

export function signature(productId: string, versionId: string): string {
  return `${productId}@${versionId}`
}

export function hasSignedRecord(
  records: readonly SignOrder[],
  productId: string,
  versionId: string,
): boolean {
  return records.some(record => record.productId === productId && record.versionId === versionId)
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
  if (result === 'MATCH') return '匹配'
  if (result === 'WARNING') return '风险匹配，存在弱项差异'
  if (result === 'BLOCKED') return '暂不可签约'
  return result
}
