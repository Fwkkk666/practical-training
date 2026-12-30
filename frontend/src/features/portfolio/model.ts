export interface Fund {
  code: string
  name: string
  category: string
  riskLevel: number
  indexFund: boolean
  enabled: boolean
  authorized: boolean
  admissionReady: boolean
  lockDays: number
  openingArrangement: string
  riskNotice: string
}
export interface Allocation { code: string; weight: string }
export interface Holding extends Allocation {
  name: string; category: string; lockDays: number; openingArrangement: string; riskNotice: string
}
export interface Rules {
  minCount: number; maxCount: number
  minWeight: string; maxWeight: string
  minCash: string; maxCash: string
  maxRisk: number; maxLockDays: number
  categories: string[]
}
export interface Problem { code: string; field: string; message: string }
export interface Validation {
  valid: boolean
  totalWeight: string | null
  cashWeight: string | null
  errors: Problem[]
  warnings: Problem[]
}
export interface Configuration {
  productId: string; version: number; status: string; editable: boolean
  rules: Rules; cashWeight: string; funds: Holding[]
  concentrationNote: string; validation: Validation
}

export function normalizeText(raw: string): string { return raw.trim() }

export function defaultProductId(products: { id: string; status: string }[]): string {
  return (products.find(item => item.status === 'DRAFT' || item.status === 'REJECTED') ?? products[0])?.id ?? ''
}

export function hasOpeningRisk(fund: Pick<Fund, 'lockDays' | 'openingArrangement' | 'riskNotice'>): boolean {
  return fund.lockDays > 0 || !!normalizeText(fund.openingArrangement) || !!normalizeText(fund.riskNotice)
}

// All percentages use hundredths of a percentage point, never floating-point sums.
export function parseWeight(raw: string): number | null {
  const value = normalizeText(raw)
  if (!/^[0-9]{1,3}(\.[0-9]{1,2})?$/.test(value)) return null
  const [whole, fraction = ''] = value.split('.')
  return Number(whole) * 100 + Number(fraction.padEnd(2, '0'))
}

export function formatWeight(value: number): string {
  return `${value < 0 ? '-' : ''}${Math.floor(Math.abs(value) / 100)}.${String(Math.abs(value) % 100).padStart(2, '0')}`
}

export function eligible(fund: Fund, rules: Rules): boolean {
  return fund.enabled && fund.authorized && fund.admissionReady
    && fund.riskLevel >= 1 && fund.riskLevel <= rules.maxRisk
    && fund.lockDays >= 0 && fund.lockDays <= rules.maxLockDays
    && rules.categories.includes(fund.category)
}

export function validateAllocation(rows: Allocation[], note: string, rules: Rules, pool: Fund[], submission: boolean): Validation {
  const errors: Problem[] = []
  const warnings: Problem[] = []
  const minWeight = parseWeight(rules.minWeight)!
  const maxWeight = parseWeight(rules.maxWeight)!
  const minCash = parseWeight(rules.minCash)!
  const maxCash = parseWeight(rules.maxCash)!
  if (rules.minCount > rules.maxCount || minWeight > maxWeight || minCash > maxCash || !rules.categories.length
    || rules.minCount < 1 || rules.maxCount < 1 || rules.maxRisk < 1
    || minWeight <= 0 || maxWeight > 10000 || minCash < 0 || maxCash > 10000
    || Math.max(rules.minCount, Math.ceil((10000 - maxCash) / maxWeight))
      > Math.min(rules.maxCount, Math.floor((10000 - minCash) / minWeight))) {
    errors.push({ code: 'RULE_CONFLICT', field: 'rules', message: `策略与产品模板的配置范围冲突：基金数量 ${rules.minCount}–${rules.maxCount} 只、单只比例 ${rules.minWeight}%–${rules.maxWeight}%、现金 ${rules.minCash}%–${rules.maxCash}% 无法同时满足` })
  }
  const seen = new Set<string>()
  const funds = new Map(pool.map(fund => [fund.code, fund]))
  let total = 0
  let numeric = true
  let count = 0
  rows.forEach((row, index) => {
    const code = normalizeText(row.code)
    const weight = normalizeText(row.weight)
    if (!code && !weight) return
    count++
    const field = `funds[${index}]`
    if (!code) errors.push({ code: 'FUND_REQUIRED', field, message: '请选择基金' })
    else if (seen.has(code)) errors.push({ code: 'DUPLICATE_FUND', field, message: `基金 ${code} 重复` })
    seen.add(code)
    const fund = funds.get(code)
    if (code && (!fund || !eligible(fund, rules))) errors.push({ code: 'INELIGIBLE_FUND', field, message: `基金 ${code} 不在当前产品可选范围内` })
    const value = parseWeight(weight)
    if (value === null) {
      numeric = false
      errors.push({ code: 'INVALID_WEIGHT', field, message: '目标比例须大于 0%、不超过 100%，最多两位小数' })
      return
    }
    total += value
    if (value <= 0 || value > 10000) errors.push({ code: 'INVALID_WEIGHT', field, message: '目标比例须大于 0%、不超过 100%' })
    else if (value < minWeight || value > maxWeight) errors.push({ code: 'WEIGHT_RANGE', field, message: `单只基金比例须在 ${rules.minWeight}% 至 ${rules.maxWeight}% 之间` })
    if (fund && !fund.indexFund && fund.category !== '货币类' && value > 2000) {
      warnings.push({ code: 'CONCENTRATION_WARNING', field, message: `基金 ${code} 目标比例超过 20%，送审前需补充说明` })
    }
  })
  if (count > rules.maxCount || (submission && count < rules.minCount)) {
    errors.push({ code: 'FUND_COUNT', field: 'funds', message: `基金数量须在 ${rules.minCount} 至 ${rules.maxCount} 只之间` })
  }
  const cash = 10000 - total
  if (numeric) {
    if (total > 10000) errors.push({ code: 'OVER_ALLOCATED', field: 'funds', message: '基金目标比例合计不得超过 100%' })
    if ((submission || count > 0) && (cash < minCash || cash > maxCash)) {
      errors.push({ code: 'CASH_RANGE', field: 'cashWeight', message: `现金比例 ${formatWeight(cash)}% 超出允许范围 ${rules.minCash}% 至 ${rules.maxCash}%` })
    }
  }
  if (note.length > 1000) errors.push({ code: 'NOTE_TOO_LONG', field: 'concentrationNote', message: '集中度说明不能超过 1000 字' })
  if (submission && warnings.length && !normalizeText(note)) errors.push({ code: 'CONCENTRATION_NOTE_REQUIRED', field: 'concentrationNote', message: '请补充目标比例超过 20% 的集中度说明' })
  return { valid: !errors.length, totalWeight: numeric ? formatWeight(total) : null,
    cashWeight: numeric ? formatWeight(cash) : null, errors, warnings }
}
