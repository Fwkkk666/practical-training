import { describe, expect, it } from 'vitest'
import {
  hasSignedRecord,
  missingConfirmations,
  readyToSubmit,
  signature,
  statusLabel,
  suitabilityLabel,
} from './model'
import type { SignOrder, SuitabilityCheck } from './model'

const matchCheck: SuitabilityCheck = {
  productId: 'P1001', versionId: 'v1', productName: '稳健债券组合',
  customerRiskLevel: 'C3', productRiskLevel: 'R2',
  otcEnabled: true, riskProfileValid: true, riskMatched: true,
  termMatched: true, typesMatched: true,
  differences: [], blockingReasons: [], eligible: true, suitabilityResult: 'MATCH',
  requiredConfirmations: [
    { code: 'MATCH_CONFIRMATION', title: '适当性匹配意见及投资者确认书', content: '测试正文' },
    { code: 'SPECIAL_FUND_CONFIRMATION', title: '封闭/定开基金特别风险提示及事先同意书', content: '测试正文' },
  ],
}

const order: SignOrder = {
  id: 'order-1', productId: 'P1001', versionId: 'v1', productName: '稳健债券组合',
  status: 'ACCEPTED', suitabilityResult: 'MATCH', receiptCode: 'SIM-1', receiptMessage: '已受理',
  createdAt: '2026-12-22T12:00:00Z', confirmations: [],
}

describe('orders view model', () => {
  it('requires all required confirmations before submit', () => {
    expect(missingConfirmations(matchCheck, ['MATCH_CONFIRMATION'])).toHaveLength(1)
    expect(readyToSubmit(matchCheck, ['MATCH_CONFIRMATION'])).toBe(false)
    expect(readyToSubmit(matchCheck, ['MATCH_CONFIRMATION', 'SPECIAL_FUND_CONFIRMATION'])).toBe(true)
  })

  it('does not allow submit when the check is blocked', () => {
    const blocked = { ...matchCheck, eligible: false, suitabilityResult: 'BLOCKED' }
    expect(readyToSubmit(blocked, ['MATCH_CONFIRMATION', 'SPECIAL_FUND_CONFIRMATION'])).toBe(false)
  })

  it('identifies signed records by product and version', () => {
    expect(signature('P1001', 'v1')).toBe('P1001@v1')
    expect(hasSignedRecord([order], 'P1001', 'v1')).toBe(true)
    expect(hasSignedRecord([order], 'P1001', 'v2')).toBe(false)
  })

  it('formats user-facing labels', () => {
    expect(statusLabel('ACCEPTED')).toBe('已受理（模拟）')
    expect(statusLabel('OTHER')).toBe('OTHER')
    expect(suitabilityLabel('WARNING')).toBe('风险匹配，存在弱项差异')
  })
})
