export const DEFAULT_LOGO_TEXT = '文华学院';

export type HeadImageType = 'headBg' | 'headLog' | 'headLogImg';

export const DEFAULT_HEADER_REL_IDS: Record<HeadImageType, string> = {
  headBg: '0_headBg',
  headLog: '0_headLog',
  headLogImg: '0_headLogImg'
};

export const themeSettings: App.Theme.ThemeSetting = {
  themeScheme: 'light',
  grayscale: false,
  colourWeakness: false,
  recommendColor: false,
  // 与清爽蓝色顶栏协调一致的企业蓝主色
  themeColor: '#2563eb',
  themeRadius: 6,
  otherColor: {
    info: '#2563eb',
    success: '#16a34a',
    warning: '#d97706',
    error: '#dc2626'
  },
  isInfoFollowPrimary: true,
  layout: { mode: 'top-hybrid-sidebar-main', scrollMode: 'content' },
  page: { animate: true, animateMode: 'fade-slide' },
  header: {
    height: 62,
    bgColor: '#8b1622',
    bgImage: DEFAULT_HEADER_REL_IDS.headBg,
    iconSize: 1,
    logoWidth: 32,
    logoImage: DEFAULT_HEADER_REL_IDS.headLogImg,
    logoText: DEFAULT_LOGO_TEXT,
    logoIcon: DEFAULT_HEADER_REL_IDS.headLog,
    logoType: 'textIcon',
    breadcrumb: { visible: false, showIcon: false },
    multilingual: { visible: false },
    globalSearch: { visible: false }
  },
  tab: {
    visible: true,
    cache: true,
    height: 44,
    mode: 'chrome',
    closeTabByMiddleClick: false,
    reloadOnSwitch: false
  },
  fixedHeaderAndTab: true,
  sider: {
    inverted: false,
    bgColor: '',
    bgColorScope: false,
    width: 210,
    collapsedWidth: 64,
    mixWidth: 90,
    mixCollapsedWidth: 64,
    mixChildMenuWidth: 200,
    autoSelectFirstMenu: false
  },
  // 关闭底部版权条，释放垂直空间避免遮挡滚动区
  footer: { visible: false, fixed: false, height: 0, right: true },
  watermark: {
    visible: false,
    text: '合同资金管控',
    enableUserName: false,
    enableTime: false,
    timeFormat: 'YYYY-MM-DD HH:mm'
  },
  tokens: {
    light: {
      colors: {
        container: 'rgb(255, 255, 255)',
        layout: 'rgb(245, 247, 250)',
        inverted: 'rgb(0, 20, 40)',
        'base-text': 'rgb(31, 41, 55)'
      },
      boxShadow: {
        header: '0 1px 3px rgb(15, 23, 42, 0.08)',
        sider: '1px 0 0 0 rgb(235, 238, 245)',
        tab: 'none'
      }
    },
    dark: {
      colors: {
        container: 'rgb(28, 28, 28)',
        layout: 'rgb(18, 18, 18)',
        'base-text': 'rgb(224, 224, 224)'
      }
    }
  }
};

export const overrideThemeSettings: Partial<App.Theme.ThemeSetting> = {
  header: {
    height: 62,
    bgColor: '#8b1622',
    bgImage: DEFAULT_HEADER_REL_IDS.headBg,
    iconSize: 1,
    logoWidth: 32,
    logoImage: DEFAULT_HEADER_REL_IDS.headLogImg,
    logoText: DEFAULT_LOGO_TEXT,
    logoIcon: DEFAULT_HEADER_REL_IDS.headLog,
    logoType: 'textIcon',
    breadcrumb: { visible: false, showIcon: false },
    multilingual: { visible: false },
    globalSearch: { visible: false }
  }
};
