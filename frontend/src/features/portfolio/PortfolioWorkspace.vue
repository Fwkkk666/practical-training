<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import { ApiError } from '../../api'
import { productsApi } from '../product/api'
import { statusLabel, type ProductSummary } from '../product/model'
import { permissions } from '../session/model'
import { useSession } from '../session/store'
import { portfolioApi } from './api'
import { defaultProductId, hasOpeningRisk, validateAllocation, type Configuration, type Fund, type Holding, type Validation } from './model'

const route = useRoute()
const router = useRouter()
const session = useSession()
const products = ref<ProductSummary[]>([])
const config = ref<Configuration | null>(null)
const pool = ref<Fund[]>([])
const rows = ref<Holding[]>([])
const note = ref('')
const query = ref('')
const loading = ref(true)
const saving = ref(false)
const checking = ref(false)
const error = ref('')
const notice = ref('')
const stale = ref(false)
const serverValidation = ref<Validation | null>(null)
const baseline = ref('')
let generation = 0
const fingerprint = () => JSON.stringify({ funds: rows.value, note: note.value })
const dirty = computed(() => !!config.value && fingerprint() !== baseline.value)
const busy = computed(() => loading.value || saving.value || checking.value)
const editable = computed(() => !!config.value?.editable && session.hasPermission(permissions.portfolio))
const selectedId = computed(() => typeof route.query.productId === 'string' ? route.query.productId : '')
const product = computed(() => products.value.find(item => item.id === config.value?.productId))
const noEditableProducts = computed(() => products.value.length > 0
  && !products.value.some(item => item.status === 'DRAFT' || item.status === 'REJECTED'))
const available = computed(() => {
  const search = query.value.trim().toLocaleLowerCase()
  return pool.value.filter(fund => fund.code.includes(search) || fund.name.toLocaleLowerCase().includes(search))
})
const local = computed(() => config.value
  ? validateAllocation(rows.value, note.value, config.value.rules, pool.value, false) : null)
const report = computed(() => serverValidation.value ?? local.value)
const payload = () => rows.value.map(row => ({ code: row.code, weight: row.weight }))

function fail(reason: unknown) {
  error.value = reason instanceof Error ? reason.message : '请求失败，请重试'
  if (reason instanceof ApiError) {
    if (reason.requestId) error.value += `（请求编号：${reason.requestId}）`
    if (reason.status === 409) stale.value = true
    if (reason.code === 'INVALID_ALLOCATION' && reason.data) serverValidation.value = reason.data as Validation
  }
}

function accept(value: Configuration) {
  config.value = value
  rows.value = value.funds.map(row => ({ ...row }))
  note.value = value.concentrationNote
  baseline.value = fingerprint()
  stale.value = false
  serverValidation.value = null
  const item = products.value.find(item => item.id === value.productId)
  if (item) { item.version = value.version; item.status = value.status }
}

async function load(id: string) {
  const attempt = ++generation
  loading.value = true
  config.value = null
  rows.value = []
  pool.value = []
  error.value = ''
  notice.value = ''
  serverValidation.value = null
  query.value = ''
  try {
    if (id) {
      const [value, funds] = await Promise.all([portfolioApi.get(id), portfolioApi.funds(id)])
      if (attempt !== generation) return
      pool.value = funds
      accept(value)
    }
  } catch (reason) {
    if (attempt === generation) fail(reason)
  } finally {
    if (attempt === generation) loading.value = false
  }
}

async function start() {
  loading.value = true
  error.value = ''
  try {
    products.value = await productsApi.list()
    await loadSelection(selectedId.value)
  } catch (reason) { fail(reason); loading.value = false }
}

async function loadSelection(id: string) {
  const fallback = defaultProductId(products.value)
  if (!id && fallback) {
    await router.replace({ name: 'portfolio', query: { productId: fallback } })
  } else await load(id)
}

