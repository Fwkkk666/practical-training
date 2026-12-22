<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElButton } from 'element-plus'
import 'element-plus/es/components/button/style/css'
import { api } from '../api'
import AllocationBands from './AllocationBands.vue'

const health = ref('正在检查')
const loading = ref(false)
async function check() {
  if (loading.value) return
  loading.value = true
  try {
    await api<{ database: string }>('/api/health')
    health.value = '数据库已连接'
  } catch {
    health.value = '连接暂不可用'
  } finally {
    loading.value = false
  }
}
onMounted(check)
</script>

<template>
  <main class="entry">
    <section class="entry-art">
      <header class="brand">基金投顾中台</header>
      <AllocationBands />
      <p>基金组合配置示意</p>
    </section>
    <section class="entry-content">
      <div class="entry-panel">
        <h1>组合产品管理</h1>
        <p>工程骨架已启动，身份验证将在登录阶段接入。</p>
        <p role="status">{{ health }}</p>
        <ElButton :loading="loading" @click="check">重新检查</ElButton>
      </div>
    </section>
  </main>
</template>
