export interface ApiReply<T> {
  code: string
  message: string
  data: T
  requestId: string
}

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
    readonly requestId?: string,
    readonly data?: unknown,
  ) {
    super(message)
  }
}

export async function api<T>(path: `/api/${string}`, init: RequestInit = {}): Promise<T> {
  const headers = new Headers(init.headers)
  headers.set('Accept', 'application/json')
  if (init.body) headers.set('Content-Type', 'application/json')
  const response = await fetch(path, {
    ...init, headers, credentials: 'same-origin', cache: 'no-store', redirect: 'error',
  })
  const body: ApiReply<T> | null = await response.json().catch(() => null)
  if (response.status === 401 && !path.startsWith('/api/auth/')) {
    window.dispatchEvent(new Event('portfolio:unauthorized'))
  }
  if (!response.ok || !body || body.code !== 'OK') {
    throw new ApiError(
      response.status, body?.code ?? 'INVALID_RESPONSE',
      body?.message ?? '服务响应异常，请重试', body?.requestId, body?.data,
    )
  }
  return body.data
}
