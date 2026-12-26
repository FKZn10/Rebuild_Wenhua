<script setup lang="ts">
import { useAttrs } from 'vue';
import { NAvatar } from 'naive-ui';

defineOptions({
  name: 'JpmAvatar',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NAvatar v-bind="{ ...attrs }">
    <slot />
  </NAvatar>
</template>
