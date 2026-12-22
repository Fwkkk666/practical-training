<script setup lang="ts">
import { computed } from 'vue'
import ModuleIcon from './ModuleIcon.vue'
import AllocationBands from './AllocationBands.vue'
import { visibleModules } from './modules'
import { useSession } from './session/store'

const session = useSession()
const entries = computed(() => visibleModules(session.user))
</script>

<template>
  <section class="workspace-home">
    <div class="home-hero">
      <AllocationBands />
      <h1>工作台</h1>
      <p>{{ session.user?.displayName }}，欢迎回来</p>
    </div>
    <h2>业务入口</h2>
    <ul v-if="entries.length" class="module-directory" aria-label="可用业务入口">
      <li v-for="item in entries" :key="item.name">
        <RouterLink :to="item.path">
          <ModuleIcon :name="item.name" />
          <span><strong>{{ item.title }}</strong><small>{{ item.description }}</small></span>
          <span aria-hidden="true" class="module-arrow">→</span>
        </RouterLink>
      </li>
    </ul>
    <p v-else>当前账号暂无可用入口。</p>
  </section>
</template>