function canDiscard() { return !dirty.value || window.confirm('有尚未保存的基金配置，确定放弃修改吗？') }
async function selectProduct(event: Event) {
  const select = event.target as HTMLSelectElement
  const id = select.value
  if (!canDiscard()) { select.value = selectedId.value; return }
  baseline.value = fingerprint()
  await router.replace({ name: 'portfolio', query: { productId: id } })
}
async function reload() {
  if (canDiscard()) await start()
}

function changed() {
  notice.value = ''
  error.value = ''
  serverValidation.value = null
}
function add(fund: Fund) {
  if (!editable.value || busy.value || rows.value.some(row => row.code === fund.code)) return
  rows.value.push({ code: fund.code, name: fund.name, category: fund.category, weight: '',
    lockDays: fund.lockDays, openingArrangement: fund.openingArrangement, riskNotice: fund.riskNotice })
  changed()
}
function remove(index: number) { rows.value.splice(index, 1); changed() }
function reset() {
  if (rows.value.length && !window.confirm('重置会清空本步基金配置，产品基本信息保持原样。确定清空吗？')) return
  rows.value = []
  note.value = ''
  changed()
}
async function save() {
  if (!config.value || !editable.value || busy.value || stale.value) return
  changed()
  if (!local.value?.valid) { error.value = '请先修正下方配置问题'; return }
  saving.value = true
  try {
    const value = await portfolioApi.save(config.value.productId, config.value.version, payload(), note.value)
    accept(value)
    notice.value = `配置已保存，当前版本 v${value.version}`
  } catch (reason) { fail(reason) } finally { saving.value = false }
}
async function validate() {
  if (!config.value || busy.value || stale.value) return
  checking.value = true
  error.value = ''
  notice.value = ''
  try {
    serverValidation.value = await portfolioApi.validate(config.value.productId, config.value.version, payload(), note.value)
    if (serverValidation.value.valid) notice.value = '配置校验通过。修改尚未保存时，请先保存再进入审核流程。'
  } catch (reason) { fail(reason) } finally { checking.value = false }
}

watch(selectedId, id => { void loadSelection(id) })
onMounted(() => { void start(); window.addEventListener('beforeunload', beforeUnload) })
onBeforeUnmount(() => { generation++; window.removeEventListener('beforeunload', beforeUnload) })
onBeforeRouteLeave(to => to.name === 'login' || to.name === 'forbidden' || !session.user
  || (!saving.value && canDiscard()))
onBeforeRouteUpdate((to, from) => {
  if (to.query.productId === from.query.productId) return true
  if (saving.value || !canDiscard()) return false
  baseline.value = fingerprint()
  return true
})
function beforeUnload(event: BeforeUnloadEvent) { if (dirty.value) event.preventDefault() }
</script>

