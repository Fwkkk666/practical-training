<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError } from '../../api'
import { permissions } from '../session/model'
import { useSession } from '../session/store'
import { detail, direction, list, money, pct, periods, risks, type Page, type Period, type Detail } from './model'
import AllocationView from './AllocationView.vue'
import ReturnChart from './ReturnChart.vue'

const route = useRoute()
const router = useRouter()
const session = useSession()
const q = ref(''), risk = ref(''), page = ref(1)
const catalog = ref<Page>()
const listError = ref(''), detailError = ref('')
const loading = ref(false)
const product = ref<Detail>()
const period = ref<Period>('3m')
const tabs = ['目标配置', '我的持仓报告', '策略介绍', '交易规则']
const tab = ref(0)
const retry = ref(0)
const refreshList = ref(0)
const failedSelection = ref('')
const requested = computed(() => typeof route.query.id === 'string' ? route.query.id : '')
const selected = computed(() => requested.value || failedSelection.value || catalog.value?.items[0]?.product.id)
const pages = computed(() => catalog.value ? Math.max(1, Math.ceil(catalog.value.total / catalog.value.size)) : 1)

function message(error: unknown) {
  if (error instanceof ApiError) {
    if (error.status === 404) return '产品不存在或暂未开放'
    return error.message + (error.requestId ? ' · ' + error.requestId : '')
  }
  return '连接失败，请重试'
}
function windowTop() {
  if (matchMedia('(max-width: 1100px)').matches) window.scrollTo(0, 0)
}
function resetSelection() {
  if (requested.value) void router.replace({ name: 'market' })
}
// 刷新目录时保留失败产品的提示，避免桌面默认选中补位产品并显示新的签约入口。
function invalidate(id: string, reason: string) {
  failedSelection.value = id
  product.value = undefined
  detailError.value = reason
  refreshList.value++
}
watch([q, risk, page, requested, retry], () => { failedSelection.value = '' })
watch([q, risk], () => { page.value = 1; resetSelection() })
watch(page, resetSelection)
watch([q, risk, page, retry, refreshList], ([name, level, index], previous, onCleanup) => {
  const controller = new AbortController()
  listError.value = ''
  loading.value = true
  catalog.value = undefined
  const timer = setTimeout(async () => {
    try {
      const response = await list(name.trim(), level, index, controller.signal)
      if (!controller.signal.aborted) catalog.value = response
    } catch (error) {
      if (!controller.signal.aborted) listError.value = message(error)
    } finally {
      if (!controller.signal.aborted) loading.value = false
    }
  }, previous.length && previous[0] !== name ? 220 : 0)
  onCleanup(() => { clearTimeout(timer); controller.abort() })
}, { immediate: true })

watch(selected, () => { period.value = '3m'; tab.value = 0 })
watch([selected, period, retry], async ([id, range], _, onCleanup) => {
  const controller = new AbortController()
  onCleanup(() => controller.abort())
  product.value = undefined
  detailError.value = ''
  if (!id) return
  if (!/^[a-zA-Z0-9_-]{1,64}$/.test(id)) { detailError.value = '产品不存在或暂未开放'; return }
  try {
    const response = await detail(id, range, controller.signal)
    if (!controller.signal.aborted) product.value = response
  } catch (error) {
    if (controller.signal.aborted) return
    if (error instanceof ApiError && error.status === 404) invalidate(id, message(error))
    else detailError.value = message(error)
  }
}, { immediate: true })
const checking = ref(false)
let check: AbortController | undefined
function cancelCheck() {
  check?.abort()
  check = undefined
  checking.value = false
}
watch([q, risk, page, requested, selected, period, retry], cancelCheck, { flush: 'sync' })
onBeforeUnmount(cancelCheck)

async function openOrders() {
  const current = product.value?.product
  if (!current || checking.value || !session.hasPermission(permissions.orders)) return
  const controller = new AbortController()
  check = controller
  checking.value = true
  try {
    const fresh = await detail(current.id, period.value, controller.signal)
    if (controller.signal.aborted) return
    if (fresh.product.id !== current.id || fresh.product.version !== current.version) {
      invalidate(current.id, '产品版本已更新，请刷新后重新确认')
      return
    }
    await router.push({ name: 'orders', query: { productId: current.id, version: current.version } })
  } catch (error) {
    if (controller.signal.aborted) return
    invalidate(current.id, error instanceof ApiError && error.status === 404
      ? '产品不存在或暂未开放，请刷新后重试' : '暂时无法核实产品状态，请刷新后重试')
  } finally {
    if (check === controller) cancelCheck()
  }
}

const info = computed(() => product.value?.product)
const stats = computed(() => product.value?.summary)
const result = computed(() => product.value?.performance)
const terms = computed(() => product.value?.terms)
</script>

