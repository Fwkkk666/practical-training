<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ApiError } from '../../api'
import { ordersApi } from './api'
import {
  formatTime,
  hasSignedRecord,
  missingConfirmations,
  newIdempotencyKey,
  readyToSubmit,
  signature,
  statusLabel,
  suitabilityLabel,
} from './model'
import type { ProductSummary, SignOrder, SuitabilityCheck } from './model'

const route = useRoute()
const products = ref<ProductSummary[]>([])
const records = ref<SignOrder[]>([])
const selected = ref<{ productId: string; versionId: string } | null>(null)
const check = ref<SuitabilityCheck | null>(null)
const confirmed = ref<string[]>([])
const idempotencyKey = ref(newIdempotencyKey())
const loading = ref(true)
const checking = ref(false)
const submitting = ref(false)
const loadError = ref('')
const checkError = ref('')
const submitError = ref('')
const success = ref<SignOrder | null>(null)

const selectedKey = computed(() =>
  selected.value ? signature(selected.value.productId, selected.value.versionId) : '')
const selectedProduct = computed(() =>
  products.value.find(product => selected.value
    && product.productId === selected.value.productId
    && product.versionId === selected.value.versionId) ?? null)
const missing = computed(() => missingConfirmations(check.value, confirmed.value))
const alreadySigned = computed(() =>
  selected.value
    ? hasSignedRecord(records.value, selected.value.productId, selected.value.versionId)
    : false)
const canSubmit = computed(() =>
  !checking.value && !submitting.value && !alreadySigned.value && !success.value
  && readyToSubmit(check.value, confirmed.value))

function errorText(error: unknown): string {
  return error instanceof ApiError ? error.message : '服务暂不可用，请稍后重试'
}

async function loadRecords() {
  try {
    records.value = await ordersApi.records()
  } catch (error) {
    loadError.value = errorText(error)
  }
}

async function refreshAll() {
  loading.value = true
  loadError.value = ''
  try {
    const [productList, recordList] = await Promise.all([
      ordersApi.products(),
      ordersApi.records(),
    ])
    products.value = productList
    records.value = recordList
  } catch (error) {
    loadError.value = errorText(error)
  } finally {
    loading.value = false
  }
}

async function runCheck() {
  if (!selected.value) return
  checking.value = true
  checkError.value = ''
  try {
    check.value = await ordersApi.check(selected.value.productId, selected.value.versionId)
  } catch (error) {
    check.value = null
    checkError.value = errorText(error)
  } finally {
    checking.value = false
  }
}

async function selectProduct(productId: string, versionId: string) {
  selected.value = { productId, versionId }
  check.value = null
  confirmed.value = []
  checkError.value = ''
  submitError.value = ''
  success.value = null
  idempotencyKey.value = newIdempotencyKey()
  await runCheck()
}

async function submit() {
  if (!check.value || !canSubmit.value) return
  submitting.value = true
  submitError.value = ''
  success.value = null
  try {
    success.value = await ordersApi.submit({
      productId: check.value.productId,
      versionId: check.value.versionId,
      idempotencyKey: idempotencyKey.value,
      confirmedCodes: [...confirmed.value],
    })
    await loadRecords()
  } catch (error) {
    submitError.value = errorText(error)
    if (error instanceof ApiError && error.code === 'PRODUCT_VERSION_INVALID') {
      await runCheck()
    } else if (error instanceof ApiError && error.code === 'DUPLICATE_SIGN_ORDER') {
      await loadRecords()
    }
  } finally {
    submitting.value = false
  }
}

onMounted(async () => {
  await refreshAll()
  const productId = typeof route.query.productId === 'string' ? route.query.productId : ''
  const versionId = typeof route.query.versionId === 'string' ? route.query.versionId : ''
  if (productId && versionId) {
    await selectProduct(productId, versionId)
  }
})
</script>

