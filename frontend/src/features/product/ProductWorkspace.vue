<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { ApiError } from '../../api'
import { permissions } from '../session/model'
import { useSession } from '../session/store'
import { productsApi, type ReviewEvent } from './api'
import {
  type Catalog, type ImportOption, type ProductDetail, type ProductForm, type ProductSummary,
  importTypeLabel, isEditable, nameLength, normalizeProductForm, riskLabel, riskLevels,
  statusLabel, validateProductForm,
} from './model'

const session = useSession()
const catalog = ref<Catalog | null>(null)
const products = ref<ProductSummary[]>([])
const selected = ref<ProductDetail | null>(null)
const mode = ref<'idle' | 'edit' | 'create' | 'import'>('idle')
const loading = ref(true)
const reading = ref(false)
const writing = ref(false)
const busy = computed(() => reading.value || writing.value)
const conflict = ref(false)
const importingCode = ref('')
const error = ref('')
const notice = ref('')
const nameInput = ref<HTMLInputElement>()
const reloadButton = ref<HTMLButtonElement>()
const panel = ref<HTMLElement>()
const form = reactive<ProductForm>({ name: '', riskLevel: 'R3', strategyCode: '', featureCode: '' })
const baseline = ref<ProductForm>({ ...form })
const reviewEnabled = import.meta.env.VITE_PRODUCT_REVIEW_ENABLED === 'true'
const reviewLabels = { ratingBasis: '评级依据', manager: '负责人简介', strategy: '策略说明', feature: '组合特色', warning: '风险提示' }
const emptyReview = { ratingBasis: '', manager: '', strategy: '', feature: '', warning: '' }
const review = reactive({ ...emptyReview })
const history = ref<ReviewEvent[]>([])
const permitted = computed(() => session.hasPermission(permissions.product))
const editable = computed(() => !selected.value || isEditable(selected.value.status))
const canStart = computed(() => permitted.value && !!catalog.value && !busy.value && editable.value)
const canEdit = computed(() => permitted.value && editable.value &&
  (mode.value === 'create' || (mode.value === 'edit' && !!selected.value)))
const changed = computed(() => (Object.keys(form) as (keyof ProductForm)[])
  .some(key => form[key] !== baseline.value[key]))
const dirty = computed(() => changed.value || Object.values(review).some(Boolean))
const canSubmit = computed(() => reviewEnabled && canEdit.value && selected.value && !busy.value &&
  !conflict.value && !changed.value && Object.values(review).every(value => value.trim()))
const importGroups = ['STRATEGY', 'FOF']

function messageOf(failure: unknown): string {
  if (!(failure instanceof ApiError)) return '服务暂不可用，请稍后重试'
  const details = ('data' in failure ? failure.data : null) as { errors?: { message: string }[] } | null
  const reason = details?.errors?.[0]?.message
  return failure.message + (reason && !failure.message.includes(reason) ? '，' + reason : '') +
    (failure.requestId ? '（requestId：' + failure.requestId + '）' : '')
}

function sourcesOf(type: string): ImportOption[] {
  return catalog.value?.importSources.filter(source => source.type === type) ?? []
}

function fillForm({ name, riskLevel, strategyCode, featureCode }: ProductForm) {
  baseline.value = { name, riskLevel, strategyCode, featureCode }
  Object.assign(form, baseline.value)
}

function clearMessages() {
  error.value = ''
  notice.value = ''
}

function resetReview() {
  history.value = []
  Object.assign(review, emptyReview)
}

function confirmDiscard() {
  return !dirty.value || window.confirm('有未保存的内容，确定放弃这些修改吗？')
}

onBeforeRouteLeave(to => to.name === 'login' || to.name === 'forbidden' || !session.user ||
  (!writing.value && confirmDiscard()))

function focusEditor() {
  nextTick(() => (conflict.value ? reloadButton.value : canEdit.value ? nameInput.value : panel.value)?.focus())
}

function applySaved(saved: ProductDetail) {
  conflict.value = false
  selected.value = saved
  fillForm(saved)
  mode.value = 'edit'
  products.value = [saved, ...products.value.filter(item => item.id !== saved.id)]
}

