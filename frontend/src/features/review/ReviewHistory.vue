<script setup lang="ts">
import { eventLabels, formatTime, rejection, roundLabel, type Detail } from './model'
import ReviewSnapshot from './ReviewSnapshot.vue'

defineProps<{ detail: Detail; hideCurrentSnapshot?: boolean }>()
</script>

<template>
  <section v-if="detail.rounds.length" class="history" aria-label="审核历史">
    <h3>审核历史 <small>共 {{ detail.rounds.length }} 轮</small></h3>
    <ol>
      <li v-for="(round, index) in detail.rounds" :key="round.submittedVersion">
        <div class="round-title">
          <strong>第 {{ index + 1 }} 轮 · v{{ round.submittedVersion }}</strong>
          <span :class="{ rejected: !!rejection(round) }">{{ roundLabel(round) }}</span>
        </div>
        <p>{{ round.submittedBy }} 提交 · {{ formatTime(round.submittedAt) }}</p>
        <template v-for="[stage, approval] in [['运营初审', round.initial], ['投委会终审', round.finalReview]] as const" :key="stage">
          <div v-if="approval" class="record">
            <strong>{{ stage }}{{ approval.decision === 'REJECT' ? '驳回' : '通过' }}</strong>
            <span v-if="approval.riskLevel"> · 会签 {{ approval.riskLevel }}</span>
            <p>{{ approval.reviewer }} · {{ formatTime(approval.at) }}</p>
            <p v-if="approval.reason" class="reason">{{ approval.reason }}</p>
          </div>
        </template>
        <details v-if="!hideCurrentSnapshot || index < detail.rounds.length - 1">
          <summary>送审快照 · {{ round.snapshot.name }}</summary>
          <ReviewSnapshot :snapshot="round.snapshot" />
        </details>
      </li>
      <li v-if="detail.listing">
        <strong>自动上架 · v{{ detail.listing.version }}</strong>
        <p>{{ formatTime(detail.listing.listedAt) }}</p>
        <div v-for="(event, index) in detail.events" :key="index" class="record">
          <strong>{{ eventLabels[event.result] }}</strong>
          <p>{{ event.actor }} · {{ formatTime(event.at) }}</p>
          <p class="reason">{{ event.reason }}</p>
        </div>
      </li>
    </ol>
  </section>
</template>

<style scoped>
.history { padding-top: 1.2rem; margin-top: 1.4rem; border-top: 1px solid var(--line); overflow-wrap: anywhere; }
h3 { margin: 0 0 1rem; font-size: 1.05rem; }
small { margin-left: .4rem; font-weight: 400; color: var(--muted); }
ol { margin: 0; list-style: none; padding-left: .35rem; }
li { position: relative; padding: 0 0 1rem 1.2rem; border-left: 2px solid var(--line); font-size: .9rem; }
li:last-child { border-left-color: transparent; padding-bottom: 0; }
li::before { content: ''; position: absolute; top: .3rem; left: -.36rem; height: .62rem; width: .62rem; background: var(--pine); border-radius: 50%; }
.round-title { display: flex; gap: .5rem; align-items: baseline; flex-wrap: wrap; }
.round-title span { color: var(--pine); font-weight: 600; }
.round-title .rejected { color: #9b4133; }
p { font-size: .82rem; margin: .2rem 0; }
.record { margin: .75rem 0; }
.reason { white-space: pre-wrap; color: var(--ink); font-size: .9rem; }
summary { color: var(--pine); cursor: pointer; padding: .45rem 0; font-weight: 600; }
details[open] { padding-bottom: .6rem; }
</style>
