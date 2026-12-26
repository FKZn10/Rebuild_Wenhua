// @unocss-include
import { getColorPalette, getRgb } from '@sa/color';
import { DARK_CLASS } from '@/constants/app';
import { localStg } from '@/utils/storage';
import { toggleHtmlClass } from '@/utils/common';
import { $t } from '@/locales';

export function setupLoading() {
  const themeColor = localStg.get('themeColor') || '#646cff';
  const darkMode = localStg.get('darkMode') || false;
  const palette = getColorPalette(themeColor);

  const { r, g, b } = getRgb(themeColor);

  const primaryColor = `--primary-color: ${r} ${g} ${b}`;

  const svgCssVars = Array.from(palette.entries())
    .map(([key, value]) => `--logo-color-${key}: ${value}`)
    .join(';');

  const cssVars = `${primaryColor}; ${svgCssVars}`;

  if (darkMode) {
    toggleHtmlClass(DARK_CLASS).add();
  }

  const loadingClasses = [
    'left-0 top-0',
    'left-0 bottom-0 animate-delay-500',
    'right-0 top-0 animate-delay-1000',
    'right-0 bottom-0 animate-delay-1500'
  ];

  const dot = loadingClasses
    .map(item => {
      return `<div class="absolute w-16px h-16px bg-primary rounded-8px animate-pulse ${item}"></div>`;
    })
    .join('\n');

  const loading = `
<div class="fixed-center flex-col bg-layout" style="${cssVars}">
  <div class="w-128px h-128px">
    ${getLogoSvg()}
  </div>
  <div class="w-56px h-56px my-36px">
    <div class="relative h-full animate-spin">
      ${dot}
    </div>
  </div>
  <h2 class="text-28px font-500 text-primary">${$t('system.title')}</h2>
</div>`;

  const app = document.getElementById('app');

  if (app) {
    app.innerHTML = loading;
  }
}

function getLogoSvg() {
  const logoSvg = `<svg
        width="100%"
        height="100%"
        viewBox="0 0 800 400"
        xmlns="http://www.w3.org/2000/svg"
      >
        <defs>
          <linearGradient id="JPMLinearGradient" x1="0%" y1="0%" x2="100%" y2="100%">
            <stop offset="0%" stop-color="var(--logo-color-600)" />
            <stop offset="50%" stop-color="var(--logo-color-500)" />
            <stop offset="100%" stop-color="var(--logo-color-700)" />
          </linearGradient>
          <linearGradient id="TextGradient" x1="0%" y1="0%" x2="100%" y2="0%">
            <stop offset="0%" stop-color="var(--logo-color-700)" />
            <stop offset="100%" stop-color="var(--logo-color-500)" />
          </linearGradient>
        </defs>

        <g>
          <circle cx="80" cy="200" r="60" fill="url(#JPMLinearGradient)" />
          <circle cx="80" cy="200" r="45" fill="#ffffff" />
          <path d="M 65 180 L 95 180 L 95 220 L 65 220 Z" fill="url(#JPMLinearGradient)" />
          <circle cx="80" cy="200" r="12" fill="url(#JPMLinearGradient)" />

          <rect x="160" y="130" width="60" height="140" rx="8" fill="url(#JPMLinearGradient)" />

          <path d="M 240 130 L 240 270 L 280 270 L 280 190 L 340 190 L 340 130 Z" fill="url(#JPMLinearGradient)" />

          <text x="380" y="205" font-family="Arial, sans-serif" font-size="52" font-weight="bold" fill="url(#TextGradient)">M</text>

          <text x="480" y="210" font-family="Arial, sans-serif" font-size="32" fill="var(--logo-color-400)">soft</text>

          <text x="580" y="200" font-family="SimHei, Arial, sans-serif" font-size="36" font-weight="bold" fill="url(#TextGradient)">建</text>
          <text x="630" y="200" font-family="SimHei, Arial, sans-serif" font-size="36" font-weight="bold" fill="url(#TextGradient)">普</text>
          <text x="680" y="200" font-family="SimHei, Arial, sans-serif" font-size="36" font-weight="bold" fill="url(#TextGradient)">软</text>
          <text x="730" y="200" font-family="SimHei, Arial, sans-serif" font-size="36" font-weight="bold" fill="url(#TextGradient)">件</text>
        </g>
      </svg>
  `;

  return logoSvg;
}
