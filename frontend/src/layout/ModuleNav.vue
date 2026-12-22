<script setup lang="ts">
import ModuleIcon from '../features/ModuleIcon.vue'
import { computed } from 'vue'
import { LayoutGroup, motion, useReducedMotion } from 'motion-v'
import { useRoute } from 'vue-router'
import { visibleModules } from '../features/modules'
import type { CurrentUser } from '../features/session/model'

const props = defineProps<{ user: CurrentUser; group: 'desktop' | 'mobile' }>()
const emit = defineEmits<{ select: [] }>()
const route = useRoute()
const reduce = useReducedMotion()
const links = computed(() => [{ name: 'home', path: '/', title: '工作台' }, ...visibleModules(props.user)])
</script>

<template>
  <nav class="module-nav" aria-label="业务导航">
    <LayoutGroup :id="group">
      <RouterLink v-for="link in links" :key="link.name" :to="link.path" @click="emit('select')">
        <template v-if="route.name === link.name">
          <span v-if="reduce" class="nav-mark" aria-hidden="true"></span>
          <motion.span v-else class="nav-mark" aria-hidden="true"
            layout-id="active-route" :initial="false" :transition="{ duration: .18, ease: 'easeOut' }" />
        </template>
        <ModuleIcon :name="link.name" /> {{ link.title }}
      </RouterLink>
    </LayoutGroup>
  </nav>
</template>
