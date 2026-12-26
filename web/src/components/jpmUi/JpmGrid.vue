<script lang="ts">
import { defineComponent, h } from 'vue';
import { NGrid } from 'naive-ui';

export default defineComponent({
  name: 'JpmGrid',
  inheritAttrs: false,
  render() {
    return h(NGrid, { ...this.$attrs }, this.$slots);
  }
});
</script>
