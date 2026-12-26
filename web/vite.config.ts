import process from 'node:process';
import { URL, fileURLToPath } from 'node:url';
import { defineConfig, loadEnv } from 'vite';
import { setupVitePlugins } from './build/plugins';
import { createViteProxy, getBuildTime } from './build/config';

export default defineConfig(configEnv => {
  const viteEnv = loadEnv(configEnv.mode, process.cwd()) as unknown as Env.ImportMeta;

  const buildTime = getBuildTime();

  const enableProxy = configEnv.command === 'serve' && !configEnv.isPreview;

  return {
    base: viteEnv.VITE_BASE_URL || '/',
    resolve: {
      extensions: ['.mjs', '.mts', '.ts', '.js', '.tsx', '.jsx', '.json'],
      alias: [
        { find: '@', replacement: fileURLToPath(new URL('./src', import.meta.url)) },
        { find: '~', replacement: fileURLToPath(new URL('./', import.meta.url)) },
        {
          find: /^stream$/,
          replacement: fileURLToPath(new URL('./build/stubs/node-builtin-empty.cjs', import.meta.url))
        },
        {
          find: /^readable-stream$/,
          replacement: fileURLToPath(new URL('./build/stubs/node-builtin-empty.cjs', import.meta.url))
        }
      ]
    },
    css: {
      preprocessorOptions: {
        scss: {
          api: 'modern-compiler',
          additionalData: `@use "@/styles/scss/global.scss" as *;`
        }
      }
    },
    plugins: setupVitePlugins(viteEnv, buildTime),
    define: {
      BUILD_TIME: JSON.stringify(buildTime)
    },
    server: {
      host: '0.0.0.0',
      port: 9527,
      open: false,
      proxy: {
        ...(createViteProxy(viteEnv, enableProxy) || {}),
        '/api': {
          target: viteEnv.VITE_SERVICE_BASE_URL || 'http://127.0.0.1:8080',
          changeOrigin: true
        }
      }
    },
    preview: {
      port: 9725
    },
    build: {
      reportCompressedSize: false,
      sourcemap: viteEnv.VITE_SOURCE_MAP === 'Y',
      commonjsOptions: {
        ignoreTryCatch: false
      }
    }
  };
});
