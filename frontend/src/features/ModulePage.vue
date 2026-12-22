<script setup lang="ts">
defineProps<{ item: { title: string; description: string } }>()
</script>

<template>
  <section class="module">
    <h1>{{ item.title }}</h1>
    <p>{{ item.description }}</p>
    <p>待接入</p>
  </section>
</template>
