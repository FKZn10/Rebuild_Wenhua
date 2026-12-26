<script setup lang="ts">
import { useAttrs } from 'vue';
import { NMention } from 'naive-ui';

defineOptions({
  name: 'JpmMention',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NMention v-bind="{ ...attrs }">
    <slot />
  </NMention>
</template>
