<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { pct, type Point } from './model'

const props = defineProps<{ points: Point[]; benchmark: string }>()
const host = ref<HTMLElement>()
const width = ref(600)
const cursor = ref<number | null>(null)
const current = computed(() => cursor.value === null ? null : props.points[cursor.value])
watch(() => props.points, () => { cursor.value = null })
const resize = new ResizeObserver(([entry]) => { width.value = Math.max(200, entry.contentRect.width) })
onMounted(() => resize.observe(host.value!))
onUnmounted(() => resize.disconnect())

const left = 54
const bottom = 195
const right = computed(() => width.value - 8)
const x = (i: number) => left + (right.value - left) * i / (props.points.length - 1)
const scale = computed(() => {
  let low = 0, high = 0
  for (const row of props.points) {
    low = Math.min(low, Number(row.product), Number(row.benchmark))
    high = Math.max(high, Number(row.product), Number(row.benchmark))
  }
  const step = Math.max(0.0001, Math.ceil((high - low) * 1000 / 4) / 1000)
  const max = Math.ceil(high / step) * step
  const count = Math.max(4, Math.ceil((max - low) / step))
  return Array.from({ length: count + 1 }, (_, i) => max - step * i)
})
const y = (n: number) => 12 + (bottom - 12) * (scale.value[0] - n) / (scale.value[0] - scale.value.at(-1)!)
const labels = computed(() => {
  const count = Math.min(props.points.length - 1, width.value < 480 ? 2 : 4)
  return Array.from({ length: count + 1 }, (_, j) => {
    const i = Math.round(j * (props.points.length - 1) / count)
    return { x: x(i), date: props.points[i].date.slice(width.value < 480 ? 5 : 0),
      anchor: j === 0 ? 'start' : j === count ? 'end' : 'middle' }
  })
})
function path(key: 'product' | 'benchmark') {
  let command = 'M', d = ''
  props.points.forEach((row, index) => {
    if (row[key] === null) { command = 'M'; return }
    d += command + x(index).toFixed(2) + ' ' + y(Number(row[key])).toFixed(2)
    command = 'L'
  })
  return d
}
const line = computed(() => path('product'))
const baseline = computed(() => path('benchmark'))
function select(i: number) {
  cursor.value = Math.max(0, Math.min(i, props.points.length - 1))
}
function locate(event: PointerEvent) {
  const pos = event.clientX - host.value!.getBoundingClientRect().left
  select(Math.round((pos - left) / (right.value - left) * (props.points.length - 1)))
}
</script>

<template>
  <div ref="host" class="plot">
    <div v-if="points.length < 2" class="no-history">区间历史不足或估值缺失，暂无可比走势</div>
    <svg v-else width="100%" height="224" role="img" tabindex="0" aria-label="区间收益走势，可按左右键逐日查看"
      @pointermove="locate" @pointerdown="locate" @pointerleave="cursor = null" @blur="cursor = null"
      @focus="select(points.length - 1)" @keydown.left.prevent="select((cursor ?? points.length) - 1)"
      @keydown.right.prevent="select((cursor ?? -1) + 1)">
      <defs><linearGradient id="market-fill" x2="0" y2="1">
        <stop stop-color="#159379" stop-opacity=".18"/><stop offset="1" stop-color="#159379" stop-opacity="0"/>
      </linearGradient></defs>
      <g v-for="n in scale" :key="n">
        <line :x1="left" :x2="right" :y1="y(n)" :y2="y(n)" stroke="#d6e4e0" stroke-dasharray="4 4"/>
        <text x="0" :y="y(n) + 4">{{ Number((n * 100).toFixed(2)) }}%</text>
      </g>
      <text v-for="label in labels" :key="label.x" :x="label.x" y="221"
        :text-anchor="label.anchor">{{ label.date }}</text>
      <path :d="line + 'L' + right + ' ' + bottom + 'H' + left + 'Z'" fill="url(#market-fill)"/>
      <path :d="baseline" fill="none" stroke="#cb862e" stroke-width="1.7"/>
      <path data-testid="product-curve" :d="line" fill="none" stroke="#097963" stroke-width="2.3" stroke-linejoin="round"/>
      <circle :cx="right" :cy="y(Number(points.at(-1)?.product))" r="4" fill="#097963"/>
      <line v-if="cursor !== null" :x1="x(cursor)" :x2="x(cursor)" y1="12" :y2="bottom" stroke="#456067" stroke-dasharray="3 3"/>
    </svg>
    <div class="tooltip" v-if="current && cursor !== null"
      :style="{ left: Math.max(0, Math.min(width - 155, x(cursor) + 8)) + 'px' }">
      {{ current.date }}<br>本组合　{{ pct(current.product) }}<br>{{ benchmark }}　{{ pct(current.benchmark) }}
    </div>
  </div>
</template>

<style scoped>
.plot { height:224px; position:relative; fill:var(--muted); font-size:11px; }
svg { touch-action:pan-y; }
.no-history { display:grid; place-items:center; height:100%; color:var(--muted); font-size:14px; }
.tooltip { position:absolute; top:10px; pointer-events:none; background:#102f36eb; color:white; padding:10px 12px; border-radius:8px; font-size:12px; line-height:1.8; }
</style>
