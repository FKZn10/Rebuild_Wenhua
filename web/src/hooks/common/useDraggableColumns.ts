import { computed, h, ref, toValue, type ComputedRef, type MaybeRefOrGetter } from 'vue';
import type { DataTableBaseColumn, DataTableColumn, DataTableColumnKey as ColumnKey, DataTableColumns } from 'naive-ui';

type DropPosition = 'before' | 'after';

function isMovable<T>(column: DataTableColumn<T>): column is DataTableBaseColumn<T> {
  return !column.type && !('children' in column) && !column.fixed && column.key !== 'idx' && column.key !== 'actions';
}

function readOrder(storageKey: string): ColumnKey[] {
  try {
    const keys: unknown = JSON.parse(localStorage.getItem(storageKey) ?? '[]');
    return Array.isArray(keys) ? keys.filter(key => typeof key === 'string' || typeof key === 'number') : [];
  } catch {
    return [];
  }
}

export function useDraggableColumns<T>(
  tableKey: string,
  baseColumns: MaybeRefOrGetter<DataTableColumns<T>>
): ComputedRef<DataTableColumns<T>> {
  const storageKey = `fund-guard:table-columns:${tableKey}`;
  const savedOrder = ref(readOrder(storageKey));
  const draggingKey = ref<ColumnKey | null>(null);
  const dragOverKey = ref<ColumnKey | null>(null);
  const dropPosition = ref<DropPosition | null>(null);

  function clearTarget() {
    dragOverKey.value = null;
    dropPosition.value = null;
  }

  function clearDrag() {
    draggingKey.value = null;
    clearTarget();
  }

  function dragStart(event: DragEvent, key: ColumnKey) {
    clearTarget();
    draggingKey.value = key;
    if (event.dataTransfer) {
      event.dataTransfer.effectAllowed = 'move';
      event.dataTransfer.setData('text/plain', String(key));
    }
  }

  function dragOver(event: DragEvent, key: ColumnKey) {
    if (draggingKey.value === null || draggingKey.value === key) return;
    event.preventDefault();
    if (event.dataTransfer) event.dataTransfer.dropEffect = 'move';
    const { left, width } = (event.currentTarget as HTMLElement).getBoundingClientRect();
    dragOverKey.value = key;
    dropPosition.value = event.clientX < left + width / 2 ? 'before' : 'after';
  }

  function dragLeave(event: DragEvent, key: ColumnKey) {
    const header = event.currentTarget as HTMLElement;
    if (dragOverKey.value === key && !header.contains(event.relatedTarget as Node | null)) clearTarget();
  }

  function drop(event: DragEvent, key: ColumnKey, order: ColumnKey[]) {
    const source = draggingKey.value;
    const target = dragOverKey.value;
    const position = dropPosition.value;
    clearDrag();
    if (source === null || source === key || target !== key || !position) return;
    event.preventDefault();

    // 先移除源列，再定位目标，避免向右拖时插入位置偏移。
    const next = order.filter(item => item !== source);
    const index = next.indexOf(target) + (position === 'after' ? 1 : 0);
    if (index === order.indexOf(source)) return;
    next.splice(index, 0, source);
    savedOrder.value = next;
    try {
      localStorage.setItem(storageKey, JSON.stringify(next));
    } catch {
      // 存储不可用时，仍保留当前页面的列序。
    }
  }

  function withDraggableTitle(column: DataTableBaseColumn<T>, order: ColumnKey[]): DataTableBaseColumn<T> {
    const { key, title } = column;
    return {
      ...column,
      title: current =>
        h('span', {
          class: [
            'fg-column-title',
            { 'is-dragging': draggingKey.value === key },
            dragOverKey.value === key && `drop-${dropPosition.value}`
          ],
          draggable: true,
          onDragstart: (event: DragEvent) => dragStart(event, key),
          onDragover: (event: DragEvent) => dragOver(event, key),
          onDragleave: (event: DragEvent) => dragLeave(event, key),
          onDrop: (event: DragEvent) => drop(event, key, order),
          onDragend: clearDrag
        }, [typeof title === 'function' ? title(current) : title])
    };
  }

  return computed(() => {
    const columns = toValue(baseColumns);
    const movable = new Map(columns.filter(isMovable).map(column => [column.key, column]));
    const order = [...new Set([...savedOrder.value, ...movable.keys()])].filter(key => movable.has(key));
    let cursor = 0;

    // 仅替换可移动列所在的槽位，所有锁定列保留原位置。
    return columns.map(column =>
      isMovable(column) ? withDraggableTitle(movable.get(order[cursor++])!, order) : column
    );
  });
}
