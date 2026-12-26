<script setup lang="ts">
import { useAttrs } from 'vue';
import { NAutoComplete } from 'naive-ui';

defineOptions({
  name: 'JpmAutoComplete',
  inheritAttrs: false
});

const attrs = useAttrs();
</script>

<template>
  <NAutoComplete v-bind="{ ...attrs }" />
</template>
