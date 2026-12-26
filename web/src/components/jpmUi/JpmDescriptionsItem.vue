<script lang="ts">
import { defineComponent, h } from 'vue';
import { NDescriptionsItem } from 'naive-ui';
import { DESCRIPTION_ITEM_FLAG } from 'naive-ui/es/descriptions/src/utils';

export default defineComponent({
  name: 'NDescriptionsItem',
  [DESCRIPTION_ITEM_FLAG]: true,
  inheritAttrs: false,
  render() {
    return h(NDescriptionsItem, { ...this.$attrs }, this.$slots.default);
  }
});
</script>
