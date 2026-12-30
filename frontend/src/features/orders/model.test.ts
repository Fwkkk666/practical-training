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
  productId: 'product-1', version: 2, productCode: 'P0001', productName: '稳健债券组合',
  customerRiskLevel: 'C3', productRiskLevel: 'R2',
  otcEnabled: true, riskProfileValid: true, riskMatched: true,
  termMatched: true, typesMatched: true, differences: [],
  blockingReasons: [], eligible: true, suitabilityResult: 'MATCH',
  requiredConfirmations: [
    { code: 'MATCH_CONFIRMATION', title: '适当性匹配意见及投资者确认书', content: '测试正文' },
  ],
}

const order: SignOrder = {
  id: 'order-1', productId: 'product-1', version: 2, productName: '稳健债券组合',
  status: 'ACCEPTED', suitabilityResult: 'MATCH', receiptCode: 'SIM-1', receiptMessage: '已受理',
  createdAt: '2026-12-22T12:00:00Z', confirmations: [],
}

describe('orders view model', () => {
  it('requires the risk confirmation before submit', () => {
    expect(missingConfirmations(matchCheck, [])).toHaveLength(1)
    expect(readyToSubmit(matchCheck, [])).toBe(false)
    expect(readyToSubmit(matchCheck, ['MATCH_CONFIRMATION'])).toBe(true)
  })

  it('does not allow submit when the check is blocked', () => {
    const blocked = { ...matchCheck, eligible: false, suitabilityResult: 'BLOCKED' }
    expect(readyToSubmit(blocked, ['MATCH_CONFIRMATION'])).toBe(false)
  })

  it('identifies signed records by product and numeric version', () => {
    expect(signature('product-1', 2)).toBe('product-1@2')
    expect(hasSignedRecord([order], 'product-1', 2)).toBe(true)
    expect(hasSignedRecord([order], 'product-1', 3)).toBe(false)
  })

  it('formats user-facing labels', () => {
    expect(statusLabel('ACCEPTED')).toBe('已受理（模拟）')
    expect(statusLabel('OTHER')).toBe('OTHER')
    expect(suitabilityLabel('MATCH')).toBe('风险等级匹配')
    expect(suitabilityLabel('BLOCKED')).toBe('暂不可签约')
  })
})