async function readLatest(id: string) {
  const detail = await productsApi.get(id)
  const records = reviewEnabled ? await productsApi.history(id) : []
  resetReview()
  history.value = records
  applySaved(detail)
}

async function openProduct(id: string) {
  if (busy.value || !permitted.value) return
  if (conflict.value && selected.value?.id === id) {
    if (!window.confirm('重新加载会丢弃本地输入，确定读取最新版本吗？')) return
  } else if (!confirmDiscard()) return
  reading.value = true
  clearMessages()
  try {
    await readLatest(id)
  } catch (failure) {
    error.value = messageOf(failure)
  } finally {
    reading.value = false
    if (!loading.value) focusEditor()
  }
}

function startCreate() {
  if (!canStart.value || !confirmDiscard()) return
  clearMessages()
  resetReview()
  conflict.value = false
  selected.value = null
  const strategy = catalog.value?.strategies[0]
  fillForm({ name: '', riskLevel: strategy?.riskLevel ?? 'R3', strategyCode: strategy?.code ?? '',
    featureCode: strategy?.featureCode ?? catalog.value?.features[0]?.code ?? '' })
  mode.value = 'create'
  focusEditor()
}

function startImport() {
  if (!canStart.value || !confirmDiscard()) return
  clearMessages()
  resetReview()
  selected.value = null
  conflict.value = false
  fillForm(form)
  mode.value = 'import'
  focusEditor()
}

function cancel() {
  if (busy.value || conflict.value) return
  clearMessages()
  if (selected.value && editable.value) {
    fillForm(selected.value)
    Object.assign(review, emptyReview)
  } else {
    selected.value = null
    resetReview()
    mode.value = 'idle'
    fillForm(form)
  }
  focusEditor()
}

function onStrategyChange() {
  const strategy = catalog.value?.strategies.find(item => item.code === form.strategyCode)
  if (strategy) {
    form.riskLevel = strategy.riskLevel
    form.featureCode = strategy.featureCode
  }
}

function writeFailed(failure: unknown) {
  if (selected.value && failure instanceof ApiError && failure.status === 409) conflict.value = true
  error.value = messageOf(failure)
}

async function save() {
  if (busy.value || !canEdit.value || conflict.value || !catalog.value) return
  clearMessages()
  const invalid = validateProductForm(form)
  if (invalid) {
    error.value = invalid
    focusEditor()
    return
  }
  writing.value = true
  try {
    const payload = normalizeProductForm(form)
    const editing = selected.value
    const saved = editing
      ? await productsApi.update(editing.id, { ...payload, version: editing.version })
      : await productsApi.create(payload)
    applySaved(saved)
    notice.value = '草稿已保存'
  } catch (failure) {
    writeFailed(failure)
  } finally {
    writing.value = false
    focusEditor()
  }
}

async function importSource(source: ImportOption) {
  if (!canStart.value || mode.value !== 'import') return
  writing.value = true
  importingCode.value = source.type + ':' + source.code
  clearMessages()
  try {
    const saved = await productsApi.importSource(source.type, source.code)
    applySaved(saved)
    notice.value = '已从“' + source.name + '”导入为草稿'
  } catch (failure) {
    error.value = messageOf(failure)
  } finally {
    writing.value = false
    importingCode.value = ''
    focusEditor()
  }
}

async function submitReview() {
  const product = selected.value
  if (!canSubmit.value || !product) return
  clearMessages()
  writing.value = true
  try {
    await productsApi.submit(product.id, { ...review, version: product.version })
    // If the follow-up GET fails, require a reload before allowing further writes.
    conflict.value = true
    await readLatest(product.id)
    notice.value = '已提交审核'
  } catch (failure) {
    if (conflict.value) error.value = '送审已受理，刷新失败。' + messageOf(failure)
    else writeFailed(failure)
  } finally {
    writing.value = false
    focusEditor()
  }
}

