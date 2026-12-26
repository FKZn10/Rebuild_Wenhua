import { h } from 'vue';
import { $t } from '@/locales';
import dayjs from 'dayjs';

export function transformRecordToOption<T extends Record<string, string>>(record: T) {
  return Object.entries(record).map(([value, label]) => ({
    value,
    label
  })) as CommonType.Option<keyof T, T[keyof T]>[];
}

export function translateOptions(options: CommonType.Option<string, App.I18n.I18nKey>[]) {
  return options.map(option => ({
    ...option,
    label: $t(option.label)
  }));
}

export function toggleHtmlClass(className: string) {
  function add() {
    document.documentElement.classList.add(className);
  }
  function remove() {
    document.documentElement.classList.remove(className);
  }
  return { add, remove };
}

export function guid() {
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => {
    const r = (Math.random() * 16) | 0;
    const v = c === 'x' ? r : (r & 0x3) | 0x8;
    return v.toString(16);
  });
}

export function formatDateTime(value: string | number | Date | null | undefined, format = 'YYYY-MM-DD HH:mm:ss'): string {
  if (!value) return '';
  return dayjs(value).format(format);
}

export function formatDate(value: string | number | Date | null | undefined, format = 'YYYY-MM-DD'): string {
  return formatDateTime(value, format);
}

export function formatYuan(value: number | null | undefined): string {
  if (value === null || value === undefined || Number.isNaN(value)) return '-';
  return value.toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

export function formatWan(value: number | null | undefined): string {
  if (value === null || value === undefined || Number.isNaN(value)) return '-';
  return (value / 10000).toLocaleString('zh-CN', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
}

const AVATAR_COLORS = ['#c4563d', '#5856d6', '#2b85f5', '#0f9d58', '#d97706', '#7c3aed'];

/** 对齐 JPMsoft 列表页「圆姓氏头像 + 姓名」单元格渲染 */
export function renderUserAvatarCell(rawName: string | null | undefined) {
  const clean = (rawName || '-').replace(/（.*?）/g, '').trim();
  if (!clean || clean === '-') return h('span', { style: { color: '#9ca3af' } }, '-');
  const firstChar = clean.slice(0, 1);
  const colorIdx = clean.charCodeAt(0) % AVATAR_COLORS.length;
  return h(
    'span',
    { style: { display: 'inline-flex', alignItems: 'center', gap: '6px', whiteSpace: 'nowrap' } },
    [
      h(
        'span',
        {
          style: {
            width: '20px',
            height: '20px',
            borderRadius: '50%',
            backgroundColor: AVATAR_COLORS[colorIdx],
            color: '#fff',
            fontSize: '11px',
            fontWeight: 600,
            display: 'inline-flex',
            alignItems: 'center',
            justifyContent: 'center',
            flexShrink: 0
          }
        },
        firstChar
      ),
      h('span', { style: { fontSize: '13px', color: '#333' } }, clean)
    ]
  );
}

/** 轻量前端 CSV 导出（带 UTF-8 BOM，Excel 直接打开不乱码） */
export function exportRowsToCsv(filename: string, headers: string[], rows: (string | number | null | undefined)[][]) {
  const esc = (v: any) => {
    const s = v === null || v === undefined ? '' : String(v);
    return `"${s.replace(/"/g, '""')}"`;
  };
  const lines = [headers.map(esc).join(','), ...rows.map(r => r.map(esc).join(','))];
  const blob = new Blob(['\uFEFF' + lines.join('\r\n')], { type: 'text/csv;charset=utf-8;' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = `${filename}.csv`;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
}