<template>
  <section class="module portfolio-workspace" :aria-busy="busy">
    <header class="portfolio-heading">
      <div><span class="step-label">产品创建 · 第二步</span><h1>基金配置</h1><p>从可选基金池构建组合，现金比例随目标权重自动计算。</p></div>
      <RouterLink class="quiet-button" :to="{ name: 'products', query: { productId: selectedId || undefined } }">产品草稿</RouterLink>
    </header>

    <div class="portfolio-product-bar">
      <label for="portfolio-product">配置产品</label>
      <select id="portfolio-product" :value="selectedId" :disabled="busy || !products.length" @change="selectProduct">
        <option value="" disabled>请选择产品</option>
        <option v-for="item in products" :key="item.id" :value="item.id">{{ item.name }} · {{ statusLabel(item.status) }}</option>
      </select>
      <button class="quiet-button" :disabled="busy" @click="reload">重新加载</button>
    </div>
    <p v-if="error" class="portfolio-error" role="alert">{{ error }}</p>
    <p v-if="notice" class="portfolio-notice" role="status">{{ notice }}</p>
    <p v-if="loading" role="status">正在读取产品及可选基金…</p>
    <div v-else-if="!config" class="portfolio-empty">
      <h2>{{ error ? '暂时无法读取配置' : products.length ? '请选择要查看的产品' : '先创建一份产品草稿' }}</h2>
      <p>{{ error ? '可重新加载，或选择其他产品。' : products.length ? '可从上方产品列表选择并查看已保存的配置。' : '保存产品基本信息后，就可以在这里添加基金和设置目标比例。' }}</p>
      <RouterLink to="/advisor/products">前往产品草稿 →</RouterLink>
    </div>

    <template v-else>
      <div class="portfolio-context">
        <div><strong>{{ product?.name ?? '当前产品' }}</strong><span>{{ product?.code }} · v{{ config.version }} · {{ statusLabel(config.status) }}</span></div>
        <span v-if="dirty" class="unsaved-indicator">有未保存修改</span>
        <span v-else class="saved-indicator">已读取保存版本</span>
      </div>
      <p v-if="!editable" class="portfolio-notice">当前状态仅可查看配置，草稿和已驳回产品可编辑。</p>
      <p v-if="noEditableProducts" class="portfolio-notice">暂无可编辑产品，当前展示已保存配置及产品状态。</p>
      <p v-if="stale" class="portfolio-error" role="alert">产品或规则已变更。当前输入仍保留，请记录需要的修改后重新加载。</p>

      <details class="portfolio-rules" open>
        <summary>当前产品配置范围</summary>
        <div class="rule-grid">
          <span>基金数量 <strong>{{ config.rules.minCount }}–{{ config.rules.maxCount }} 只</strong></span>
          <span>单只比例 <strong>{{ config.rules.minWeight }}%–{{ config.rules.maxWeight }}%</strong></span>
          <span>现金比例 <strong>{{ config.rules.minCash }}%–{{ config.rules.maxCash }}%</strong></span>
          <span>准入范围 <strong>≤ R{{ config.rules.maxRisk }} · {{ config.rules.categories.join(' / ') || '无交集' }}</strong></span>
          <span>允许锁定期 <strong>不超过 {{ config.rules.maxLockDays }} 天</strong></span>
        </div>
        <p>按策略、产品模板与拟报风险等级共同限制。比例最多两位小数；目标配置不会触发客户交易。</p>
      </details>

      <div class="portfolio-grid">
        <section class="portfolio-card fund-picker" aria-labelledby="fund-pool-title">
          <header><h2 id="fund-pool-title">可选基金池</h2><span class="sample-tag">本地模拟数据</span></header>
          <label for="fund-search">基金代码或名称</label>
          <input id="fund-search" v-model="query" type="search" placeholder="输入代码或名称搜索" autocomplete="off">
          <p class="small-text">{{ available.length }} 只符合当前产品准入要求</p>
          <ul v-if="available.length" class="fund-pool-list">
            <li v-for="fund in available" :key="fund.code">
              <div><strong>{{ fund.name }}</strong><span>{{ fund.code }} · {{ fund.category }} · R{{ fund.riskLevel }}</span>
                <div v-if="hasOpeningRisk(fund)" class="opening-risk" :data-testid="`pool-opening-${fund.code}`">
                  <span>锁定期：{{ fund.lockDays }} 天</span>
                  <span>开放安排：{{ fund.openingArrangement || '以基金条款为准' }}</span>
                  <span>风险提示：{{ fund.riskNotice || '锁定或非开放期间可能无法赎回，请确认产品期限与流动性风险。' }}</span>
                </div>
              </div>
              <button class="quiet-button" :aria-label="`添加 ${fund.name}`"
                :disabled="!editable || busy || rows.some(row => row.code === fund.code) || rows.length >= config.rules.maxCount"
                @click="add(fund)">{{ rows.some(row => row.code === fund.code) ? '已添加' : '添加' }}</button>
            </li>
          </ul>
          <p v-else class="small-text">没有匹配的可选基金，请调整搜索条件或检查产品约束。</p>
        </section>

        <section class="portfolio-card allocation-editor" aria-labelledby="allocation-title">
          <header><div><h2 id="allocation-title">目标配置</h2><span class="small-text">{{ rows.length }} 只基金 · 现金不计入只数</span></div>
            <button class="quiet-button" :disabled="!editable || busy" @click="reset">重置本步</button>
          </header>
          <fieldset :disabled="!editable || busy">
            <legend class="visually-hidden">基金目标比例</legend>
            <div v-if="rows.length" class="allocation-table-wrap">
              <table class="allocation-table">
                <thead><tr><th scope="col">基金</th><th scope="col">目标比例</th><th scope="col"><span class="visually-hidden">操作</span></th></tr></thead>
                <tbody><tr v-for="(row, index) in rows" :key="row.code">
                  <td><strong>{{ row.name }}</strong><span>{{ row.code }} · {{ row.category }}</span>
                    <div v-if="hasOpeningRisk(row)" class="opening-risk" :data-testid="`selected-opening-${row.code}`">
                      <span>锁定期：{{ row.lockDays }} 天</span>
                      <span>开放安排：{{ row.openingArrangement || '以基金条款为准' }}</span>
                      <span>风险提示：{{ row.riskNotice || '锁定或非开放期间可能无法赎回，请确认产品期限与流动性风险。' }}</span>
                    </div>
                  </td>
                  <td><div class="weight-field"><input v-model="row.weight" :aria-label="`${row.name}目标比例`"
                    :aria-invalid="report?.errors.some(item => item.field === `funds[${index}]`) || undefined"
                    inputmode="decimal" maxlength="7" placeholder="0.00" @input="changed"><span>%</span></div></td>
                  <td><button class="remove-fund" :aria-label="`删除 ${row.name}`" @click="remove(index)">删除</button></td>
                </tr></tbody>
              </table>
            </div>
            <div v-else class="allocation-placeholder"><h3>从左侧添加基金</h3><p>每只基金设置目标比例，剩余部分自动计入现金。</p></div>
            <div class="allocation-totals" aria-live="polite">
              <div v-if="local?.totalWeight != null && Number(local.totalWeight) <= 100 && Number(local.totalWeight) >= 0"
                class="allocation-meter" aria-hidden="true">
                <i :style="{ width: local.totalWeight + '%' }"></i>
              </div>
              <div><span>基金合计</span><strong>{{ local?.totalWeight ?? '—' }}<small v-if="local?.totalWeight !== null">%</small></strong></div>
              <div :class="{ 'negative-cash': local?.cashWeight?.startsWith('-') }"><span>剩余现金</span><strong data-testid="cash-weight">{{ local?.cashWeight ?? '—' }}<small v-if="local?.cashWeight !== null">%</small></strong></div>
            </div>
            <label for="concentration-note">集中度说明 <span class="small-text">（有集中度预警时送审必填）</span></label>
            <textarea id="concentration-note" v-model="note" rows="3" maxlength="1000" placeholder="说明非货币、非指数基金目标比例超过 20% 的配置依据" @input="changed" />
          </fieldset>
          <div v-if="report?.errors.length" class="validation-problems" role="alert">
            <strong>{{ serverValidation ? '送审校验未通过' : '请修正配置' }}</strong>
            <ul><li v-for="(issue, index) in report.errors" :key="index">{{ issue.message }}</li></ul>
          </div>
          <div v-if="report?.warnings.length" class="validation-warnings">
            <strong>集中度提醒</strong><ul><li v-for="(issue, index) in report.warnings" :key="index">{{ issue.message }}</li></ul>
          </div>
          <footer class="allocation-actions">
            <button class="quiet-button" :disabled="busy || stale" @click="validate">{{ checking ? '校验中…' : '校验送审条件' }}</button>
            <button class="primary-button" :disabled="!editable || busy || stale || !dirty || !local?.valid" @click="save">{{ saving ? '保存中…' : '保存配置' }}</button>
          </footer>
          <p class="small-text">重置后可保存空草稿；送审前至少配置一只基金，并满足全部约束。校验按钮只检查当前配置。</p>
          <RouterLink v-if="editable && !busy && !dirty && !stale && config.validation.valid"
            :to="{ name: 'products', query: { productId: config.productId }, hash: '#submission' }">
            返回产品草稿，填写送审材料 →
          </RouterLink>
        </section>
      </div>
    </template>
  </section>
