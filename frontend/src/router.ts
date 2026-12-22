import type { Pinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import { allows, modules } from './features/modules'
import { useSession } from './features/session/store'
import HomePage from './features/HomePage.vue'
import ModulePage from './features/ModulePage.vue'
import StatusPage from './features/StatusPage.vue'

declare module 'vue-router' {
  interface RouteMeta {
    protected?: boolean
    grants?: readonly string[]
  }
}

export function createAppRouter(pinia: Pinia) {
  const router = createRouter({
    history: createWebHistory(),
    routes: [
      { path: '/', name: 'home', component: HomePage },
      ...modules.map(item => ({
        path: item.path, name: item.name, component: ModulePage, props: { item },
        meta: { protected: true, grants: item.grants },
      })),
      { path: '/403', component: StatusPage, props: { title: '没有访问权限' } },
      { path: '/:rest(.*)*', component: StatusPage, props: { title: '页面不存在' } },
    ],
  })
  const session = useSession(pinia)
  router.beforeEach(async (to) => {
    if (!to.meta.protected) return
    if (session.status === 'unknown') await session.restore()
    if (!session.user) return { name: 'home' }
    if (to.meta.grants && !allows(session.user, to.meta.grants)) return '/403'
  })
  return router
}
