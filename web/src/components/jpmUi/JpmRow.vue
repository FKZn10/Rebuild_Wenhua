<script setup lang="ts">
import { NRow } from 'naive-ui';
</script>

<template>
  <NRow v-bind="$attrs">
    <slot />
  </NRow>
</template>
