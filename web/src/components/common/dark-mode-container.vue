<script setup lang="ts">
import { computed } from 'vue';

defineOptions({ name: 'DarkModeContainer' });

interface Props {
  inverted?: boolean;
  bgColor?: string;
  bgImage?: string;
  bgColorScope?: boolean;
  type?: string;
}
const props = defineProps<Props>();
const hexToRgb = (hex: string) => {
  const result = /^#?([a-f\d]{2})([a-f\d]{2})([a-f\d]{2})$/i.exec(hex);
  return result
    ? {
        r: parseInt(result[1], 16),
        g: parseInt(result[2], 16),
        b: parseInt(result[3], 16)
      }
    : null;
};

const getLuminance = (hex: string) => {
  const rgb = hexToRgb(hex);
  if (!rgb) return 0;
  const toLinear = (v: number) => {
    v /= 255;
    return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
  };
  return 0.2126 * toLinear(rgb.r) + 0.7152 * toLinear(rgb.g) + 0.0722 * toLinear(rgb.b);
};

const textColor = computed(() => {
  if (!props.bgColor) return '';
  const luminance = getLuminance(props.bgColor);
  return luminance > 0.5 ? '' : '#ffffff';
});

const backgroundImage = computed(() => {
  return props.bgImage ? `url(${props.bgImage})` : '';
});

const bgColorStr = computed(() => {
  let className = '';
  switch (props.type) {
    case 'sidebar':
      if (props.inverted) {
        if (props.bgColorScope) {
          className = 'custom-menu-style';
        } else {
          className = 'bg-inverted-custom text-' + (props.bgColor || '#1f1f1f');
        }
      }
      break;
    case 'header':
      className = props.bgColor ? 'bg-inverted-custom' : '';
      if (props.bgImage) {
        className += ' bg-image';
      }
      className += ' text-color-custom';
      break;
    default:
      className = '';
      break;
  }
  return className.trim();
});
</script>

<template>
  <div class="bg-container text-base-text transition-300" :class="bgColorStr">
    <slot></slot>
  </div>
</template>

<style scoped>
.bg-inverted-custom {
  background-color: v-bind('props.bgColor');
  --un-bg-opacity: 1;
}

.text-color-custom,
.text-color-custom * {
  color: v-bind('textColor') !important;
}

.bg-image {
  background-image: v-bind('backgroundImage');
  background-size: cover;
  background-position: center;
  background-repeat: no-repeat;
}

.custom-menu-style :deep(.simplebar-content) {
  margin: 5px !important;
  background-color: v-bind('props.bgColor');
}
</style>
