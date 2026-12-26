<script setup lang="ts">
import { NCol } from 'naive-ui';
</script>

<template>
  <NCol v-bind="$attrs">
    <slot />
  </NCol>
</template>
