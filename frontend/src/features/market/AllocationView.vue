<script setup lang="ts">
import { computed } from 'vue'
import type { Allocation } from './model'

const props = defineProps<{ data: Allocation; report: boolean }>()
const colors = ['#126d60','#55b8a4','#e8a74b','#687eb1','#9276b5','#889c9e']
const groups = computed(() => {
  const totals = new Map<string, number>()
  for (const fund of props.data.funds) {
    if (fund.weight == null) return []
    const key = props.report ? fund.name : fund.category ?? '其他'
    totals.set(key, (totals.get(key) ?? 0) + Math.round(Number(fund.weight) * 100))
  }
  if (props.data.cash == null) return []
  totals.set('现金', Math.round(Number(props.data.cash) * 100))
  let offset = 0
  return Array.from(totals, ([name, weight], i) => {
    const start = offset
    offset += weight
    return { name, value: (weight / 100).toFixed(2), color: colors[i % colors.length],
      range: start / 100 + '% ' + offset / 100 + '%' }
  })
})
const gradient = computed(() => groups.value.map(g => g.color + ' ' + g.range).join(','))
function weight(value: string | null) { return value === null ? '—' : value + '%' }
</script>

<template>
  <p class="caption">{{ report ? '本人持仓快照 · 估值日' : '目标配置 · 生效日' }} {{ data.date }}
    <span v-if="!report"> · 非实际持仓</span></p>
  <div class="allocation">
    <div class="distribution" v-if="groups.length">
      <div class="ring" :style="{background: 'conic-gradient(' + gradient + ')'}">
        <span>{{ data.funds.length }} 只<small>基金</small></span>
      </div>
      <div class="keys">
        <div v-for="group in groups" :key="group.name">
          <i :style="{ background: group.color }"></i>{{ group.name }}　{{ group.value }}%
        </div>
      </div>
    </div>
    <p v-else>暂无完整占比数据</p>
    <table>
      <thead><tr><th>基金名称</th><th>代码</th><th>{{ report ? '持仓占比' : '目标比例' }}</th></tr></thead>
      <tbody>
        <tr v-for="fund in data.funds" :key="fund.code">
          <td>{{ fund.name }}</td><td>{{ fund.code }}</td><td>{{ weight(fund.weight) }}</td>
        </tr>
        <tr><td>现金</td><td>—</td><td>{{ weight(data.cash) }}</td></tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.caption, small, th { color:var(--muted); font-size:12px; font-weight:400; }
.allocation { display:grid; grid-template-columns:1fr 1.1fr; gap:18px; align-items:center; }
.distribution { display:flex; flex-wrap:wrap; gap:16px; align-items:center; justify-content:space-evenly; }
.ring,.ring span { display:grid; justify-items:center; align-content:center; width:126px; height:126px; border-radius:50%; }
.ring span { background:white; width:90px; height:90px; font-size:19px; font-weight:650; }
.keys { display:grid; gap:8px; font-size:12px; }
i { display:inline-block; width:8px; height:8px; border-radius:50%; margin-right:6px; }
table { width:100%; border-collapse:collapse; text-align:left; font-size:13px; }
td,th { padding:8px 2px; border-bottom:1px solid var(--line); }
td:last-child,th:last-child { text-align:right; white-space:nowrap; }
@container (max-width: 680px) { .allocation { grid-template-columns:1fr; } }
@media(max-width:380px) { .ring { width:104px; height:104px; } .ring span { width:76px; height:76px; } }
</style>
