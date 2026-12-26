<script setup lang="ts">
import wenhuaHeaderLogo from '@/assets/imgs/wenhua-header-logo.png';

defineOptions({
  name: 'GlobalLogo'
});

interface Props {
  showTitle?: boolean;
}

withDefaults(defineProps<Props>(), {
  showTitle: true
});
</script>

<template>
  <RouterLink to="/" class="flex-y-center justify-start nowrap-hidden no-underline pr-8px">
    <img :src="wenhuaHeaderLogo" alt="文华学院" class="wh-header-logo" />
  </RouterLink>
</template>

<style scoped>
.wh-header-logo {
  height: 38px;
  width: auto;
  display: block;
  object-fit: contain;
  user-select: none;
  filter: drop-shadow(0 1px 2px rgba(60, 6, 12, 0.28));
}
</style>
