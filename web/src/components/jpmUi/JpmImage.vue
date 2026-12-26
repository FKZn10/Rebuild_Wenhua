<script setup lang="ts">
import { useAttrs } from 'vue';
import { NImage } from 'naive-ui';

defineOptions({
  name: 'JpmImage',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NImage v-bind="{ ...attrs }"></NImage>
</template>
