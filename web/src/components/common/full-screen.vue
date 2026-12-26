<script setup lang="ts">
import { computed } from 'vue';
import { $t } from '@/locales';

defineOptions({
  name: 'FullScreen'
});

interface Props {
  full?: boolean;
  iconSize?: number;
}

const props = defineProps<Props>();
const sizeInEm = computed(() => props.iconSize || 1);
</script>

<template>
  <ButtonIcon :key="String(full)" :tooltip-content="full ? $t('icon.fullscreenExit') : $t('icon.fullscreen')">
    <icon-gridicons-fullscreen-exit v-if="full" :width="sizeInEm + 'em'" :height="sizeInEm + 'em'" />
    <icon-gridicons-fullscreen v-else :width="sizeInEm + 'em'" :height="sizeInEm + 'em'" />
  </ButtonIcon>
</template>

<style scoped></style>
