<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElButton } from 'element-plus'
import 'element-plus/es/components/button/style/css'
import { ApiError } from '../../api'
import { loginDestination } from '../../router'
import AllocationBands from '../AllocationBands.vue'
import { useSession } from './store'
import { mountShader } from '../seaShader'

const canvas = ref<HTMLCanvasElement>()
const reveal = ref(false)
let dispose: (() => void) | undefined
onMounted(() => {
  if (canvas.value && window.matchMedia('(min-width: 801px)').matches) {
    dispose = mountShader(canvas.value)
  }
})
onUnmounted(() => dispose?.())

const session = useSession()
const route = useRoute()
const router = useRouter()
const username = ref('')
const password = ref('')
const usernameInput = ref<HTMLInputElement>()
const passwordInput = ref<HTMLInputElement>()
const pending = ref(false)
const message = ref('')
const credentialError = ref(false)
const usernameError = ref(false)
const resume = computed(() => typeof route.query.next === 'string' && route.query.next !== '/')

onMounted(() => usernameInput.value?.focus({ preventScroll: true }))

async function submit() {
  if (pending.value) return
  message.value = ''
  credentialError.value = false
  usernameError.value = false
  if (!username.value.trim()) {
    usernameError.value = true
    message.value = '请输入用户名'
    usernameInput.value?.focus()
    return
  }
  reveal.value = false
  pending.value = true
  try {
    await session.login(username.value, password.value)
    password.value = ''
    await router.replace(loginDestination(router, route.query.next))
  } catch (error) {
    credentialError.value = error instanceof ApiError && error.code === 'BAD_CREDENTIALS'
    message.value = error instanceof ApiError ? error.message : '无法连接登录服务，请重试'
    if (credentialError.value) password.value = ''
  } finally {
    pending.value = false
    if (credentialError.value) await nextTick(() => passwordInput.value?.focus())
  }
}
</script>

<template>
  <main class="entry">
    <section class="entry-art" aria-label="基金投顾中台">
      <canvas ref="canvas" class="fdr-shader__canvas" aria-hidden="true"></canvas>
      <header class="brand"><span class="brand-mark" aria-hidden="true"></span>基金投顾中台</header>
      <div class="art-title">组合产品管理</div>
      <AllocationBands />
    </section>
    <section class="entry-content">
      <div class="entry-panel">
        <h1>登录工作台</h1>
        <p class="entry-subtitle">使用您的基金投顾中台账号登录</p>
        <p v-if="resume && !message" class="login-resume">请登录后继续访问。</p>
        <form class="login-form" :aria-busy="pending" @submit.prevent="submit">
          <label for="username">用户名</label>
          <div class="field">
            <svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="12" cy="8" r="4"/><path d="M4 21a8 8 0 0 1 16 0"/></svg>
            <input placeholder="请输入用户名" id="username" ref="usernameInput" v-model="username" required maxlength="64"
              autocomplete="username" :disabled="pending" :aria-invalid="credentialError || usernameError || undefined"
              :aria-describedby="credentialError || usernameError ? 'login-error' : undefined">
          </div>
          <label for="password">密码</label>
          <div class="field">
            <svg viewBox="0 0 24 24" aria-hidden="true"><rect x="4" y="10" width="16" height="12" rx="3"/><path d="M7 10V7a5 5 0 0 1 10 0v3M12 15v2"/></svg>
            <input placeholder="请输入密码" id="password" ref="passwordInput" v-model="password" :type="reveal ? 'text' : 'password'" required
              maxlength="256" autocomplete="current-password" :disabled="pending"
              :aria-invalid="credentialError || undefined"
              :aria-describedby="credentialError ? 'login-error' : undefined">
            <button type="button" class="eye" :aria-label="reveal ? '隐藏登录口令' : '显示登录口令'" :disabled="pending" @click="reveal = !reveal">
              <svg viewBox="0 0 24 24" aria-hidden="true"><path d="M2 12Q12 -3 22 12Q12 27 2 12Z"/><circle cx="12" cy="12" r="3"/><path v-if="!reveal" d="M3 3L21 21"/></svg>
            </button>
          </div>
          <p v-if="message" id="login-error" class="form-error" role="alert">{{ message }}</p>
          <ElButton class="login-button" type="primary" native-type="submit" :loading="pending" :disabled="pending">
            {{ pending ? '正在登录…' : '登录' }}
          </ElButton>
        </form>
      </div>
    </section>
  </main>
</template>
