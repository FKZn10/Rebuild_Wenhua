import { createApp } from 'vue';
import './plugins/assets';
import Naive from 'naive-ui';
import {
  setupAppErrorHandle,
  setupDayjs,
  setupIconifyOffline,
  setupLoading,
  setupNProgress
} from './plugins';
import { setupStore } from './store';
import { setupRouter } from './router';
import { setupI18n } from './locales';
import { setupJpm } from '@/components/jpmUi';
import App from './App.vue';

setupJpm();

async function setupApp() {
  setupLoading();

  setupNProgress();

  setupIconifyOffline();

  setupDayjs();

  const app = createApp(App);

  app.use(Naive);

  setupStore(app);

  await setupRouter(app);

  setupI18n(app);

  setupAppErrorHandle(app);

  app.mount('#app');
}

setupApp();
