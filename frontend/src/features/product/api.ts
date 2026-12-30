import { api } from '../../api'
import { writeApi } from '../session/api'
import type { Catalog, ProductDetail, ProductForm, ProductSummary } from './model'

export interface ReviewEvent {
  version: number
  status: string
  reason?: string
  createdAt?: string
}

interface Submission {
  version: number
  ratingBasis: string
  manager: string
  strategy: string
  feature: string
  warning: string
}

function productPath(id: string): `/api/${string}` {
  return `/api/products/${encodeURIComponent(id)}` as `/api/${string}`
}

export const productsApi = {
  catalog: () => api<Catalog>('/api/products/catalog'),
  list: () => api<ProductSummary[]>('/api/products'),
  get: (id: string) => api<ProductDetail>(productPath(id)),
  create: (form: ProductForm) => writeApi<ProductDetail>('/api/products', 'POST', form),
  update: (id: string, form: ProductForm & { version: number }) =>
    writeApi<ProductDetail>(productPath(id), 'PUT', form),
  submit: (id: string, submission: Submission) =>
    writeApi<unknown>(`${productPath(id)}/submit`, 'POST', submission),
  history: (id: string) => api<ReviewEvent[]>(`${productPath(id)}/history`),
  importSource: (sourceType: string, sourceCode: string) =>
    writeApi<ProductDetail>('/api/products/import', 'POST', { sourceType, sourceCode }),
}
