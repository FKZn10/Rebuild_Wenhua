<script setup lang="ts">
import { computed, ref, useAttrs } from 'vue';
import { NForm } from 'naive-ui';

defineOptions({
  name: 'JpmForm',
  inheritAttrs: false
});

const props = defineProps<{
  requireMarkPlacement?: 'left' | 'right' | 'right-hanging';
}>();

const markPlacement = computed(() => props.requireMarkPlacement || 'left');

const attrs = useAttrs();
const formRef = ref<InstanceType<typeof NForm>>();
defineExpose({
  validate: (...args: any[]) => (formRef.value as any)?.validate(...args),
  validateFields: (...args: any[]) => (formRef.value as any)?.validateFields(...args),
  restoreValidation: (...args: any[]) => (formRef.value as any)?.restoreValidation(...args),
  clearValidate: (...args: any[]) => (formRef.value as any)?.restoreValidation(...args),
  reset: (...args: any[]) => (formRef.value as any)?.restoreValidation(...args)
});
</script>

<template>
  <NForm ref="formRef" v-bind="{ ...attrs }" :require-mark-placement="markPlacement">
    <slot />
  </NForm>
</template>
