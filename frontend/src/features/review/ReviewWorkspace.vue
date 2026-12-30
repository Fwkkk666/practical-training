<script setup lang="ts">
import { computed, nextTick, onMounted, ref, watch } from 'vue'
import { statusLabel } from '../product/model'
import { useSession } from '../session/store'
import { permissions } from '../session/model'
import { reviewApi } from './api'
import { formatTime, rejection, reviewError, stateLabel, type Detail, type QueueItem } from './model'
import ReviewActions from './ReviewActions.vue'
import ReviewHistory from './ReviewHistory.vue'
import ReviewSnapshot from './ReviewSnapshot.vue'

const session = useSession()
const stage = computed(() => [
  session.hasPermission(permissions.initial) && '运营初审',
  session.hasPermission(permissions.final) && '投委会终审',
].filter(Boolean).join(' / '))
const items = ref<QueueItem[]>([])
const pending = ref(true)
const search = ref('')
const activeId = ref('')
const detail = ref<Detail>()
const panel = ref<HTMLElement>()
const latest = computed(() => detail.value?.rounds.at(-1))
const loading = ref(true)
const opening = ref(false)
const saving = ref(false)
const error = ref('')
const notice = ref('')
const pendingCount = computed(() => items.value.filter(item => item.pending).length)
const results = computed(() => {
  const q = search.value.trim().toLowerCase()
  return items.value.filter(item => item.pending === pending.value &&
    (item.name.toLowerCase().includes(q) || item.code.toLowerCase().includes(q)))
})
let generation = 0

async function refresh() {
  if (saving.value) return
  loading.value = true
  opening.value = false
  generation++
  error.value = ''
  notice.value = ''
  detail.value = undefined
  try {
    items.value = await reviewApi.queue()
    const active = results.value.find(item => item.productId === activeId.value)
    await select(active ?? results.value[0])
  } catch (failure) {
    items.value = []
    error.value = reviewError(failure)
  } finally {
    loading.value = false
  }
}

async function select(item?: QueueItem, focus = false) {
  const attempt = ++generation
  activeId.value = item?.productId ?? ''
  detail.value = undefined
  error.value = ''
  notice.value = ''
  opening.value = !!item
  if (!item) return
  try {
    const value = await reviewApi.detail(item.productId)
    if (attempt !== generation) return
    if (value.version !== item.version) {
      error.value = '产品版本已变更，请刷新队列。'
      return
    }
    detail.value = value
    if (focus) {
      opening.value = false
      await focusPanel()
    }
  } catch (failure) {
    if (attempt === generation) error.value = reviewError(failure)
  } finally {
    if (attempt === generation) opening.value = false
  }
}

async function focusPanel() {
  await nextTick()
  panel.value?.focus({ preventScroll: true })
  panel.value?.scrollIntoView({ block: 'start' })
}

function changed(value: Detail) {
  const item = items.value.find(entry => entry.productId === value.productId)
  if (!item) return
  item.version = value.version
  item.status = value.status
  item.pending = false
  pending.value = false
  detail.value = value
  notice.value = value.status === 'REJECTED' ? '已退回投顾' : value.status === 'PENDING_FINAL'
    ? '初审通过，已转交投委会终审' : stateLabel(value)
  void focusPanel()
}

watch(results, entries => {
  if (!loading.value && !entries.some(item => item.productId === activeId.value)) void select(entries[0])
})
onMounted(refresh)
</script>

<template>
  <section class="module review-workspace">
    <header class="title">
      <div><span class="stage">{{ stage }}</span><h1>产品审核</h1></div>
      <button class="quiet-button" :disabled="loading || saving" @click="refresh">刷新队列</button>
    </header>
    <p v-if="error" class="alert" role="alert">{{ error }}</p>
    <div class="layout">
      <aside aria-label="审核队列">
        <div class="tabs">
          <button :aria-pressed="pending" :disabled="loading || saving" @click="pending = true">
            待我审核 <span>{{ pendingCount }}</span>
          </button>
          <button :aria-pressed="!pending" :disabled="loading || saving" @click="pending = false">审核记录</button>
        </div>
        <input v-model="search" type="search" aria-label="搜索审核产品" placeholder="搜索产品名称或代码" :disabled="loading || saving" />
        <p v-if="loading" role="status">正在加载审核队列…</p>
        <ul v-else-if="results.length">
          <li v-for="item in results" :key="item.productId">
            <button class="queue-row" :aria-pressed="activeId === item.productId" :disabled="saving" @click="select(item, true)">
              <span class="item-head"><strong>{{ item.name }}</strong><b>{{ item.riskLevel }}</b></span>
              <span>{{ item.code }} · 送审 v{{ item.submittedVersion }}</span>
              <span>{{ item.submittedBy }} · {{ statusLabel(item.status) }}</span>
              <time :datetime="item.submittedAt">{{ formatTime(item.submittedAt) }}</time>
            </button>
          </li>
        </ul>
        <p v-else-if="!error" role="status">{{ search ? '没有匹配的产品' : pending ? '暂无待审产品' : '暂无审核记录' }}</p>
      </aside>
      <article ref="panel" tabindex="-1" aria-label="审核详情" :aria-busy="saving || opening">
        <p v-if="opening || loading" role="status">正在读取送审资料…</p>
        <template v-else-if="detail && latest">
          <p v-if="notice" class="notice" role="status">{{ notice }}</p>
          <div class="detail-heading">
            <div>
              <span class="code">{{ latest.snapshot.code }} · 第 {{ detail.rounds.length }} 轮 · 送审 v{{ latest.submittedVersion }}</span>
              <h2>{{ latest.snapshot.name }}</h2>
            </div>
            <strong class="badge" :data-status="detail.status">{{ stateLabel(detail) }}</strong>
          </div>
          <p class="byline">{{ latest.submittedBy }} 提交于 {{ formatTime(latest.submittedAt) }}</p>
          <p v-if="rejection(latest)" class="alert">驳回理由　{{ rejection(latest) }}</p>
          <p v-if="detail.status === 'PENDING_FINAL'" class="initial">
            初审已通过 · {{ latest.initial?.reviewer }} {{ latest.initial?.reason }}
          </p>
          <ReviewSnapshot :snapshot="latest.snapshot" />
          <ReviewActions :key="detail.productId + ':' + detail.version" :detail="detail" :pending="pending"
            @changed="changed" @busy="saving = $event" @reload="refresh" />
          <ReviewHistory :detail="detail" hide-current-snapshot />
        </template>
        <div v-else class="empty">
          <svg viewBox="0 0 88 72" width="88" fill="none" aria-hidden="true">
            <circle cx="44" cy="36" r="36" fill="#e7f3ef"/>
            <g stroke="#246559" stroke-width="1.8" stroke-linejoin="round" stroke-linecap="round">
              <rect x="26" y="14" width="36" height="45" rx="5" fill="white"/>
              <path d="M35 25h18m-18 8h12m-12 8h7"/>
              <circle cx="57" cy="49" r="11" fill="#bfe7d7"/>
              <path d="m65 57 9 9"/>
            </g>
          </svg>
          <h2>{{ error ? '暂时无法读取审核详情' : '审核详情' }}</h2>
          <p>{{ error ? '请刷新队列后重试。' : '选择一份申请，查看送审资料、目标配置与历次审核结论。' }}</p>
        </div>
      </article>
    </div>
  </section>
