<script setup lang="ts">
defineProps<{ title: string }>()
</script>

<template>
  <main class="status-panel">
    <h1>{{ title }}</h1>
    <RouterLink to="/">返回首页</RouterLink>
  </main>
</template>
