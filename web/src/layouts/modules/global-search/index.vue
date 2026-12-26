<script lang="ts" setup>
import { computed } from 'vue';
import { useBoolean } from '@sa/hooks';
import { $t } from '@/locales';
import SearchModal from './components/search-modal.vue';

const props = defineProps<{ iconSize?: number }>();
defineOptions({ name: 'GlobalSearch' });
const sizeInEm = computed(() => props.iconSize || 1);
const { bool: show, toggle } = useBoolean();
</script>

<template>
  <ButtonIcon :tooltip-content="$t('common.search')" @click="toggle">
    <icon-uil-search :width="sizeInEm + 'em'" :height="sizeInEm + 'em'" />
  </ButtonIcon>
  <SearchModal v-model:show="show" />
</template>

<style lang="scss" scoped></style>
