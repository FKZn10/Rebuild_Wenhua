<script lang="ts">
import { defineComponent, h } from 'vue';
import { NGi } from 'naive-ui';

export default defineComponent({
  name: 'JpmGi',
  __GRID_ITEM__: true,
  inheritAttrs: false,
  render() {
    return h(NGi, { ...this.$attrs }, this.$slots);
  }
});
</script>