</template>

<style scoped>
.portfolio-workspace { max-width: 1580px; margin: 0 auto; padding: clamp(1rem, 3vw, 3rem); }
.portfolio-heading { display: flex; align-items: center; justify-content: space-between; gap: 1rem; margin-bottom: 1.5rem; }
.portfolio-heading h1 { margin: .5rem 0; }
.portfolio-heading p { margin: 0; }
.portfolio-heading a { text-decoration: none; }
.step-label { color: var(--pine); font-size: .8rem; letter-spacing: .1em; font-weight: 700; }
.portfolio-product-bar { display: flex; flex-wrap: wrap; align-items: center; gap: .75rem; padding: 1rem; border: 1px solid var(--line); background: white; border-radius: .8rem; }
.portfolio-product-bar label { font-weight: 650; }
.portfolio-product-bar select { flex: 1; min-width: 0; }
input, select, textarea { font: inherit; color: var(--ink); background: #fff; border: 1px solid #b9cec7; border-radius: .45rem; padding: .7rem; max-width: 100%; }
textarea { width: 100%; resize: vertical; margin-top: .5rem; }
input:disabled, select:disabled, textarea:disabled { background: #f4f7f5; }
button:disabled { opacity: .55; cursor: not-allowed; }
.portfolio-context { display: flex; align-items: center; justify-content: space-between; gap: 1rem; padding: 1.4rem 0; }
.portfolio-context strong { display: block; font-size: 1.15rem; }
.portfolio-context span { font-size: .8rem; color: var(--muted); overflow-wrap: anywhere; }
.portfolio-context .unsaved-indicator { color: #875413; }
.portfolio-context .saved-indicator { color: var(--pine); }
.portfolio-rules { border: 1px solid var(--line); border-radius: .8rem; padding: 1rem 1.2rem; background: #eaf4ef; margin-bottom: 1.25rem; }
.portfolio-rules summary { font-weight: 650; cursor: pointer; }
.rule-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: .8rem 1.5rem; margin-top: 1rem; font-size: .85rem; }
.rule-grid span { display: grid; gap: .25rem; color: var(--muted); }
.rule-grid strong { color: var(--ink); }
.portfolio-rules p { font-size: .8rem; margin: 1rem 0 0; }
.portfolio-grid { display: grid; grid-template-columns: minmax(16rem, .8fr) minmax(0, 1.4fr); gap: 1.25rem; align-items: start; }
.portfolio-card { background: white; border: 1px solid var(--line); border-radius: .9rem; padding: 1.25rem; min-width: 0; }
.portfolio-card > header { display: flex; align-items: center; justify-content: space-between; gap: .65rem; margin-bottom: 1rem; }
.portfolio-card h2 { font-size: 1.08rem; margin: 0; }
.portfolio-card label { display: block; font-size: .85rem; font-weight: 600; }
.fund-picker input { width: 100%; margin-top: .5rem; }
.sample-tag { font-size: .7rem; color: #5c6e66; padding: .25rem .5rem; background: #f1f5f3; border-radius: .3rem; }
.small-text { font-size: .78rem; color: var(--muted); line-height: 1.6; }
.fund-pool-list { list-style: none; padding: 0; margin: 0; }
.fund-pool-list li { display: flex; align-items: center; justify-content: space-between; gap: .6rem; padding: .9rem 0; border-top: 1px solid var(--line); }
.fund-pool-list strong, .allocation-table strong { display: block; font-size: .85rem; overflow-wrap: anywhere; }
.fund-pool-list span, .allocation-table td > span { display: block; font-size: .75rem; margin-top: .3rem; color: var(--muted); }
.fund-pool-list button { min-height: 2.25rem; font-size: .8rem; }
.opening-risk { margin-top: .5rem; padding: .55rem; border-left: 3px solid #d2ad64; background: #fff8e9; overflow-wrap: anywhere; }
.opening-risk span { display: block; font-size: .75rem; color: #745419; line-height: 1.65; }
fieldset { border: 0; padding: 0; margin: 0; min-width: 0; }
.allocation-table { width: 100%; border-collapse: collapse; text-align: left; }
.allocation-table th { padding: .65rem .2rem; font-size: .75rem; color: var(--muted); border-bottom: 1px solid var(--line); }
.allocation-table td { padding: .85rem .2rem; border-bottom: 1px solid var(--line); }
.allocation-table th:nth-child(2) { width: 7rem; }
.allocation-table th:last-child { width: 2.7rem; }
.weight-field { display: flex; align-items: center; gap: .3rem; }
.weight-field input { width: 5.3rem; min-width: 0; padding: .5rem; text-align: right; }
.weight-field input[aria-invalid="true"] { border-color: #ad4935; }
.remove-fund { background: none; color: #8d4235; border: 0; cursor: pointer; font-size: .75rem; min-height: 2.5rem; padding: .3rem; }
.allocation-placeholder { text-align: center; padding: 2rem 1rem; border: 1px dashed var(--line); border-radius: .6rem; }
.allocation-placeholder h3 { font-size: 1rem; margin: 0; }
.allocation-placeholder p { font-size: .8rem; }
.allocation-totals { display: grid; grid-template-columns: 1fr 1fr; gap: 1rem; padding: 1.25rem; background: #f0f7f3; border-radius: .65rem; margin: 1.2rem 0; }
.allocation-totals span { display: block; color: var(--muted); font-size: .8rem; margin-bottom: .35rem; }
.allocation-totals strong { font-size: 1.7rem; color: var(--pine); }
.allocation-totals small { font-size: .9rem; margin-left: .15rem; }
.allocation-totals .negative-cash strong { color: #a23e2c; }
.validation-problems, .validation-warnings, .portfolio-error, .portfolio-notice { border-radius: .6rem; padding: .85rem 1rem; font-size: .85rem; overflow-wrap: anywhere; }
.validation-problems, .portfolio-error { background: #fff0eb; color: #953927; }
.validation-warnings { background: #fff7e5; color: #805916; margin-top: .75rem; }
.portfolio-notice { background: #e4f3eb; color: #175d47; }
.validation-problems ul, .validation-warnings ul { margin: .5rem 0 0; padding-left: 1.2rem; line-height: 1.8; }
.allocation-actions { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: .75rem; margin-top: 1.25rem; }
.allocation-actions + p { margin-bottom: 0; }
.portfolio-empty { padding: 3rem 1rem; text-align: center; }
.visually-hidden { position: absolute; width: 1px; height: 1px; padding: 0; margin: -1px; overflow: hidden; clip-path: inset(50%); white-space: nowrap; border: 0; }
@media (max-width: 1120px) { .portfolio-grid { grid-template-columns: 1fr; } }
@media (max-width: 600px) {
  .portfolio-heading { align-items: start; }
  .portfolio-heading p { font-size: .8rem; }
  .portfolio-heading a { font-size: .8rem; }
  .portfolio-product-bar label { width: 100%; }
  .portfolio-context { align-items: start; }
  .portfolio-card { padding: .9rem; }
  .allocation-totals { padding: .85rem; }
  .allocation-totals strong { font-size: 1.5rem; }
  .rule-grid { grid-template-columns: 1fr; }
  .allocation-table strong { max-width: 8rem; }
  .allocation-actions button { flex: 1; font-size: .8rem; padding: .5rem; }
}
</style>
