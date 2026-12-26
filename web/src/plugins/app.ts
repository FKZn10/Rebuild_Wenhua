import type { App } from 'vue';

export function setupAppErrorHandle(app: App) {
  app.config.errorHandler = (err, _vm, info) => {
    // eslint-disable-next-line no-console
    console.error('[Vue error]', err, info);
  };
}

export function setupAppVersionNotification() {
  // noop in local demo mode
}
