import { api } from '../../api'
import { writeApi } from '../session/api'
import type { Allocation, Configuration, Fund, Validation } from './model'

function path(id: string): `/api/${string}` { return `/api/portfolio/products/${encodeURIComponent(id)}` }
export const portfolioApi = {
  get: (id: string) => api<Configuration>(path(id)),
  funds: (id: string, q = '') => api<Fund[]>(`${path(id)}/funds?q=${encodeURIComponent(q)}`),
  save: (id: string, version: number, funds: Allocation[], concentrationNote: string) =>
    writeApi<Configuration>(path(id), 'PUT', { version, funds, concentrationNote }),
  validate: (id: string, version: number, funds: Allocation[], concentrationNote: string) =>
    writeApi<Validation>(`${path(id)}/validate`, 'POST', { version, funds, concentrationNote }),
}
