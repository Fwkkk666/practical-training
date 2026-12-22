<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElButton } from 'element-plus'
import 'element-plus/es/components/button/style/css'
import { ApiError } from '../../api'
import { loginDestination } from '../../router'
import AllocationBands from '../AllocationBands.vue'
import { useSession } from './store'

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
      <header class="brand"><span class="brand-mark" aria-hidden="true"></span>基金投顾中台</header>
      <AllocationBands />
      <p>基金组合配置示意</p>
    </section>
    <section class="entry-content">
      <div class="entry-panel">
        <h1>登录工作台</h1>
        <p class="entry-subtitle">组合产品管理</p>
        <p v-if="resume && !message" class="login-resume">请登录后继续访问。</p>
        <form class="login-form" :aria-busy="pending" @submit.prevent="submit">
          <label for="username">用户名</label>
          <input id="username" ref="usernameInput" v-model="username" required maxlength="64"
            autocomplete="username" :disabled="pending" :aria-invalid="credentialError || usernameError || undefined"
            :aria-describedby="credentialError || usernameError ? 'login-error' : undefined">
          <label for="password">密码</label>
          <input id="password" ref="passwordInput" v-model="password" type="password" required
            maxlength="256" autocomplete="current-password" :disabled="pending"
            :aria-invalid="credentialError || undefined"
            :aria-describedby="credentialError ? 'login-error' : undefined">
          <p v-if="message" id="login-error" class="form-error" role="alert">{{ message }}</p>
          <ElButton class="login-button" type="primary" native-type="submit" :loading="pending" :disabled="pending">
            {{ pending ? '正在登录…' : '登录' }}
          </ElButton>
        </form>
      </div>
    </section>
  </main>
</template>
