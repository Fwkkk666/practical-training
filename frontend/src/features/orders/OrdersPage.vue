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
  suitabilityLabel,
} from './model'
import type { ProductSummary, SignOrder, SuitabilityCheck } from './model'

const route = useRoute()
const products = ref<ProductSummary[]>([])
const records = ref<SignOrder[]>([])
const selected = ref<{ productId: string; version: number } | null>(null)
const check = ref<SuitabilityCheck | null>(null)
const confirmed = ref<string[]>([])
const idempotencyKey = ref(newIdempotencyKey())
let checkSequence = 0
const loading = ref(false)
const checking = ref(false)
const submitting = ref(false)
const loadError = ref('')
const checkError = ref('')
const submitError = ref('')
const success = ref<SignOrder | null>(null)

const selectedKey = computed(() =>
  selected.value ? signature(selected.value.productId, selected.value.version) : '')
const selectedProduct = computed(() =>
  products.value.find(product => selected.value
    && product.productId === selected.value.productId
    && product.version === selected.value.version) ?? null)
const missing = computed(() => missingConfirmations(check.value, confirmed.value))
const signedRecord = computed(() => success.value ?? records.value.find(record =>
  record.productId === selected.value?.productId && record.version === selected.value.version))

function openAgreement(code: string) {
  const dialog = document.getElementById('agreement-' + code)
  if (dialog instanceof HTMLDialogElement) dialog.showModal()
}

function matchesSelection(result: SuitabilityCheck) {
  const current = selectedProduct.value
  return current?.productId === result.productId && current.version === result.version
}

const canSubmit = computed(() =>
  !loading.value && !!check.value && matchesSelection(check.value) &&
  !checking.value && !submitting.value && !signedRecord.value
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
  if (submitting.value || loading.value) return
  clearCheck()
  loading.value = true
  loadError.value = ''
  try {
    const [productList, recordList] = await Promise.all([
      ordersApi.products(),
      ordersApi.records(),
    ])
    products.value = productList
    records.value = recordList
    if (selected.value && !selectedProduct.value) invalidateSelection()
  } catch (error) {
    loadError.value = errorText(error)
  } finally {
    loading.value = false
  }
  if (selectedProduct.value && !loadError.value) await runCheck()
}

function clearCheck() {
  checkSequence++
  checking.value = false
  check.value = null
  confirmed.value = []
  checkError.value = ''
  submitError.value = ''
  success.value = null
}

function invalidateSelection() {
  clearCheck()
  selected.value = null
  loadError.value = '产品已下架或版本已变更，请重新选择产品'
}

async function runCheck() {
  if (!selectedProduct.value) return
  const { productId, version } = selectedProduct.value
  clearCheck()
  const sequence = checkSequence
  checking.value = true
  try {
    const result = await ordersApi.check(productId, version)
    if (sequence !== checkSequence) return
    if (!matchesSelection(result)) {
      checkError.value = '预检结果与所选产品或版本不符，请重新选择产品'
      return
    }
    check.value = result
  } catch (error) {
    if (sequence !== checkSequence) return
    if (error instanceof ApiError && error.code === 'PRODUCT_VERSION_INVALID') invalidateSelection()
    else checkError.value = errorText(error)
  } finally {
    if (sequence === checkSequence) checking.value = false
  }
}

async function selectProduct(productId: string, version: number) {
  if (loading.value || submitting.value) return
  if (selected.value?.productId !== productId || selected.value.version !== version) {
    idempotencyKey.value = newIdempotencyKey()
  }
  selected.value = { productId, version }
  if (!selectedProduct.value) {
    invalidateSelection()
    return
  }
  loadError.value = ''
  await runCheck()
}

async function submit() {
  const product = selectedProduct.value
  if (!product || !canSubmit.value) return
  submitting.value = true
  submitError.value = ''
  success.value = null
  try {
    success.value = await ordersApi.submit({
      productId: product.productId,
      version: product.version,
      idempotencyKey: idempotencyKey.value,
      confirmedCodes: [...confirmed.value],
    })
    await loadRecords()
  } catch (error) {
    submitError.value = errorText(error)
    if (error instanceof ApiError && error.code === 'PRODUCT_VERSION_INVALID') {
      invalidateSelection()
    } else if (error instanceof ApiError && ['SUITABILITY_BLOCKED', 'CONFIRMATION_REQUIRED'].includes(error.code)) {
      clearCheck()
      checkError.value = error.message + '，请重新选择产品进行检查'
    } else if (error instanceof ApiError && error.code === 'DUPLICATE_SIGN_ORDER') {
      clearCheck()
      checkError.value = error.message
      await loadRecords()
    }
  } finally {
    submitting.value = false
  }
}

