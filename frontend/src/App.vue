<script setup lang="ts">
import { computed, onMounted, onUnmounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { allows } from './features/modules'
import { useSession } from './features/session/store'
import { loginDestination } from './router'
import WorkspaceShell from './layout/WorkspaceShell.vue'

const session = useSession()
const route = useRoute()
const router = useRouter()
const permitted = computed(() => !route.meta.grants || allows(session.user, route.meta.grants))

watch([() => session.status, () => route.name, permitted], () => {
  if (session.status === 'anonymous' && route.meta.protected) {
    void router.replace({ name: 'login', query: { next: route.fullPath } })
  } else if (session.user && route.meta.protected && !permitted.value) {
    void router.replace({ name: 'forbidden' })
  }
})

async function retry() {
  await session.restore()
  if (session.user && route.name === 'login') {
    await router.replace(loginDestination(router, route.query.next))
  }
}

function stashPage(event: PageTransitionEvent) {
  if (event.persisted) document.documentElement.classList.add('checking-cached-session')
}
async function restorePage(event: PageTransitionEvent) {
  if (!event.persisted) return
  session.requireRestore()
  await retry()
  document.documentElement.classList.remove('checking-cached-session')
}
function recheckOnReturn() {
  if (document.visibilityState === 'visible' && session.user) void session.restore()
}
function expire() { session.expire() }

onMounted(() => {
  window.addEventListener('pagehide', stashPage)
  window.addEventListener('pageshow', restorePage)
  document.addEventListener('visibilitychange', recheckOnReturn)
  window.addEventListener('portfolio:unauthorized', expire)
})
onUnmounted(() => {
  window.removeEventListener('pagehide', stashPage)
  window.removeEventListener('pageshow', restorePage)
  document.removeEventListener('visibilitychange', recheckOnReturn)
  window.removeEventListener('portfolio:unauthorized', expire)
})
</script>

<template>
  <main v-if="session.status === 'unknown'" class="status-panel" role="status">正在恢复会话…</main>
  <main v-else-if="session.status === 'unavailable'" class="status-panel">
    <h1>暂时无法加载工作台</h1>
    <p role="status">会话服务连接失败。请在服务恢复后重试。</p>
    <button class="primary-button" :disabled="session.checking" @click="retry">
      {{ session.checking ? '正在重试…' : '重试' }}
    </button>
  </main>
  <WorkspaceShell v-else-if="session.user && route.name !== 'login'" :key="session.user.id" :user="session.user">
    <RouterView v-if="permitted" />
  </WorkspaceShell>
  <RouterView v-else-if="!route.meta.protected" />
</template>
