<script setup lang="ts">
import { useAttrs } from 'vue';
import { NPopselect } from 'naive-ui';

defineOptions({
  name: 'JpmPopselect',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NPopselect v-bind="{ ...attrs }" />
</template>
