import { describe, expect, it } from 'vitest'
import {
  horizonLabel,
  importTypeLabel,
  isEditable,
  nameLength,
  requirementLabel,
  riskLabel,
  statusLabel,
  validateName,
  validateProductForm,
} from './model'

describe('product draft rules', () => {
  it('distinguishes legacy unknown values from explicit template requirements', () => {
    expect(horizonLabel('SHORT')).toBe('短期')
    expect(horizonLabel('MEDIUM')).toBe('中期')
    expect(horizonLabel('LONG')).toBe('长期')
    expect(horizonLabel(null)).toBe('未记录')
    expect(requirementLabel(null)).toBe('未记录')
    expect(requirementLabel(false)).toBe('无需')
    expect(requirementLabel(true)).toBe('需要')
  })

  it('labels risk, status and import types from the requirements', () => {
    expect(riskLabel('R3')).toBe('R3 中风险')
    expect(statusLabel('PENDING_INITIAL')).toBe('运营初审')
    expect(statusLabel('LISTED')).toBe('已上架')
    expect(importTypeLabel('FOF')).toBe('FOF 样例')
    expect(importTypeLabel(null)).toBe('')
  })

  it('only allows drafts and rejected products to be edited', () => {
    expect(isEditable('DRAFT')).toBe(true)
    expect(isEditable('REJECTED')).toBe(true)
    for (const status of ['PENDING_INITIAL', 'PENDING_FINAL', 'LISTED', 'DELISTED']) {
      expect(isEditable(status)).toBe(false)
    }
  })

  it('trims names and enforces four to twenty characters', () => {
    expect(validateName('  远山均衡  ')).toBe('')
    expect(nameLength('远山均衡')).toBe(4)
    expect(validateName('远山均')).toBe('产品名称需为 4 到 20 个字符')
    expect(validateName('一二三四五六七八九十一二三四五六七八九十')).toBe('')
    expect(validateName('一二三四五六七八九十一二三四五六七八九十多')).toBe('产品名称需为 4 到 20 个字符')
    expect(validateName('   ')).toBe('请填写产品名称')
  })

  it('requires every basic product field', () => {
    const valid = { name: '远山均衡策略', riskLevel: 'R3', strategyCode: 'BALANCED', featureCode: 'BALANCED' }
    expect(validateProductForm(valid)).toBe('')
    expect(validateProductForm({ ...valid, name: '短名' })).toContain('4 到 20')
    expect(validateProductForm({ ...valid, riskLevel: 'R9' })).toBe('请选择风险等级')
    expect(validateProductForm({ ...valid, strategyCode: '' })).toBe('请选择策略')
    expect(validateProductForm({ ...valid, featureCode: '' })).toBe('请选择产品特征模板')
  })
})
