export interface FundOption {
  code: string
  name: string
  category: string
}

export interface FundWeight extends FundOption {
  weight: string
}

export interface StrategyOption {
  code: string
  name: string
  riskLevel: string
  featureCode: string
  featureName: string
}

export type InvestmentHorizon = 'SHORT' | 'MEDIUM' | 'LONG'

const horizons: Record<InvestmentHorizon, string> = { SHORT: '短期', MEDIUM: '中期', LONG: '长期' }

export function horizonLabel(value: InvestmentHorizon | null): string {
  return value ? horizons[value] : '未记录'
}

export function requirementLabel(value: boolean | null): string {
  return value == null ? '未记录' : value ? '需要' : '无需'
}

export interface FeatureOption {
  code: string
  name: string
  investmentHorizon: InvestmentHorizon
  dualRecordingRequired: boolean
  caRequired: boolean
}

export interface ImportOption {
  type: string
  code: string
  name: string
  riskLevel: string
  strategyCode: string
  strategyName: string
  featureCode: string
  featureName: string
  cashWeight: string
  funds: FundWeight[]
}

export interface Catalog {
  funds: FundOption[]
  strategies: StrategyOption[]
  features: FeatureOption[]
  importSources: ImportOption[]
}

export interface ProductSummary {
  id: string
  code: string
  name: string
  riskLevel: string
  strategyCode: string
  strategyName: string
  featureCode: string
  featureName: string
  status: string
  version: number
  importSourceType: string | null
  importSourceCode: string | null
  createdAt: string
  updatedAt: string
}

export interface ProductDetail extends ProductSummary {
  cashWeight: string
  funds: FundWeight[]
}

export interface ProductForm {
  name: string
  riskLevel: string
  strategyCode: string
  featureCode: string
}

export const riskLevels = [
  { value: 'R1', label: 'R1 低风险' },
  { value: 'R2', label: 'R2 中低风险' },
  { value: 'R3', label: 'R3 中风险' },
  { value: 'R4', label: 'R4 中高风险' },
  { value: 'R5', label: 'R5 高风险' },
] as const

export const riskLabels: Record<string, string> = Object.fromEntries(
  riskLevels.map(level => [level.value, level.label]),
)

export const statusLabels: Record<string, string> = {
  DRAFT: '草稿',
  REJECTED: '已驳回',
  PENDING_INITIAL: '运营初审',
  PENDING_FINAL: '投委会终审',
  LISTED: '已上架',
  DELISTED: '已下架',
}

export const importTypeLabels: Record<string, string> = {
  STRATEGY: '策略组合',
  FOF: 'FOF 样例',
}

export function isEditable(status: string): boolean {
  return status === 'DRAFT' || status === 'REJECTED'
}

export function riskLabel(value: string): string {
  return riskLabels[value] ?? value
}

export function statusLabel(value: string): string {
  return statusLabels[value] ?? value
}

export function importTypeLabel(value: string | null): string {
  return value ? (importTypeLabels[value] ?? value) : ''
}

export function nameLength(value: string): number {
  return [...value.trim()].length
}

export function validateName(value: string): string {
  const trimmed = value.trim()
  if (!trimmed) return '请填写产品名称'
  const length = [...trimmed].length
  if (length < 4 || length > 20) return '产品名称需为 4 到 20 个字符'
  return ''
}

export function validateProductForm(form: ProductForm): string {
  const nameError = validateName(form.name)
  if (nameError) return nameError
  if (!riskLevels.some(level => level.value === form.riskLevel)) return '请选择风险等级'
  if (!form.strategyCode) return '请选择策略'
  if (!form.featureCode) return '请选择产品特征模板'
  return ''
}

export function normalizeProductForm(form: ProductForm): ProductForm {
  return {
    name: form.name.trim(),
    riskLevel: form.riskLevel,
    strategyCode: form.strategyCode,
    featureCode: form.featureCode,
  }
}
