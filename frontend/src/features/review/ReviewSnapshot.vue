<script setup lang="ts">
import { horizonLabel, requirementLabel, riskLabel } from '../product/model'
import { hasOpeningRisk } from '../portfolio/model'
import { materialFields, type Snapshot } from './model'

defineProps<{ snapshot: Snapshot }>()
const amount = (value: string) => Number(value).toLocaleString('zh-CN', { minimumFractionDigits: 2 })
</script>

<template>
  <section class="snapshot" aria-label="送审快照">
    <dl class="facts">
      <div><dt>申报风险</dt><dd>{{ riskLabel(snapshot.riskLevel) }}</dd></div>
      <div><dt>投资策略</dt><dd>{{ snapshot.strategyName }}</dd></div>
      <div><dt>产品要素</dt><dd>{{ snapshot.featureName }}</dd></div>
      <div><dt>投资期限</dt><dd>{{ horizonLabel(snapshot.investmentHorizon) }}</dd></div>
      <div><dt>双录</dt><dd>{{ requirementLabel(snapshot.dualRecordingRequired) }}</dd></div>
      <div><dt>CA 认证</dt><dd>{{ requirementLabel(snapshot.caRequired) }}</dd></div>
    </dl>
    <h3>目标配置 <small>{{ snapshot.funds.length }} 只基金</small></h3>
    <ul class="weights">
      <li v-for="fund in snapshot.funds" :key="fund.code">
        <div><strong>{{ fund.name }}</strong><small>{{ fund.code }} · {{ fund.category }}</small></div>
        <span class="track"><span :style="{ width: fund.weight + '%' }" /></span>
        <b>{{ fund.weight }}%</b>
        <p v-if="hasOpeningRisk(fund)" class="opening">
          锁定期 {{ fund.lockDays }} 天 · {{ fund.openingArrangement || '开放安排以基金条款为准' }}<br>
          {{ fund.riskNotice || '锁定或非开放期间可能无法赎回，请关注流动性风险。' }}
        </p>
      </li>
      <li class="cash">
        <strong>现金</strong>
        <span class="track"><span :style="{ width: snapshot.cashWeight + '%' }" /></span>
        <b>{{ snapshot.cashWeight }}%</b>
      </li>
    </ul>
    <p v-if="snapshot.concentrationNote" class="concentration"><strong>集中度说明</strong>　{{ snapshot.concentrationNote }}</p>
    <h3>申报材料</h3>
    <dl class="materials">
      <div v-for="[key, label] in materialFields" :key="key">
        <dt>{{ label }}</dt><dd>{{ snapshot.materials[key] }}</dd>
      </div>
      <div><dt>比较基准</dt><dd>{{ snapshot.terms.benchmark }}</dd></div>
      <div><dt>转入限制</dt><dd>首次起购 {{ amount(snapshot.terms.minimum) }} 元，日上限 {{ amount(snapshot.terms.dailyLimit) }} 元</dd></div>
      <div><dt>交易与费用</dt><dd>{{ snapshot.terms.hours }}{{ snapshot.terms.fee }}</dd></div>
    </dl>
  </section>
</template>

<style scoped>
.snapshot { overflow-wrap: anywhere; font-size: .925rem; }
.facts { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: .8rem 1rem; margin: 0; padding: 1rem; background: #f1f7f5; border-radius: .65rem; }
dt, small { color: var(--muted); font-size: .82rem; }
dd { margin: 0; white-space: pre-wrap; }
.facts dd { margin-top: .3rem; font-weight: 650; }
h3 { margin: 1.25rem 0 .6rem; font-size: 1rem; }
h3 small { margin-left: .4rem; font-weight: 400; }
.weights { padding: 0; margin: 0; list-style: none; }
.weights li { display: grid; grid-template-columns: minmax(0, 1.5fr) minmax(2rem, 1fr) 5rem; align-items: center; gap: 1rem; padding: .65rem .3rem; border-bottom: 1px solid #e7eeec; }
.weights small { display: inline-block; margin-left: .65rem; }
.weights b { text-align: right; font-size: .94rem; }
.track, .track span { display: block; height: .4rem; border-radius: .3rem; background: #e8efed; }
.track span { background: #298776; }
.cash .track span { background: #bd8632; }
.concentration, .opening { color: #735400; background: #fff7e6; padding: .75rem; border-radius: .5rem; }
.opening { grid-column: 1 / -1; margin: 0; font-size: .85rem; }
.materials { display: grid; gap: .55rem; margin: 0; }
.materials > div { display: grid; gap: .75rem; grid-template-columns: 5.5rem minmax(0, 1fr); line-height: 1.6; }
.materials dt { font-size: .9rem; }
@media (max-width: 640px) {
  .facts { gap: .75rem .5rem; padding: .75rem; }
  .weights li { gap: .6rem; grid-template-columns: minmax(0, 1fr) 15% 4.5rem; }
  .weights small { display: block; margin: .2rem 0 0; font-size: .74rem; }
  .materials > div { gap: .4rem; grid-template-columns: 4.7rem minmax(0, 1fr); }
}
</style>