onMounted(async () => {
  try {
    const [loadedCatalog, list] = await Promise.all([productsApi.catalog(), productsApi.list()])
    catalog.value = loadedCatalog
    products.value = list
    if (list.length) await openProduct(list[0]!.id)
  } catch (failure) {
    error.value = messageOf(failure)
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <section class="product-workspace">
    <header class="product-heading">
      <div>
        <p class="product-kicker">投顾工作台</p>
        <h1>产品草稿</h1>
        <p class="product-lead">创建组合产品草稿，或从策略组合、FOF 样例导入。</p>
      </div>
      <div class="product-heading-actions">
        <button type="button" class="primary-button" :disabled="!canStart" @click="startCreate">新建草稿</button>
        <button type="button" class="quiet-button" :disabled="!canStart" @click="startImport">导入样例</button>
      </div>
    </header>

    <p v-if="error" class="form-error product-message" role="alert">{{ error }}</p>
    <p v-else-if="notice" class="product-notice" role="status">{{ notice }}</p>

    <p v-if="loading" class="product-muted" role="status">正在加载产品数据…</p>
    <div v-else class="product-grid">
      <aside class="product-side" aria-label="我的产品草稿">
        <h2>我的产品</h2>
        <p v-if="!products.length" class="product-muted">还没有产品草稿。</p>
        <ul v-else class="product-list">
          <li v-for="item in products" :key="item.id">
            <button type="button" class="product-list-item" :class="{ active: item.id === selected?.id }"
              :aria-pressed="item.id === selected?.id" :disabled="busy" @click="openProduct(item.id)">
              <span class="product-list-name">{{ item.name }}</span>
              <span class="product-list-meta">{{ item.code }} · {{ riskLabel(item.riskLevel) }} · v{{ item.version }}</span>
              <span class="product-status" :data-status="item.status">{{ statusLabel(item.status) }}</span>
            </button>
          </li>
        </ul>
      </aside>

      <section ref="panel" class="product-panel" tabindex="-1" aria-live="polite">
        <template v-if="mode === 'import'">
          <div class="product-panel-head">
            <div>
              <p class="product-kicker">本地虚拟样例</p>
              <h2>导入样例</h2>
              <p class="product-muted">导入会复制样例的策略与初始配置，之后修改不会影响原样例。</p>
            </div>
            <button type="button" class="quiet-button" :disabled="busy" @click="cancel">返回</button>
          </div>
          <div class="import-groups">
            <section v-for="group in importGroups" :key="group">
              <h3>{{ importTypeLabel(group) }}</h3>
              <p v-if="!sourcesOf(group).length" class="product-muted">当前没有符合准入条件的样例。</p>
              <div class="import-list">
                <article v-for="source in sourcesOf(group)" :key="source.type + ':' + source.code" class="import-card">
                  <div>
                    <h4>{{ source.name }}</h4>
                    <p class="product-list-meta">{{ riskLabel(source.riskLevel) }} · 策略：{{ source.strategyName }}</p>
                    <p class="product-list-meta">现金 {{ source.cashWeight }}%</p>
                    <p class="import-funds">
                      {{ source.funds.map(fund => `${fund.name} ${fund.weight}%`).join('、') || '暂无初始基金' }}
                    </p>
                  </div>
                  <button type="button" class="quiet-button" :disabled="!canStart" @click="importSource(source)">
                    {{ importingCode === `${source.type}:${source.code}` ? '正在导入…' : '导入为草稿' }}
                  </button>
                </article>
              </div>
            </section>
          </div>
        </template>

        <template v-else-if="mode === 'create' || (mode === 'edit' && selected)">
          <div class="product-panel-head">
            <div>
              <p class="product-kicker">{{ mode === 'create' ? '新建草稿' : selected?.code }}</p>
              <h2>{{ mode === 'create' ? '填写产品基本信息' : selected?.name }}</h2>
            </div>
            <span v-if="selected" class="product-status" :data-status="selected.status">
              {{ statusLabel(selected.status) }}
            </span>
          </div>
          <p v-if="selected && !isEditable(selected.status)" class="product-lock" role="status">
            当前状态为“{{ statusLabel(selected.status) }}”，草稿内容已锁定，待审和上架版本不能编辑。
          </p>
          <p v-if="selected?.importSourceType" class="product-muted">
            来源：{{ importTypeLabel(selected.importSourceType) }} · {{ selected.importSourceCode }}
          </p>

          <form class="product-form" novalidate @submit.prevent="save">
            <label for="product-name">产品名称</label>
            <input ref="nameInput" id="product-name" v-model="form.name" name="name" type="text" maxlength="30"
              autocomplete="off" :disabled="!canEdit || busy" placeholder="4 到 20 个字符" />
            <small class="product-hint">{{ nameLength(form.name) }}/20（去除首尾空白后）</small>

            <label for="product-risk">风险等级</label>
            <select id="product-risk" v-model="form.riskLevel" name="riskLevel" :disabled="!canEdit || busy">
              <option v-for="level in riskLevels" :key="level.value" :value="level.value">{{ level.label }}</option>
            </select>

            <label for="product-strategy">策略</label>
            <select id="product-strategy" v-model="form.strategyCode" name="strategyCode"
              :disabled="!canEdit || busy" @change="onStrategyChange">
              <option v-for="item in catalog?.strategies ?? []" :key="item.code" :value="item.code">
                {{ item.name }} · {{ riskLabel(item.riskLevel) }}
              </option>
            </select>

            <label for="product-feature">产品特征模板</label>
            <select id="product-feature" v-model="form.featureCode" name="featureCode" :disabled="!canEdit || busy">
              <option v-for="item in catalog?.features ?? []" :key="item.code" :value="item.code">
                {{ item.name }}
              </option>
            </select>

            <div v-if="selected" class="product-version">
              <span>内部 ID：{{ selected.id }}</span>
              <span>版本：{{ selected.version }}</span>
            </div>
            <div class="product-form-actions">
              <button v-if="conflict && selected" ref="reloadButton" type="button" class="primary-button"
                :disabled="busy" @click="openProduct(selected.id)">重新加载最新版本</button>
              <button v-else-if="canEdit" type="submit" class="primary-button" :disabled="busy">
                {{ busy ? '正在保存…' : '保存草稿' }}
              </button>
              <button v-if="!conflict" type="button" class="quiet-button" :disabled="busy" @click="cancel">
                {{ !editable ? '关闭详情' : mode === 'create' ? '取消' : '恢复' }}
              </button>
            </div>
          </form>

          <section v-if="selected" class="product-config" aria-label="基金配置">
            <h3>基金配置</h3>
            <RouterLink v-if="session.hasPermission(permissions.portfolio) && !busy && !conflict"
              :to="{ name: 'portfolio', query: { productId: selected.id } }">
              基金配置（待接入） →
            </RouterLink>
            <p v-if="!selected.funds.length" class="product-muted">
              尚未配置基金，现金比例 {{ selected.cashWeight }}%。
            </p>
            <template v-else>
              <ul class="config-list">
                <li v-for="fund in selected.funds" :key="fund.code">
                  <span><strong>{{ fund.name }}</strong> <small>{{ fund.code }} · {{ fund.category }}</small></span>
                  <span>{{ fund.weight }}%</span>
                </li>
              </ul>
              <p class="config-cash">现金比例 <strong>{{ selected.cashWeight }}%</strong></p>
            </template>
          </section>

          <section v-if="selected" class="product-config" aria-label="送审">
            <h3>送审</h3>
            <p v-if="!reviewEnabled" class="product-muted">审核服务待接入，暂不能送审。</p>
            <template v-else>
              <form v-if="canEdit" class="product-form" @submit.prevent="submitReview">
                <template v-for="(label, key) in reviewLabels" :key="key">
                  <label :for="'review-' + key">{{ label }}</label>
                  <textarea :id="'review-' + key" v-model="review[key]" required :disabled="busy || conflict" />
                </template>
                <p class="product-muted">请先保存基本信息。送审材料仅在提交审核时发送。</p>
                <button type="submit" class="primary-button" :disabled="!canSubmit">提交审核</button>
              </form>
              <h4>审核记录</h4>
              <p v-if="!history.length" class="product-muted">暂无审核记录。</p>
              <ul v-else class="config-list">
                <li v-for="(entry, index) in history" :key="index">
                  v{{ entry.version }} · {{ statusLabel(entry.status) }} {{ entry.createdAt }} {{ entry.reason }}
                </li>
              </ul>
            </template>
          </section>
        </template>

        <div v-else class="product-empty">
          <h2>开始创建产品草稿</h2>
          <p class="product-muted">从左侧选择一个产品，或者新建草稿、导入样例。</p>
          <button type="button" class="primary-button" :disabled="!canStart" @click="startCreate">
            新建草稿
          </button>
        </div>
      </section>
    </div>
  </section>
</template>

<style scoped>
.product-workspace {
  padding: clamp(1.25rem, 4vw, 3.5rem);
  max-width: 84rem;
}
.product-heading {
  display: flex;
  gap: 1.5rem;
  justify-content: space-between;
  align-items: flex-end;
  flex-wrap: wrap;
  margin-bottom: 1.75rem;
}
.product-kicker {
  margin: 0 0 0.4rem;
  letter-spacing: 0.14em;
  font-size: 0.78rem;
  font-weight: 700;
  color: var(--pine);
}
.product-heading h1 {
  font-size: clamp(1.75rem, 3vw, 2.65rem);
  margin-bottom: 0.65rem;
}
.product-lead {
  margin: 0;
  max-width: 40rem;
}
.product-heading-actions {
  display: flex;
  gap: 0.65rem;
  flex-wrap: wrap;
}
.product-workspace { overflow-wrap: anywhere; }
.product-panel:focus-visible { outline: 2px solid var(--pine); }
.product-message {
  margin: 0 0 1rem;
  padding: 0.8rem 1rem;
  border-radius: 0.6rem;
  background: #fdeeea;
  border: 1px solid #f0c4bc;
}
.product-notice {
  color: #0f5132;
  background: #e3f4ec;
  border: 1px solid #b9e0cf;
  border-radius: 0.6rem;
  padding: 0.8rem 1rem;
  margin: 0 0 1rem;
}
.product-grid {
  display: grid;
  grid-template-columns: minmax(15rem, 19rem) minmax(0, 1fr);
  gap: 1.25rem;
  align-items: start;
}
.product-side,
.product-panel {
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: 1rem;
  padding: 1.25rem;
  min-width: 0;
}
.product-side h2 {
  margin: 0 0 1rem;
  font-size: 1.05rem;
}
.product-muted {
  color: var(--muted);
  margin: 0.35rem 0;
  overflow-wrap: anywhere;
}
.product-list {
  list-style: none;
  padding: 0;
  margin: 0;
  display: grid;
  gap: 0.5rem;
}
.product-list-item {
  width: 100%;
  display: grid;
  gap: 0.3rem;
  text-align: left;
  padding: 0.8rem 0.85rem;
  border: 1px solid var(--line);
  border-radius: 0.7rem;
  background: #fbfdfc;
  color: var(--ink);
  cursor: pointer;
}
.product-list-item:hover {
  border-color: #9dc2b9;
  background: #f2f9f6;
}
.product-list-item.active {
  border-color: var(--pine);
  background: #e8f4ef;
  box-shadow: inset 3px 0 0 var(--pine);
}
.product-list-item:disabled {
  cursor: wait;
}
.product-list-name {
  font-weight: 700;
  overflow-wrap: anywhere;
}
.product-list-meta {
  color: var(--muted);
  font-size: 0.82rem;
  margin: 0;
  overflow-wrap: anywhere;
}
.product-status {
  justify-self: start;
  display: inline-flex;
  align-items: center;
  padding: 0.15rem 0.55rem;
  border-radius: 999px;
  font-size: 0.78rem;
  font-weight: 700;
  background: #edf3f1;
  color: #31544f;
  white-space: nowrap;
}
.product-status[data-status="DRAFT"],
.product-status[data-status="REJECTED"] {
  background: #fff4d6;
  color: #735400;
}
.product-status[data-status="PENDING_INITIAL"],
.product-status[data-status="PENDING_FINAL"] {
  background: #e3edf8;
  color: #28517b;
}
.product-status[data-status="LISTED"] {
  background: #e3f4ec;
  color: #116140;
}
.product-status[data-status="DELISTED"] {
  background: #ececec;
  color: #555;
}
.product-panel-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 1rem;
  flex-wrap: wrap;
  margin-bottom: 1rem;
}
.product-panel-head h2 {
  margin: 0;
  font-size: 1.35rem;
  overflow-wrap: anywhere;
}
.product-lock {
  margin: 0 0 1rem;
  padding: 0.8rem 1rem;
  border-left: 3px solid #b07a14;
  background: #fff6df;
  color: #5c4300;
}
.product-form {
  display: grid;
  gap: 0.4rem;
  grid-template-columns: minmax(0, 1fr);
  max-width: 32rem;
  margin-top: 1rem;
}
.product-form label {
  font-weight: 700;
  font-size: 0.9rem;
  color: var(--ink);
  margin-top: 0.55rem;
}
.product-form textarea,
.product-form input,
.product-form select {
  min-width: 0;
  width: 100%;
  min-height: 2.9rem;
  padding: 0.55rem 0.75rem;
  border: 1px solid #c6d9d4;
  border-radius: 0.55rem;
  background: #fbfdfc;
  color: var(--ink);
  font: inherit;
}
.product-form input:disabled,
.product-form select:disabled {
  background: #f1f5f3;
  color: #526965;
  opacity: 1;
}
.product-form input:focus,
.product-form select:focus {
  border-color: var(--pine);
  outline: 3px solid #12564e1c;
  outline-offset: 0;
}
.product-hint {
  color: var(--muted);
  font-size: 0.78rem;
}
.product-version {
  display: flex;
  flex-wrap: wrap;
  gap: 0.4rem 1rem;
  margin-top: 0.8rem;
  color: var(--muted);
  font-size: 0.78rem;
  overflow-wrap: anywhere;
}
.product-form-actions {
  display: flex;
  gap: 0.65rem;
  flex-wrap: wrap;
  margin-top: 1rem;
}
.product-form-actions .primary-button:disabled,
.product-empty .primary-button:disabled,
.product-heading-actions button:disabled {
  cursor: wait;
  opacity: 0.75;
}
.product-config {
  margin-top: 1.75rem;
  border-top: 1px solid var(--line);
  padding-top: 1.25rem;
}
.product-config h3 {
  margin: 0 0 0.75rem;
  font-size: 1.05rem;
}
.config-list {
  list-style: none;
  padding: 0;
  margin: 0;
  display: grid;
  gap: 0.45rem;
}
.config-list li {
  display: flex;
  justify-content: space-between;
  gap: 1rem;
  padding: 0.65rem 0.8rem;
  background: #f7faf9;
  border: 1px solid #e4eeeb;
  border-radius: 0.55rem;
  flex-wrap: wrap;
}
.config-list small {
  color: var(--muted);
}
.config-cash {
  margin: 0.85rem 0 0;
}
.import-groups {
  display: grid;
  gap: 1.5rem;
}
.import-groups h3 {
  margin: 0 0 0.75rem;
  font-size: 1rem;
}
.import-list {
  display: grid;
  gap: 0.75rem;
}
.import-card {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 1rem;
  flex-wrap: wrap;
  padding: 0.9rem;
  border: 1px solid var(--line);
  border-radius: 0.7rem;
  background: #fbfdfc;
}
.import-card h4 {
  margin: 0 0 0.25rem;
  font-size: 1rem;
}
.import-card > div {
  min-width: 0;
  flex: 1 1 14rem;
}
.import-funds {
  margin: 0.35rem 0 0;
  color: var(--muted);
  font-size: 0.8rem;
  line-height: 1.55;
  overflow-wrap: anywhere;
}
.product-empty {
  padding: 2rem 0;
}
.product-empty h2 {
  margin: 0 0 0.5rem;
  font-size: 1.2rem;
}
.product-empty .primary-button {
  margin-top: 0.75rem;
}
@media (max-width: 900px) {
  .product-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .product-list {
    grid-template-columns: repeat(auto-fit, minmax(min(100%, 13rem), 1fr));
  }
}
@media (max-width: 560px) {
  .product-workspace {
    padding: 1.25rem 1rem 2rem;
  }
  .product-heading-actions {
    width: 100%;
  }
  .product-heading-actions button {
    flex: 1 1 auto;
  }
}
</style>