</template>

<style scoped>
.review-workspace { max-width: 90rem; margin: 0 auto; padding: clamp(1rem, 3.2vw, 3rem); overflow-wrap: anywhere; }
.title, .item-head, .detail-heading { display: flex; align-items: center; justify-content: space-between; gap: .8rem; }
.title { margin-bottom: 1.5rem; }
.stage { font-size: .8rem; font-weight: 700; color: var(--pine); letter-spacing: .1em; }
h1 { margin: .4rem 0 0; }
h2 { margin: .35rem 0 0; font-size: clamp(1.2rem, 2.2vw, 1.6rem); }
.layout { display: grid; grid-template-columns: minmax(15rem, 18rem) minmax(0, 1fr); gap: 1.25rem; align-items: start; }
aside, article { min-width: 0; background: var(--paper); border: 1px solid var(--line); border-radius: 1rem; }
aside { padding: 0 1rem 1rem; position: sticky; top: 1rem; }
article { padding: clamp(1rem, 2vw, 1.75rem); scroll-margin-top: 1rem; }
article:focus { outline: none; }
aside p { font-size: .9rem; text-align: center; margin: 1.25rem auto; }
.tabs { display: grid; grid-template-columns: 1.2fr 1fr; border-bottom: 1px solid var(--line); }
.tabs button { background: transparent; padding: 1rem .2rem; color: var(--muted); border: 0; border-bottom: 2px solid transparent; font-weight: 650; font-size: .93rem; }
.tabs button[aria-pressed=true] { border-color: var(--pine); color: var(--pine); }
.tabs span, .badge, .item-head b { padding: .16rem .52rem; border-radius: 1rem; font-size: .8rem; font-weight: 650; color: var(--pine); background: #dff1eb; }
button:not(:disabled) { cursor: pointer; }
input { margin: 1rem 0 .75rem; width: 100%; padding: .65rem .75rem; border: 1px solid #c4d6d1; border-radius: .5rem; font-size: .9rem; }
ul { list-style: none; margin: 0 -.35rem; padding: .35rem; display: grid; gap: .45rem; max-height: 65vh; overflow-y: auto; }
.queue-row { width: 100%; padding: .8rem; text-align: left; display: grid; gap: .35rem; color: var(--muted); font-size: .8rem; background: white; border: 1px solid transparent; border-radius: .65rem; }
.queue-row:hover { background: #f3f8f7; }
.queue-row[aria-pressed=true] { background: #edf7f3; border-color: #85b9aa; box-shadow: inset .2rem 0 var(--pine); }
.item-head { font-size: .98rem; color: var(--ink); }
.item-head b { flex: none; border-radius: .35rem; background: #eef0ee; color: #485c59; }
.detail-heading { flex-wrap: wrap; }
.badge { padding: .35rem .7rem; }
.badge[data-status=REJECTED] { background: #fff1eb; color: #933925; }
.code, .byline { font-size: .86rem; color: var(--muted); }
.byline { margin: .5rem 0 1rem; }
.alert, .notice, .initial { font-size: .91rem; color: var(--pine); background: #e5f4ee; border-radius: .55rem; margin: 0 0 1rem; padding: .75rem 1rem; white-space: pre-wrap; }
.alert { background: #fff1eb; color: #933925; }
.initial { color: var(--muted); background: #f3f7fa; }
.empty { text-align: center; padding: 4rem 1rem; }
@media (max-width: 1060px) {
  .layout { grid-template-columns: minmax(0, 1fr); }
  aside { position: static; }
  ul { grid-template-columns: repeat(auto-fit, minmax(min(100%, 14rem), 1fr)); max-height: 16rem; }
}
@media (max-width: 540px) {
  .title { margin-bottom: 1rem; }
  ul { max-height: 10rem; }
  .empty { padding: 1.5rem .2rem; }
}
</style>
