<script setup lang="ts">
import { computed, ref } from 'vue'
import { ApiError } from '../../api'
import { riskLevels } from '../product/model'
import { useSession } from '../session/store'
import { permissions } from '../session/model'
import { reviewApi } from './api'
import { decisionError, reviewError, type Action, type Decision, type Detail } from './model'

const props = defineProps<{ detail: Detail; pending: boolean }>()
const emit = defineEmits<{ changed: [detail: Detail]; busy: [value: boolean]; reload: [] }>()
const session = useSession()
const reason = ref('')
const risk = ref('')
const error = ref('')
const stale = ref(false)
const working = ref(false)
const isOps = computed(() => session.hasPermission(permissions.initial))
const isCommittee = computed(() => session.hasPermission(permissions.final))
const initial = computed(() => props.pending && props.detail.status === 'PENDING_INITIAL' && isOps.value)
const final = computed(() => props.pending && props.detail.status === 'PENDING_FINAL' && isCommittee.value)
const mismatch = computed(() => final.value && risk.value && risk.value !== props.detail.rounds.at(-1)?.snapshot.riskLevel)
const listed = computed(() => props.detail.status === 'LISTED' && props.detail.listing)
const canStop = computed(() => isOps.value && listed.value && !listed.value.stoppedAt)
const canRetry = computed(() => canStop.value && !props.detail.listing?.publishedAt)
const canDelist = computed(() => isCommittee.value && listed.value)

async function act(action: Action, decision?: Decision) {
  if (working.value || stale.value) return
  error.value = decisionError(action, decision, reason.value, risk.value)
  if (error.value) return
  if (action === 'stop' && !window.confirm('确认停售？客户将无法继续签约。')) return
  if (action === 'delist' && !window.confirm('确认下架？该产品将无法再次发行。')) return
  working.value = true
  emit('busy', true)
  try {
    emit('changed', await reviewApi.act(props.detail.productId, action, props.detail.version, reason.value, decision, risk.value))
  } catch (failure) {
    error.value = reviewError(failure)
    stale.value = failure instanceof ApiError && (failure.status === 409 || failure.status === 404)
  } finally {
    working.value = false
    emit('busy', false)
  }
}
</script>

<template>
  <section v-if="initial || final || canStop || canDelist" class="review-actions" aria-label="处理操作">
    <h3>{{ initial ? '运营初审' : final ? '投委会终审' : '发布管理' }}</h3>
    <p v-if="initial">请核对策略权限、模板、评级材料、对外文案、费用和转入限制。</p>
    <p v-if="canRetry">当前版本尚未同步成功，客户暂不可见。</p>
    <label v-if="final">会签风险等级
      <select v-model="risk" :disabled="working || stale" @change="error = ''">
        <option value="">选择投委会会签结论</option>
        <option v-for="level in riskLevels" :key="level.value" :value="level.value">{{ level.label }}</option>
      </select>
    </label>
    <p v-if="mismatch" class="warning">会签与申报等级不一致，本次将退回投顾修改，原等级不变。</p>
    <label>{{ initial || final ? '审核意见' : '操作理由' }}
      <textarea v-model="reason" rows="2" maxlength="500" :disabled="working || stale" @input="error = ''"
        :placeholder="initial || final ? '驳回时请明确说明修改要求' : '停售或下架时必填'" />
    </label>
    <p v-if="error" class="warning" role="alert">{{ error }}</p>
    <button v-if="stale" class="quiet-button" @click="emit('reload')">重新加载队列</button>
    <div v-else-if="initial || final" class="buttons">
      <button class="quiet-button danger" :disabled="working" @click="act(initial ? 'initial' : 'final', 'REJECT')">驳回</button>
      <button class="primary-button" :disabled="working" @click="act(initial ? 'initial' : 'final', 'APPROVE')">
        {{ initial ? '初审通过' : mismatch ? '按评级差异退回' : '终审通过并上架' }}
      </button>
    </div>
    <div v-else class="buttons">
      <button v-if="canRetry" class="primary-button" :disabled="working" @click="act('retry')">重试同步</button>
      <button v-if="canStop" class="quiet-button danger" :disabled="working" @click="act('stop')">停售</button>
      <button v-if="canDelist" class="quiet-button danger" :disabled="working" @click="act('delist')">下架</button>
    </div>
  </section>
</template>

<style scoped>
.review-actions { border-top: 1px solid var(--line); margin-top: 1.4rem; padding-top: 1.25rem; }
h3 { font-size: 1.05rem; margin: 0; }
p { font-size: .9rem; margin: .5rem 0; }
label { display: grid; gap: .4rem; font-size: .9rem; font-weight: 650; margin: .85rem 0; }
textarea, select { font: inherit; font-weight: 400; padding: .7rem; border: 1px solid #b9cec8; border-radius: .5rem; resize: vertical; width: 100%; color: var(--ink); background: var(--paper); }
.buttons { display: flex; flex-wrap: wrap; gap: .75rem; justify-content: flex-end; }
.danger, .warning { color: #9a392b; }
.danger { border-color: #dcafa6; }
.danger:hover { background: #fff4ee; }
button:disabled { opacity: .6; }
</style>
