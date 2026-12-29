<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ApiError } from '../../api'
import { isEditable, type ProductDetail } from '../product/model'
import { permissions } from '../session/model'
import { useSession } from '../session/store'
import { reviewApi } from './api'
import { materialFields, rejection, reviewError, stateLabel, type Detail, type Materials } from './model'
import ReviewHistory from './ReviewHistory.vue'

const props = defineProps<{ product: ProductDetail; dirty: boolean; busy: boolean }>()
const emit = defineEmits<{ submitted: [detail: Detail]; submitting: [value: boolean]; reload: [] }>()
const route = useRoute()
const session = useSession()
const section = ref<HTMLElement>()
const detail = ref<Detail>()
const materials = reactive<Materials>({ feature: '', strategy: '', warning: '', manager: '', rationale: '' })
const loading = ref(false)
const saving = ref(false)
const stale = ref(false)
const error = ref('')
const last = computed(() => detail.value?.rounds.at(-1))
const editable = computed(() => session.hasPermission(permissions.product) && isEditable(props.product.status))
const disabled = computed(() => props.busy || saving.value || stale.value || props.dirty || loading.value)
let request = 0

async function load() {
  const current = ++request
  loading.value = true
  stale.value = false
  error.value = ''
  try {
    const value = await reviewApi.history(props.product.id)
    if (current !== request) return
    if (value.version !== props.product.version) {
      stale.value = true
      error.value = '产品状态已更新，请重新加载。'
      return
    }
    if (!detail.value) Object.assign(materials, value.rounds.at(-1)?.snapshot.materials)
    detail.value = value
  } catch (reason) {
    if (current === request) error.value = reviewError(reason)
  } finally {
    if (current === request) loading.value = false
  }
}

watch(() => props.product, async () => {
  await load()
  if (route.hash === '#submission' && route.query.productId === props.product.id) {
    await nextTick()
    section.value?.scrollIntoView({ block: 'start' })
  }
}, { immediate: true })

async function submit() {
  if (!editable.value || !detail.value || disabled.value || !props.product.funds.length) return
  const missing = materialFields.find(([key]) => !materials[key].trim())
  if (missing) { error.value = `请填写${missing[1]}`; return }
  error.value = ''
  saving.value = true
  emit('submitting', true)
  try {
    const result = await reviewApi.submit(props.product.id, props.product.version, materials)
    detail.value = result
    emit('submitted', result)
  } catch (reason) {
    error.value = reviewError(reason)
    stale.value = reason instanceof ApiError && reason.code === 'CONFLICT'
  } finally {
    saving.value = false
    emit('submitting', false)
  }
}
</script>

<template>
  <section id="submission" ref="section" class="submission" aria-label="产品送审">
    <div class="submission-head">
      <h3>{{ editable ? '送审材料' : '审核进度' }}</h3>
      <button type="button" class="refresh" :disabled="busy || saving || dirty || loading" @click="emit('reload')">
        重新加载
      </button>
    </div>
    <p v-if="loading" role="status">正在读取审核记录…</p>
    <template v-else-if="detail">
      <p v-if="product.status === 'REJECTED'" class="return-note">
        <strong>驳回理由</strong>　{{ rejection(last) }}<br>请修改后重新提交，产品代码保持不变。
      </p>
      <p v-else-if="!editable" class="progress" role="status">{{ stateLabel(detail) }} · 共 {{ detail.rounds.length }} 轮送审</p>
      <p v-if="editable && !product.funds.length">请先配置并保存至少一只基金。</p>
      <form v-else-if="editable" @submit.prevent="submit">
        <p>送审时保存以下材料并锁定 v{{ product.version }} 的配置。前四项随获批版本对外展示，评级依据仅供内部审核。</p>
        <label v-for="[key, label, hint] in materialFields" :key="key">
          {{ label }}
          <textarea v-model="materials[key]" rows="2" maxlength="500" :placeholder="hint" :disabled="busy || saving" required
            @input="!stale && (error = '')" />
        </label>
        <p v-if="dirty">产品基本信息有未保存修改，请先保存草稿。</p>
        <button type="submit" class="primary-button" :disabled="disabled">
          {{ saving ? '正在送审…' : product.status === 'REJECTED' ? '重新提交审核' : '提交审核' }}
        </button>
      </form>
    </template>
    <p v-if="error" class="return-note" role="alert">{{ error }}</p>
    <ReviewHistory v-if="detail" :detail="detail" />
  </section>
</template>

<style scoped>
.submission { margin-top: 1.5rem; padding-top: 1.15rem; border-top: 1px solid var(--line); scroll-margin-top: 1rem; }
.submission-head { display: flex; justify-content: space-between; align-items: center; }
h3 { margin: 0; font-size: 1.05rem; }
.refresh { border: 0; background: none; padding: .5rem; color: var(--pine); font-size: .88rem; cursor: pointer; }
p { font-size: .9rem; margin: .4rem 0 .8rem; }
label { display: grid; gap: .4rem; margin-bottom: .9rem; font-size: .9rem; font-weight: 650; }
textarea { width: 100%; padding: .65rem; border: 1px solid #bccfc9; font: inherit; font-weight: 400; border-radius: .5rem; resize: vertical; }
.progress, .return-note { border-radius: .5rem; padding: .8rem 1rem; color: var(--pine); background: #e6f3ee; }
.return-note { background: #fff0ea; color: #923829; overflow-wrap: anywhere; white-space: pre-wrap; }
button:disabled { opacity: .55; cursor: not-allowed; }
</style>