<template>
  <section class="orders-page">
    <header class="orders-head">
      <div>
        <h1>我的订购</h1>
        <p>查看客户适当性检查结果，完成本地模拟签约，并查询本人的订购记录。</p>
      </div>
      <button class="quiet-button" type="button" :disabled="loading" @click="refreshAll">
        {{ loading ? '加载中…' : '刷新' }}
      </button>
    </header>
    <p class="module-note">
      当前使用本地模拟的 OTC 权限、客户风险等级和产品目录；产品签约入口将对接产品专区传入的产品 ID 与版本。
    </p>
    <p v-if="loadError" class="order-error" role="alert">{{ loadError }}</p>

    <div class="orders-layout">
      <section class="panel product-panel" aria-labelledby="product-heading">
        <h2 id="product-heading">选择模拟产品</h2>
        <p v-if="loading">正在加载模拟产品…</p>
        <ul v-else class="product-list">
          <li v-for="product in products" :key="product.productId">
            <button
              type="button"
              class="product-card"
              :class="{ selected: selectedKey === signature(product.productId, product.versionId) }"
              :aria-pressed="selectedKey === signature(product.productId, product.versionId)"
              @click="selectProduct(product.productId, product.versionId)"
            >
              <span class="product-name">{{ product.name }}</span>
              <span class="product-code">{{ product.productId }} · {{ product.versionId }}</span>
              <span class="product-tags">
                <span class="tag">{{ product.riskLevel }}</span>
                <span class="tag">{{ product.term }}</span>
                <span v-for="type in product.types" :key="type" class="tag">{{ type }}</span>
                <span v-if="product.hasRestrictedFunds" class="tag warn">含封闭/定开基金</span>
              </span>
              <span
                v-if="hasSignedRecord(records, product.productId, product.versionId)"
                class="tag signed"
              >已签约</span>
            </button>
          </li>
        </ul>
        <p v-if="!loading && !products.length" class="empty">暂无可用的模拟产品。</p>
      </section>

      <section class="panel check-panel" aria-labelledby="check-heading">
        <h2 id="check-heading">适当性检查与模拟签约</h2>
        <p v-if="!selected" class="empty">请从左侧选择一个产品开始检查。</p>
        <template v-else>
          <div class="selected-summary">
            <strong>{{ check?.productName || selectedProduct?.name || selected.productId }}</strong>
            <span>{{ selected.productId }} · {{ selected.versionId }}</span>
          </div>
          <p v-if="checking">正在检查适当性…</p>
          <p v-if="checkError" class="order-error" role="alert">{{ checkError }}</p>
          <template v-if="check">
            <div class="result-head">
              <span class="result-badge" :class="check.suitabilityResult.toLowerCase()">
                {{ suitabilityLabel(check.suitabilityResult) }}
              </span>
              <span class="risk-pair">
                客户 {{ check.customerRiskLevel }} · 产品 {{ check.productRiskLevel }}
              </span>
            </div>
            <dl class="check-grid">
              <div>
                <dt>OTC 权限</dt>
                <dd :class="check.otcEnabled ? 'ok' : 'bad'">
                  {{ check.otcEnabled ? '已开通' : '未开通' }}
                </dd>
              </div>
              <div>
                <dt>风险匹配</dt>
                <dd :class="check.riskMatched ? 'ok' : 'bad'">
                  {{ check.riskMatched ? '通过' : '不通过' }}
                </dd>
              </div>
              <div>
                <dt>投资期限</dt>
                <dd :class="check.termMatched ? 'ok' : 'warn'">
                  {{ check.termMatched ? '匹配' : '存在差异' }}
                </dd>
              </div>
              <div>
                <dt>投资品种</dt>
                <dd :class="check.typesMatched ? 'ok' : 'warn'">
                  {{ check.typesMatched ? '匹配' : '存在差异' }}
                </dd>
              </div>
            </dl>

            <div v-if="check.differences.length" class="reason-box warning">
              <strong>弱项差异（需签署确认书）</strong>
              <ul>
                <li v-for="reason in check.differences" :key="reason">{{ reason }}</li>
              </ul>
            </div>
            <div v-if="check.blockingReasons.length" class="reason-box blocked" role="alert">
              <strong>暂不能签约</strong>
              <ul>
                <li v-for="reason in check.blockingReasons" :key="reason">{{ reason }}</li>
              </ul>
            </div>
            <p v-if="alreadySigned" class="signed-note">
              该产品当前版本已有签约记录，无需重复提交。
            </p>

            <form
              v-if="check.requiredConfirmations.length"
              class="confirmation-form"
              @submit.prevent="submit"
            >
              <fieldset
                v-for="document in check.requiredConfirmations"
                :key="document.code"
                class="confirmation-doc"
              >
                <legend>{{ document.title }}</legend>
                <p class="agreement">{{ document.content }}</p>
                <label :for="'confirm-' + document.code">
                  <input
                    :id="'confirm-' + document.code"
                    v-model="confirmed"
                    type="checkbox"
                    :value="document.code"
                  />
                  我已阅读并同意《{{ document.title }}》
                </label>
              </fieldset>
              <p v-if="missing.length && check.eligible" class="hint">
                请先勾选并确认全部必读文件。
              </p>
              <p v-if="submitError" class="order-error" role="alert">{{ submitError }}</p>
              <button class="primary-button" type="submit" :disabled="!canSubmit">
                {{ submitting ? '正在提交…' : '提交模拟签约' }}
              </button>
            </form>

            <div v-if="success" class="success-box" role="status">
              <strong>模拟签约已受理</strong>
              <p>回执编号：{{ success.receiptCode }} · {{ success.receiptMessage }}</p>
              <p>提交时间：{{ formatTime(success.createdAt) }}。记录已保存到下方“我的签约记录”。</p>
            </div>
          </template>
        </template>
      </section>
    </div>

    <section class="panel records-panel" aria-labelledby="records-heading">
      <h2 id="records-heading">我的签约记录</h2>
      <p v-if="loading" class="empty">正在加载记录…</p>
      <p v-else-if="!records.length" class="empty">暂无签约记录。</p>
      <ul v-else class="record-list">
        <li v-for="record in records" :key="record.id" class="record-card">
          <div class="record-head">
            <strong>{{ record.productName }}</strong>
            <span class="record-status">{{ statusLabel(record.status) }}</span>
          </div>
          <p class="record-meta">
            {{ record.productId }} · {{ record.versionId }} · {{ formatTime(record.createdAt) }}
          </p>
          <p class="record-meta">
            适当性结果：{{ suitabilityLabel(record.suitabilityResult) }} · 回执：{{ record.receiptCode }}
          </p>
          <p class="record-meta">{{ record.receiptMessage }}</p>
          <p v-if="record.confirmations.length" class="record-meta">
            已确认：
            <span v-for="(document, index) in record.confirmations" :key="document.code">
              {{ index ? '、' : '' }}{{ document.title }}
            </span>
          </p>
        </li>
      </ul>
    </section>
  </section>
