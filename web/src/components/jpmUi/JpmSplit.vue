<script setup lang="ts">
import { NSplit } from 'naive-ui';
</script>

<template>
  <NSplit>
    <template #1><slot name="1" /></template>
    <template #2><slot name="2" /></template>
    <template #resize-trigger><slot name="resize-trigger" /></template>
  </NSplit>
</template>
