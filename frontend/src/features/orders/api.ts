import { api } from '../../api'
import { writeApi } from '../session/api'
import type {
  ProductSummary,
  SignOrder,
  SubmitOrderInput,
  SuitabilityCheck,
} from './model'

export const ordersApi = {
  products: () => api<ProductSummary[]>('/api/orders/products'),
  check(productId: string, version: number) {
    const query = new URLSearchParams({ productId, version: String(version) }).toString()
    return api<SuitabilityCheck>(`/api/orders/suitability-checks?${query}` as `/api/${string}`)
  },
  submit: (input: SubmitOrderInput) => writeApi<SignOrder>('/api/orders', 'POST', input),
  records: () => api<SignOrder[]>('/api/orders'),
  record: (id: string) => api<SignOrder>(`/api/orders/${encodeURIComponent(id)}` as `/api/${string}`),
}
