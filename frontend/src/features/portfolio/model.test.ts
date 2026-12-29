import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { defaultProductId, eligible, hasOpeningRisk, validateAllocation, type Allocation, type Fund, type Rules } from './model'

interface Case {
  name: string; funds: Allocation[]; rules?: Partial<Rules>; note?: string; submission?: boolean
  cash: string | null; total: string | null; errors: string[]; warnings?: string[]
}
const fixtures: { rules: Rules; pool: Fund[]; cases: Case[] } = JSON.parse(readFileSync(
  new URL('../../../../backend/src/test/resources/allocation-cases.json', import.meta.url), 'utf8',
))

describe('shared allocation acceptance cases', () => {
  it.each(fixtures.cases)('$name', example => {
    const result = validateAllocation(example.funds, example.note ?? '',
      { ...fixtures.rules, ...example.rules }, fixtures.pool, example.submission ?? true)
    expect(result.errors.map(item => item.code)).toEqual(example.errors)
    expect(result.warnings.map(item => item.code)).toEqual(example.warnings ?? [])
    expect(result.valid).toBe(!example.errors.length)
    expect(result.cashWeight).toBe(example.cash)
    expect(result.totalWeight).toBe(example.total)
  })
  it('rejects disabled, unauthorized, incomplete and locked fund records', () => {
    const fund = fixtures.pool[0]
    for (const patch of [{ enabled: false }, { authorized: false }, { admissionReady: false }, { lockDays: 1 }, { riskLevel: 0 }]) {
      expect(eligible({ ...fund, ...patch }, fixtures.rules)).toBe(false)
    }
  })
  it('selects an editable draft first, then a read-only product, and only returns empty for an empty list', () => {
    expect(defaultProductId([{ id: 'listed', status: 'LISTED' }, { id: 'draft', status: 'DRAFT' }])).toBe('draft')
    expect(defaultProductId([{ id: 'rejected', status: 'REJECTED' }])).toBe('rejected')
    expect(defaultProductId([{ id: 'listed', status: 'LISTED' }])).toBe('listed')
    expect(defaultProductId([])).toBe('')
  })
  it('shows both a positive lock period and a special opening arrangement with no fixed lock', () => {
    expect(hasOpeningRisk({ lockDays: 30, openingArrangement: '', riskNotice: '' })).toBe(true)
    expect(hasOpeningRisk({ lockDays: 0, openingArrangement: '每季度开放', riskNotice: '' })).toBe(true)
    expect(hasOpeningRisk({ lockDays: 0, openingArrangement: '', riskNotice: '' })).toBe(false)
  })
})
