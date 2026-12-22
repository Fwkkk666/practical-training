import { defineStore } from 'pinia'
import { ref } from 'vue'
import { api, ApiError } from '../../api'
import { type CurrentUser, hasPermission } from './model'

export const useSession = defineStore('session', () => {
  const user = ref<CurrentUser | null>(null)
  const status = ref<'unknown' | 'authenticated' | 'anonymous' | 'unavailable'>('unknown')
  let pending: Promise<void> | undefined

  function restore() {
    if (pending) return pending
    pending = api<CurrentUser>('/api/auth/me')
      .then((current) => {
        user.value = current
        status.value = 'authenticated'
      })
      .catch((error: unknown) => {
        user.value = null
        status.value = error instanceof ApiError && error.status === 401 ? 'anonymous' : 'unavailable'
      })
      .finally(() => { pending = undefined })
    return pending
  }

  return { user, status, restore, hasPermission: (permission: string) => hasPermission(user.value, permission) }
})
