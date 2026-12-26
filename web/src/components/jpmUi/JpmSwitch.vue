<script setup lang="ts">
import { useAttrs } from 'vue';
import { NSwitch } from 'naive-ui';

defineOptions({
  name: 'JpmSwitch',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NSwitch v-bind="{ ...attrs }">
    <slot />
  </NSwitch>
</template>
