import { defineStore } from 'pinia'
import { ref } from 'vue'
import { auth, isUnauthorized } from './api'
import { type CurrentUser, hasPermission } from './model'

type SessionStatus = 'unknown' | 'authenticated' | 'anonymous' | 'unavailable'

export const useSession = defineStore('session', () => {
  const user = ref<CurrentUser | null>(null)
  const status = ref<SessionStatus>('unknown')
  const checking = ref(false)
  let revision = 0
  let pending: Promise<void> | undefined

  function replace(current: CurrentUser | null, next: SessionStatus) {
    revision++
    pending = undefined
    checking.value = false
    user.value = current
    status.value = next
  }

  function expire() {
    replace(null, 'anonymous')
  }

  function restore() {
    if (pending) return pending
    const attempt = revision
    checking.value = true
    pending = auth.me()
      .then((current) => {
        if (attempt === revision) replace(current, 'authenticated')
      })
      .catch((error: unknown) => {
        if (attempt === revision) replace(null, isUnauthorized(error) ? 'anonymous' : 'unavailable')
      })
    return pending
  }

  async function login(username: string, password: string) {
    const current = await auth.login(username, password)
    replace(current, 'authenticated')
    void auth.refreshCsrf()
  }

  async function logout() {
    await auth.logout()
    expire()
    void auth.refreshCsrf()
  }

  return {
    user, status, checking, restore, expire, login, logout,
    requireRestore: () => replace(null, 'unknown'),
    hasPermission: (permission: string) => hasPermission(user.value, permission),
  }
})
