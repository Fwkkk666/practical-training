<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ApiError } from '../../api'
import { ordersApi } from './api'
import { formatTime, statusLabel, suitabilityLabel, type SignOrder } from './model'

const route = useRoute()
const records = ref<SignOrder[]>([])
const loading = ref(false)
const error = ref('')
const target = computed(() => records.value.find(record => record.id === route.query.id))
const orderedRecords = computed(() => {
  const first = target.value
  return first ? [first, ...records.value.filter(item => item !== first)] : records.value
})

async function refresh() {
  loading.value = true
  error.value = ''
  try {
    records.value = await ordersApi.records()
  } catch (err) {
    error.value = err instanceof ApiError ? err.message : '暂时无法加载签约记录，请稍后重试'
  } finally {
    loading.value = false
  }
}
onMounted(refresh)
</script>

<template>
  <section class="records-page">
    <header>
      <h1>我的签约记录</h1>
      <button class="quiet-button" type="button" :disabled="loading" @click="refresh">刷新</button>
    </header>
    <div class="records-panel">
      <p v-if="loading" role="status">正在加载记录…</p>
      <p v-else-if="error" role="alert">{{ error }}</p>
      <p v-else-if="!records.length">暂无签约记录。</p>
      <ul v-else class="record-list">
        <li v-for="record in orderedRecords" :key="record.id" class="record-card"
          :class="{ highlighted: record === target }">
          <div class="record-head">
            <strong>{{ record.productName }} <small>v{{ record.version }}</small></strong>
            <span class="record-status">{{ statusLabel(record.status) }}</span>
          </div>
          <dl class="receipt-facts">
            <div><dt>签约时间</dt><dd>{{ formatTime(record.createdAt) }}</dd></div>
            <div><dt>适当性结果</dt><dd>{{ suitabilityLabel(record.suitabilityResult) }}</dd></div>
            <div><dt>回执编号</dt><dd>{{ record.receiptCode }}</dd></div>
          </dl>
          <details>
            <summary>回执详情与确认文件</summary>
            <p class="record-meta">产品 ID　{{ record.productId }}</p>
            <p class="record-meta">{{ record.receiptMessage }}</p>
            <p v-if="record.confirmations.length" class="record-meta">
              已确认
              <span v-for="(document, index) in record.confirmations" :key="document.code">
                {{ index ? '、' : '' }}《{{ document.title }}》
              </span>
            </p>
          </details>
        </li>
      </ul>
    </div>
  </section>
</template>

<style scoped>
.records-page { padding: clamp(1.5rem, 5vw, 4rem); }
header { display: flex; justify-content: space-between; align-items: center; gap: 1rem; flex-wrap: wrap; margin-bottom: 1.5rem; }
h1 { margin: 0; font-size: clamp(1.75rem, 3vw, 2.65rem); }
.records-panel { background: var(--paper); border: 1px solid var(--line); border-radius: 1rem; padding: 1.25rem; overflow-wrap: anywhere; }
.record-list { list-style: none; margin: 0; padding: 0; display: grid; gap: .75rem; }
.record-card.highlighted { border-color: var(--pine); background: #eef7f4; }
.record-card { border: 1px solid var(--line); border-radius: .75rem; padding: .85rem; background: #fbfdfc; }
.record-head { display: flex; justify-content: space-between; gap: .75rem; flex-wrap: wrap; }
.record-status { font-size: .8rem; color: #136a3f; background: #dff3e8; border-radius: 999px; padding: .1rem .5rem; align-self: start; }
.record-meta { margin: .35rem 0 0; font-size: .85rem; }
small { margin-left: .35rem; color: var(--muted); font-weight: 400; }
.receipt-facts { display: grid; grid-template-columns: repeat(3, minmax(0,1fr)); gap: .65rem; }
dt { color: var(--muted); font-size: .82rem; }
dd { margin: .35rem 0 0; font-weight: 600; font-size: .94rem; }
summary { cursor: pointer; color: var(--pine); font-size: .9rem; }
@media (max-width: 1060px) {
  .receipt-facts { grid-template-columns: 1fr; }
  .receipt-facts div { display: grid; grid-template-columns: 5rem 1fr; align-items: baseline; }
  dd { margin: 0; }
}
</style>
