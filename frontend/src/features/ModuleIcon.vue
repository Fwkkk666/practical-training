<script setup lang="ts">
const paths: Record<string, string> = {
  home: 'M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z',
  products: 'M13 3H4v18h16v-8 M8 16l1-4 10-10 3 3-10 10z M16 5l3 3',
  portfolio: 'M10 3a9 9 0 1 0 11 11H10z M14 2v8h8a9 9 0 0 0-8-8z',
  review: 'M8 4H4v18h16V4h-4 M8 2h8v5H8z M8 14l3 3 5-6',
  market: 'M3 9l2-6h14l2 6M3 9a3 3 0 0 0 6 0 3 3 0 0 0 6 0 3 3 0 0 0 6 0M5 12v9h14v-9M10 21v-5h4v5',
  orderRecords: 'M3 12a9 9 0 1 1 3 6.7M3 5v7h6M12 7v5l3 2',
  orders: 'M5 3h14v18l-4-2-3 2-3-2-4 2z M9 8h6M9 13h6',
}
defineProps<{ name: string }>()
</script>

<template>
  <svg class="module-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor"
    stroke-width="1.65" stroke-linejoin="round" stroke-linecap="round" aria-hidden="true">
    <path :d="paths[name] ?? paths.home" />
  </svg>
</template>
