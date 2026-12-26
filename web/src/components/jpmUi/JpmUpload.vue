<script setup lang="ts">
import { useAttrs } from 'vue';
import { NUpload } from 'naive-ui';

defineOptions({
  name: 'JpmUpload',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NUpload v-bind="{ ...attrs }">
    <slot />
  </NUpload>
</template>
