<script setup lang="ts">
import { useSession } from './session/store'
defineProps<{ title: string }>()
const session = useSession()
</script>

<template>
  <section class="status-panel">
    <h1>{{ title }}</h1>
    <RouterLink :to="session.user ? '/' : '/login'">{{ session.user ? '返回工作台' : '返回登录' }}</RouterLink>
  </section>
</template>
