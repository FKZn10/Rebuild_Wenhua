<script lang="ts">
import { defineComponent, h } from 'vue';
import { NTabs } from 'naive-ui';

export default defineComponent({
  name: 'NTabs',
  inheritAttrs: false,
  render() {
    // 必须转发全部命名插槽：naive-ui NTabs 的 #prefix / #suffix 用于在 Tab 滚动区
    // 左右两侧放固定内容（本项目 FlowDesignManage 用它放左右翻页箭头）。
    // 只传 this.$slots.default 会让 #prefix / #suffix 被静默丢弃。
    return h(NTabs, { ...this.$attrs }, this.$slots);
  }
});
</script>
