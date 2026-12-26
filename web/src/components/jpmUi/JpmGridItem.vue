<script lang="ts">
import { defineComponent, h } from 'vue';
import { NGridItem } from 'naive-ui';

export default defineComponent({
  name: 'GridItem',
  __GRID_ITEM__: true,
  inheritAttrs: false,
  render() {
    return h(NGridItem, { ...this.$attrs }, this.$slots.default);
  }
});
</script>
