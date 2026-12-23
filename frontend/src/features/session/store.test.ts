import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { ApiError } from '../../api'
import { auth } from './api'
import { useSession } from './store'

vi.mock('./api', async importOriginal => {
  const actual = await importOriginal<typeof import('./api')>()
  return { ...actual, auth: { me: vi.fn(), login: vi.fn(), logout: vi.fn(), refreshCsrf: vi.fn() } }
})

const customer = {
  id: 'fixture-1', username: 'fixture', displayName: '测试客户',
  roles: ['CUSTOMER'], permissions: ['market:read'],
}

beforeEach(() => {
  setActivePinia(createPinia())
  vi.resetAllMocks()
})

describe('session store', () => {
  it('restores one shared request and derives permissions from the current user', async () => {
    vi.mocked(auth.me).mockResolvedValue(customer)
    const session = useSession()
    await Promise.all([session.restore(), session.restore()])
    expect(auth.me).toHaveBeenCalledTimes(1)
    expect(session.status).toBe('authenticated')
    expect(session.hasPermission('market:read')).toBe(true)
    expect(session.hasPermission('review:initial')).toBe(false)
  })

  it('distinguishes expired sessions from unavailable service and can recover', async () => {
    vi.mocked(auth.me)
      .mockRejectedValueOnce(new ApiError(503, 'UPSTREAM_UNAVAILABLE', 'unavailable'))
      .mockResolvedValueOnce(customer)
      .mockRejectedValueOnce(new ApiError(401, 'UNAUTHENTICATED', 'anonymous'))
    const session = useSession()
    await session.restore()
    expect(session.status).toBe('unavailable')
    await session.restore()
    expect(session.user?.id).toBe(customer.id)
    await session.restore()
    expect(session.status).toBe('anonymous')
    expect(session.user).toBeNull()
  })

  it('clears the identity on logout even when an earlier restore finishes late', async () => {
    let resolve!: (value: typeof customer) => void
    vi.mocked(auth.me).mockReturnValue(new Promise(done => { resolve = done }))
    vi.mocked(auth.login).mockResolvedValue(customer)
    vi.mocked(auth.logout).mockResolvedValue(null)
    const session = useSession()
    await session.login('fixture', 'test-only-password')
    const earlier = session.restore()
    await session.logout()
    resolve(customer)
    await earlier
    expect(session.user).toBeNull()
    expect(session.status).toBe('anonymous')
    expect(auth.refreshCsrf).toHaveBeenCalledTimes(2)
  })
})