onMounted(async () => {
  await refreshAll()
  if (loadError.value) return
  const productId = typeof route.query.productId === 'string' ? route.query.productId : ''
  const rawVersion = typeof route.query.version === 'string' ? route.query.version : ''
  if (!productId) return
  const version = Number(rawVersion)
  if (Number.isInteger(version) && version > 0) {
    await selectProduct(productId, version)
  } else {
    loadError.value = '产品版本无效，请从产品详情重新进入'
  }
})
</script>

<template>
  <section class="orders-page">
    <header class="orders-head">
      <div>
        <h1>我的订购</h1>
        <p>查看客户适当性检查结果，完成本地模拟签约。</p>
      </div>
      <button class="quiet-button" type="button" :disabled="loading || submitting" @click="refreshAll">
        {{ loading ? '加载中…' : '刷新' }}
      </button>
    </header>
    <p class="module-note">
      当前使用本地模拟的 OTC 权限和客户风险等级；产品和版本来自审核发布的已上架版本。
    </p>
    <p v-if="loadError" class="order-error" role="alert">{{ loadError }}</p>

    <div class="orders-layout">
      <section class="panel product-panel" aria-labelledby="product-heading">
        <h2 id="product-heading">选择已上架产品</h2>
        <p v-if="loading">正在加载已上架产品…</p>
        <ul v-else class="product-list">
          <li v-for="product in products" :key="product.productId">
            <button
              type="button"
              class="product-card"
              :disabled="submitting"
              :class="{ selected: selectedKey === signature(product.productId, product.version) }"
              :aria-pressed="selectedKey === signature(product.productId, product.version)"
              @click="selectProduct(product.productId, product.version)"
            >
              <span class="product-name">{{ product.name }}</span>
              <span class="product-code">{{ product.productCode }} · v{{ product.version }}</span>
              <span class="product-tags">
                <span class="tag">{{ product.riskLevel }}</span>
              </span>
              <span
                v-if="hasSignedRecord(records, product.productId, product.version)"
                class="tag signed"
              >已签约</span>
            </button>
          </li>
        </ul>
        <p v-if="!loading && !products.length" class="empty">
          暂无已上架的可签约产品，请先完成产品审核上架。
        </p>
      </section>

      <section class="panel check-panel" aria-labelledby="check-heading">
        <h2 id="check-heading">适当性检查与模拟签约</h2>
        <p v-if="!selected" class="empty">选择一个已上架产品，查看适当性检查结果。</p>
        <template v-else>
          <div class="selected-summary">
            <strong>{{ selectedProduct?.name || selected.productId }}</strong>
            <span>
              {{ selectedProduct?.productCode || selected.productId }} · v{{ selected.version }}
            </span>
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
                <dt>风险测评资料</dt>
                <dd :class="check.riskProfileValid ? 'ok' : 'bad'">
                  {{ check.riskProfileValid ? '有效' : '缺失或失效' }}
                </dd>
              </div>
              <div>
                <dt>风险等级匹配</dt>
                <dd :class="check.riskMatched ? 'ok' : 'bad'">
                  {{ check.riskMatched ? '通过' : '不通过' }}
                </dd>
              </div>
              <div>
                <dt>客户 / 产品等级</dt>
                <dd>{{ check.customerRiskLevel }} / {{ check.productRiskLevel }}</dd>
              </div>
            </dl>

            <div v-if="check.differences.length" class="reason-box warning">
              <strong>适当性差异{{ signedRecord ? '' : '（需签署对应确认书）' }}</strong>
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
            <p v-if="signedRecord && !success" class="signed-note">
              该产品当前版本已签约，无需重复提交。
            </p>

            <form
              v-if="!signedRecord && check.requiredConfirmations.length"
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
                <div class="consent">
                  <input
                    :id="'confirm-' + document.code"
                    :aria-label="'我已阅读并同意《' + document.title + '》'"
                    v-model="confirmed"
                    :disabled="submitting"
                    type="checkbox"
                    :value="document.code"
                  />
                  <span>
                    <label :for="'confirm-' + document.code">我已阅读并同意</label><a
                      :href="'#agreement-' + document.code"
                      aria-haspopup="dialog"
                      @click.prevent="openAgreement(document.code)"
                    >《{{ document.title }}》</a>
                  </span>
                </div>
                <dialog :id="'agreement-' + document.code" :aria-label="document.title">
                  <h3>{{ document.title }}</h3>
                  <p>{{ document.content }}</p>
                  <button type="button" class="quiet-button"
                    @click="($event.currentTarget as HTMLElement).closest('dialog')?.close()">关闭</button>
                </dialog>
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
              <p>提交时间：{{ formatTime(success.createdAt) }}</p>
            </div>
            <RouterLink v-if="signedRecord" class="quiet-button record-link"
              :to="{ name: 'orderRecords', query: { id: signedRecord.id } }">查看签约记录</RouterLink>
          </template>
        </template>
      </section>
    </div>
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
.product-list { list-style: none; padding: 0; margin: 0; display: grid; gap: .75rem; }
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
.tag.signed { background: #dff3e8; color: #136a3f; justify-self: start; }
.selected-summary { display: flex; flex-wrap: wrap; gap: .35rem 1rem; align-items: baseline; margin-bottom: 1rem; }
.selected-summary span { color: var(--muted); font-size: .85rem; }
.result-head { display: flex; flex-wrap: wrap; gap: .75rem; align-items: center; margin-bottom: .75rem; }
.result-badge { padding: .2rem .6rem; border-radius: 999px; font-size: .85rem; font-weight: 700; background: #e7f2ee; color: var(--pine); }
.result-badge.warning { background: #fff1cc; color: #784500; border: 1px solid #d39a32; }
.result-badge.blocked { background: #fde8e5; color: #a03a2f; }
.risk-pair { color: var(--muted); font-size: .85rem; }
.check-grid { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: .5rem; margin: 0 0 1rem; }
.check-grid div { border: 1px solid var(--line); border-radius: .6rem; padding: .55rem .7rem; }
.check-grid dt { color: var(--muted); font-size: .8rem; }
.check-grid dd { margin: .15rem 0 0; font-weight: 700; }
.check-grid dd.ok { color: #136a3f; }
.check-grid dd.bad { color: #a03a2f; }
.reason-box { border-radius: .6rem; padding: .7rem .9rem; margin-bottom: .9rem; font-size: .9rem; }
.reason-box.warning { background: #fff8e8; border: 1px solid #f0d9a7; }
.reason-box.blocked { background: #fdece9; border: 1px solid #efc0b8; }
.reason-box ul { margin: .4rem 0 0; padding-left: 1.2rem; }
.reason-box li { line-height: 1.55; }
.confirmation-form { display: grid; gap: .9rem; }
.confirmation-doc { border: 1px solid var(--line); border-radius: .75rem; margin: 0; padding: .9rem; min-width: 0; }
.confirmation-doc legend { font-weight: 700; padding: 0 .3rem; }
.agreement { background: #f7faf9; border: 1px dashed var(--line); border-radius: .5rem; padding: .7rem; font-size: .85rem; margin: .2rem 0 .6rem; max-height: 10rem; overflow: auto; }
.record-link { display: flex; justify-content: center; margin-top: .8rem; text-decoration: none; color: var(--pine); }
.consent label { cursor: pointer; }
.consent a { color: var(--pine); text-decoration: underline; text-underline-offset: .2em; }
dialog { width: min(32rem, 90vw); max-height: 80vh; border: 1px solid var(--line); border-radius: 1rem; padding: 1.4rem; color: var(--ink); }
dialog::backdrop { background: rgb(15 40 45 / 45%); }
dialog p { white-space: pre-wrap; line-height: 1.8; }
.consent { display: flex; gap: .5rem; align-items: flex-start; font-size: .9rem; }
.confirmation-doc input { margin-top: .25rem; }
.hint { margin: 0; color: var(--muted); font-size: .85rem; }
.signed-note { background: #eef7f4; border-left: 3px solid var(--pine); padding: .6rem .8rem; border-radius: .35rem; margin: 0 0 .9rem; }
.success-box { margin-top: 1rem; background: #e8f6ed; border: 1px solid #a9d9bb; border-radius: .75rem; padding: .9rem 1rem; }
.success-box p { margin: .35rem 0 0; color: var(--ink); }
.order-error { color: #99372e; font-size: .9rem; }
.empty { color: var(--muted); }
@media (max-width: 900px) {
  .orders-layout { grid-template-columns: 1fr; }
}
@media (max-width: 520px) {
  .orders-head { flex-direction: column; }
  .check-grid { grid-template-columns: 1fr; }
}
</style>
