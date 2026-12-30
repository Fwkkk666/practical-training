import { api } from '../../api'
import { writeApi } from '../session/api'
import type { Catalog, ProductDetail, ProductForm, ProductSummary } from './model'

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
  importSource: (sourceType: string, sourceCode: string) =>
    writeApi<ProductDetail>('/api/products/import', 'POST', { sourceType, sourceCode }),
}
