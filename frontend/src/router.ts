import type { Pinia } from 'pinia'
import type { Component } from 'vue'
import { createRouter, createWebHistory, type Router } from 'vue-router'
import { allows, modules } from './features/modules'
import { useSession } from './features/session/store'
import HomePage from './features/HomePage.vue'
import LoginPage from './features/session/LoginPage.vue'
import ModulePage from './features/ModulePage.vue'
import ProductWorkspace from './features/product/ProductWorkspace.vue'
import PortfolioWorkspace from './features/portfolio/PortfolioWorkspace.vue'
import ReviewWorkspace from './features/review/ReviewWorkspace.vue'
import StatusPage from './features/StatusPage.vue'
import OrderRecordsPage from './features/orders/OrderRecordsPage.vue'
import OrdersPage from './features/orders/OrdersPage.vue'

declare module 'vue-router' {
  interface RouteMeta {
    protected?: boolean
    grants?: readonly string[]
  }
}

export function createAppRouter(pinia: Pinia) {
  const pages: Partial<Record<typeof modules[number]['name'], Component>> = {
    products: ProductWorkspace, portfolio: PortfolioWorkspace, review: ReviewWorkspace,
    orderRecords: OrderRecordsPage,
    market: () => import('./features/market/MarketPage.vue'), orders: OrdersPage,
  }
  const router = createRouter({
    history: createWebHistory(),
    routes: [
      { path: '/', name: 'home', component: HomePage, meta: { protected: true } },
      { path: '/login', name: 'login', component: LoginPage },
      ...modules.map(item => ({
        path: item.path, name: item.name, component: pages[item.name] ?? ModulePage,
        props: pages[item.name] ? false : { item },
        meta: { protected: true, grants: item.grants },
      })),
      { path: '/403', name: 'forbidden', component: StatusPage,
        props: { title: '没有访问权限' }, meta: { protected: true } },
      { path: '/:rest(.*)*', name: 'not-found', component: StatusPage, props: { title: '页面不存在' } },
    ],
  })
  const session = useSession(pinia)
  router.beforeEach(async (to) => {
    if (session.status === 'unknown' || (to.meta.protected && session.user)) {
      await session.restore()
    }
    if (to.name === 'login' && session.user) return loginDestination(router, to.query.next)
    if (session.status === 'anonymous' && to.meta.protected) {
      return { name: 'login', query: { next: to.fullPath }, replace: true }
    }
    if (session.user && to.meta.grants && !allows(session.user, to.meta.grants)) {
      return { name: 'forbidden', replace: true }
    }
  })
  return router
}

export function loginDestination(router: Router, next: unknown) {
  if (typeof next === 'string' && next.startsWith('/') && !next.startsWith('//')) {
    const route = router.resolve(next)
    if (route.meta.protected && route.name !== 'forbidden') return route.fullPath
  }
  return '/'
}