<template>
  <section class="market" :class="{ expanded: requested }">
    <aside class="panel products">
      <div class="filters">
        <h1>产品专区 <small v-if="catalog">{{ catalog.total }} 只</small></h1>
        <div class="inputs">
          <input v-model="q" type="search" aria-label="搜索产品名称或代码" placeholder="搜索名称或代码" maxlength="40">
          <select v-model="risk" aria-label="风险等级">
            <option value="">全部风险</option>
            <option v-for="(label, code) in risks" :value="code" :key="code">{{ code }} {{ label }}</option>
          </select>
        </div>
      </div>
      <div v-if="listError" class="empty" role="alert">{{ listError }} <button @click="retry++">重试</button></div>
      <div v-else-if="loading" class="empty" role="status">正在读取产品…</div>
      <div v-else-if="!catalog?.items.length" class="empty">没有符合条件的产品</div>
      <template v-else>
        <RouterLink v-for="{ product: item, summary } in catalog.items" :key="item.id"
          class="item" :class="{ chosen: selected === item.id }" :to="{ name:'market', query:{ id:item.id } }"
          @click="windowTop">
          <div><strong>{{ item.name }}</strong><small>{{ item.code }} · {{ item.type }}</small></div>
          <div class="returns"><b :class="direction(summary.year)">{{ pct(summary.year) }}</b><small>近一年收益</small></div>
          <div class="meta"><span :class="['badge', item.risk]">{{ item.risk }} {{ risks[item.risk] }}</span>
            {{ money(item.minimum) }} 元起</div>
        </RouterLink>
        <nav aria-label="产品翻页">
          <button :disabled="page <= 1" aria-label="上一页" @click="page--">‹</button>
          <span>{{ page }} / {{ pages }}</span>
          <button :disabled="page >= pages" aria-label="下一页" @click="page++">›</button>
        </nav>
      </template>
      <small class="data-note" v-if="catalog?.items.length">实训数据仅供演示。请选取投委会已上架的产品进行模拟签约。</small>
    </aside>
    <div class="detail" aria-live="polite">
      <button v-if="requested" class="back" @click="resetSelection">‹　返回产品列表</button>
      <div v-if="detailError" class="empty panel" role="alert">
        {{ detailError }} <button @click="retry++">重试</button>
        <button v-if="requested" @click="resetSelection">返回列表</button>
      </div>
      <template v-else-if="product && info && stats && terms && result">
        <article class="panel">
          <div class="headline">
            <div><h2>{{ info.name }} <span :class="['badge', info.risk]">{{ info.risk }} {{ risks[info.risk] }}</span></h2>
              <small>{{ info.code }} · {{ info.type }} · {{ info.listedAt }} 上架</small></div>
            <button v-if="session.hasPermission(permissions.orders)" class="primary-button"
              :disabled="checking" @click="openOrders">{{ checking ? '正在核实…' : '模拟签约　→' }}</button>
          </div>
          <div class="metrics">
            <div><small>近一年收益率</small><b :class="direction(stats.year)">{{ pct(stats.year) }}</b></div>
            <div><small>最新净值</small><b>{{ stats.nav === null ? '—' : Number(stats.nav).toFixed(4) }}</b></div>
            <div><small>日涨跌幅</small><b :class="direction(stats.daily)">{{ pct(stats.daily) }}</b></div>
            <div><small>首次起购（元）</small><b>{{ money(info.minimum) }}</b></div>
          </div>
          <div class="charthead">
            <h3>收益走势</h3>
            <div class="ranges">
              <button v-for="(label, key) in periods" :key="key" :aria-pressed="period === key"
                @click="period = key">{{ label }}</button>
            </div>
          </div>
          <div class="legend">
            <span><i></i>本组合 <b data-testid="gain">{{ pct(result.gain) }}</b></span>
            <span><i class="gold"></i>{{ terms.benchmark }} <b>{{ pct(result.points.at(-1)?.benchmark) }}</b></span>
            <span>最大回撤 <b>{{ pct(result.drawdown, false) }}</b></span>
          </div>
          <ReturnChart :points="result.points" :benchmark="terms.benchmark"/>
          <div class="source"><span>{{ info.source }}</span><span>{{ stats.asOf ? '估值日 ' + stats.asOf : '暂无估值' }}</span></div>
        </article>
        <article class="panel lower fdr-reveal">
          <div class="tabs">
            <button v-for="(name, i) in tabs" :key="name" :aria-pressed="tab === i" @click="tab = i">{{ name }}</button>
          </div>
          <AllocationView v-if="tab === 0" :data="product.target" :report="false"/>
          <AllocationView v-else-if="tab === 1 && product.report" :data="product.report" report/>
          <div v-else-if="tab === 1" class="empty">暂无可披露的本人持仓报告</div>
          <dl v-else-if="tab === 2">
            <dt>投资策略</dt><dd>{{ terms.strategy }}</dd><dt>产品特征</dt><dd>{{ terms.feature }}</dd>
            <dt>负责人</dt><dd>{{ terms.manager }}</dd>
          </dl>
          <dl v-else>
            <dt>首次起购</dt><dd>{{ money(info.minimum) }} 元</dd>
            <dt>每日转入上限</dt><dd>{{ money(terms.dailyLimit) }} 元</dd>
            <dt>交易时间</dt><dd>{{ terms.hours }}</dd><dt>服务费</dt><dd>{{ terms.fee }}</dd>
          </dl>
        </article>
        <p class="notice">{{ terms.warning }}</p>
      </template>
      <div v-else class="empty panel">{{ selected || loading ? '正在读取产品…' : '请调整搜索或筛选条件' }}</div>
    </div>
  </section>
</template>

<style scoped src="./market.css"></style>
