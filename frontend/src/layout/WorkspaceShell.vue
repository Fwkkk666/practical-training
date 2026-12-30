<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { modules } from '../features/modules'
import { useRoute, useRouter } from 'vue-router'
import { ElDrawer } from 'element-plus'
import 'element-plus/es/components/drawer/style/css'
import { ApiError } from '../api'
import { roleLabels, type CurrentUser } from '../features/session/model'
import { useSession } from '../features/session/store'
import ModuleNav from './ModuleNav.vue'

const props = defineProps<{ user: CurrentUser }>()
const session = useSession()
const router = useRouter()
const route = useRoute()
const currentModule = computed(() => modules.find(item => item.name === route.name))
const drawer = ref(false)
const drawerTrigger = ref<HTMLButtonElement>()
const pending = ref(false)
const error = ref('')
const labels = computed(() => props.user.roles.map(role => roleLabels[role] ?? role).join(' / '))
const mobile = window.matchMedia('(max-width: 800px)')
function closeOnDesktop() { if (!mobile.matches) drawer.value = false }
onMounted(() => mobile.addEventListener('change', closeOnDesktop))
onUnmounted(() => mobile.removeEventListener('change', closeOnDesktop))

async function signOut() {
  if (pending.value) return
  pending.value = true
  error.value = ''
  try {
    await session.logout()
    await router.replace({ name: 'login' })
  } catch (failure) {
    error.value = failure instanceof ApiError ? failure.message : '退出失败，请重试'
  } finally {
    pending.value = false
  }
}
</script>

<template>
  <div class="workspace-shell">
    <aside class="workspace-side">
      <RouterLink class="brand workspace-brand" to="/">
        <span class="brand-mark" aria-hidden="true"></span>组合产品管理
      </RouterLink>
      <ModuleNav :user="user" group="desktop" />
      <svg class="side-tide" viewBox="0 0 248 250" fill="none" aria-hidden="true">
        <path v-for="n in 42" :key="n" stroke="currentColor" stroke-width=".8"
          :d="`M0 ${36+n*3} C128 ${-15+n*6}, 146 ${235-n*3}, 248 ${84+n*3}`"/>
      </svg>
    </aside>
    <div class="workspace-main">
      <header class="workspace-header">
        <div class="location" v-if="currentModule">
          <RouterLink to="/">工作台</RouterLink><span aria-hidden="true">/</span>{{ currentModule.title }}
        </div>
        <button ref="drawerTrigger" type="button" class="menu-button" :aria-expanded="drawer"
          aria-haspopup="dialog" @click="drawer = true">导航</button>
        <span class="portrait" aria-hidden="true">{{ user.displayName.slice(0, 1) }}</span>
        <div class="workspace-identity">
          <span class="identity-name">{{ user.displayName }}</span>
          <span class="identity-role">{{ labels }} <span class="identity-handle">· {{ user.username }}</span></span>
        </div>
        <button class="quiet-button" :disabled="pending" @click="signOut">
          {{ pending ? '正在退出…' : '退出登录' }}
        </button>
      </header>
      <p v-if="error" role="alert" class="logout-error">{{ error }}</p>
      <main id="workspace-content"><slot /></main>
    </div>
    <ElDrawer v-model="drawer" direction="ltr" size="min(19rem, 88vw)" title="业务导航" append-to-body
      destroy-on-close @closed="drawerTrigger?.focus()">
      <ModuleNav :user="user" group="mobile" @select="drawer = false" />
    </ElDrawer>
  </div>
</template>
