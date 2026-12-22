import { api, ApiError } from '../../api'
import type { CurrentUser } from './model'

interface Csrf {
  headerName: string
  token: string
}
const csrf = () => api<Csrf>('/api/auth/csrf')

export async function writeApi<T>(
  path: `/api/${string}`, method: 'POST' | 'PUT' | 'PATCH' | 'DELETE', data?: unknown,
): Promise<T> {
  const { headerName, token } = await csrf()
  return api<T>(path, {
    method, headers: { [headerName]: token },
    body: data === undefined ? undefined : JSON.stringify(data),
  })
}

export const auth = {
  me: () => api<CurrentUser>('/api/auth/me'),
  login: (username: string, password: string) =>
    writeApi<CurrentUser>('/api/auth/login', 'POST', { username, password }),
  logout: () => writeApi<null>('/api/auth/logout', 'POST'),
  refreshCsrf: () => csrf().catch(() => {
    // The next write always fetches a fresh token and reports any failure.
  }),
}

export function isUnauthorized(error: unknown): boolean {
  return error instanceof ApiError && error.status === 401
}