</template>

<style scoped>
.orders-page { padding: clamp(1.5rem, 5vw, 4rem); display: grid; gap: 1.5rem; }
.orders-head { display: flex; justify-content: space-between; align-items: flex-start; gap: 1rem; }
.orders-head h1 { font-size: clamp(1.75rem, 3vw, 2.65rem); }
.orders-head p { margin: 0; }
.panel { background: var(--paper); border: 1px solid var(--line); border-radius: 1rem; padding: 1.25rem; min-width: 0; }
.panel h2 { font-size: 1.15rem; margin: 0 0 1rem; }
.orders-layout { display: grid; grid-template-columns: minmax(0, .9fr) minmax(0, 1.4fr); gap: 1.25rem; align-items: start; }
.product-list, .record-list { list-style: none; padding: 0; margin: 0; display: grid; gap: .75rem; }
.product-card {
  width: 100%; text-align: left; display: grid; gap: .35rem; cursor: pointer;
  border: 1px solid var(--line); border-radius: .75rem; padding: .9rem;
  background: #fbfdfc; color: var(--ink);
  transition: border-color .15s, background-color .15s;
}
.product-card:hover { border-color: var(--pine); background: #edf5f2; }
.product-card.selected { border-color: var(--pine); box-shadow: inset 0 0 0 1px var(--pine); background: #eef7f4; }
.product-name { font-weight: 700; }
.product-code { color: var(--muted); font-size: .8rem; }
.product-tags { display: flex; flex-wrap: wrap; gap: .35rem; }
.tag { font-size: .75rem; padding: .15rem .45rem; border-radius: 999px; background: #e7f2ee; color: var(--pine); }
.tag.warn { background: #fff2dc; color: #8a5a00; }
.tag.signed { background: #dff3e8; color: #136a3f; justify-self: start; }
.selected-summary { display: flex; flex-wrap: wrap; gap: .35rem 1rem; align-items: baseline; margin-bottom: 1rem; }
.selected-summary span { color: var(--muted); font-size: .85rem; }
.result-head { display: flex; flex-wrap: wrap; gap: .75rem; align-items: center; margin-bottom: .75rem; }
.result-badge { padding: .2rem .6rem; border-radius: 999px; font-size: .85rem; font-weight: 700; background: #e7f2ee; color: var(--pine); }
.result-badge.warning { background: #fff2dc; color: #8a5a00; }
.result-badge.blocked { background: #fde8e5; color: #a03a2f; }
.risk-pair { color: var(--muted); font-size: .85rem; }
.check-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: .5rem; margin: 0 0 1rem; }
.check-grid div { border: 1px solid var(--line); border-radius: .6rem; padding: .55rem .7rem; }
.check-grid dt { color: var(--muted); font-size: .8rem; }
.check-grid dd { margin: .15rem 0 0; font-weight: 700; }
.check-grid dd.ok { color: #136a3f; }
.check-grid dd.bad { color: #a03a2f; }
.check-grid dd.warn { color: #8a5a00; }
.reason-box { border-radius: .6rem; padding: .7rem .9rem; margin-bottom: .9rem; font-size: .9rem; }
.reason-box.warning { background: #fff8e8; border: 1px solid #f0d9a7; }
.reason-box.blocked { background: #fdece9; border: 1px solid #efc0b8; }
.reason-box ul { margin: .4rem 0 0; padding-left: 1.2rem; }
.reason-box li { line-height: 1.55; }
.confirmation-form { display: grid; gap: .9rem; }
.confirmation-doc { border: 1px solid var(--line); border-radius: .75rem; margin: 0; padding: .9rem; min-width: 0; }
.confirmation-doc legend { font-weight: 700; padding: 0 .3rem; }
.agreement { background: #f7faf9; border: 1px dashed var(--line); border-radius: .5rem; padding: .7rem; font-size: .85rem; margin: .2rem 0 .6rem; max-height: 10rem; overflow: auto; }
.confirmation-doc label { display: flex; gap: .5rem; align-items: flex-start; cursor: pointer; font-size: .9rem; }
.confirmation-doc input { margin-top: .25rem; }
.hint { margin: 0; color: var(--muted); font-size: .85rem; }
.signed-note { background: #eef7f4; border-left: 3px solid var(--pine); padding: .6rem .8rem; border-radius: .35rem; margin: 0 0 .9rem; }
.success-box { margin-top: 1rem; background: #e8f6ed; border: 1px solid #a9d9bb; border-radius: .75rem; padding: .9rem 1rem; }
.success-box p { margin: .35rem 0 0; color: var(--ink); }
.order-error { color: #99372e; font-size: .9rem; }
.empty { color: var(--muted); }
.record-card { border: 1px solid var(--line); border-radius: .75rem; padding: .85rem; background: #fbfdfc; }
.record-head { display: flex; justify-content: space-between; gap: .75rem; flex-wrap: wrap; }
.record-status { font-size: .8rem; color: #136a3f; background: #dff3e8; border-radius: 999px; padding: .1rem .5rem; align-self: start; }
.record-meta { margin: .35rem 0 0; font-size: .85rem; }
@media (max-width: 900px) {
  .orders-layout { grid-template-columns: 1fr; }
}
@media (max-width: 520px) {
  .orders-head { flex-direction: column; }
  .check-grid { grid-template-columns: 1fr; }
}
</style>
