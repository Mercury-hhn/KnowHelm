import { defineConfig } from 'vite';
import vue from '@vitejs/plugin-vue';
import AutoImport from 'unplugin-auto-import/vite';
import Components from 'unplugin-vue-components/vite';
import {
  ElementPlusResolver
} from 'unplugin-vue-components/resolvers';
import { fileURLToPath, URL } from 'node:url';
import { VitePWA } from 'vite-plugin-pwa';

const normalizeName = (raw, fallback = 'asset') => {
  if (!raw) {
    return fallback;
  }
  return raw
    .replace(/\?.*$/, '')
    .replace(/\.[^/.]+$/, '')
    .replace(/[^a-zA-Z0-9]+/g, '-')
    .toLowerCase() || fallback;
};

const resolveChunkName = (chunk, fallback) => {
  if (chunk?.name) {
    return normalizeName(chunk.name, fallback);
  }
  if (chunk?.facadeModuleId) {
    const segments = chunk.facadeModuleId.split(/[\\/]/);
    return normalizeName(segments[segments.length - 1], fallback);
  }
  return fallback;
};

const resolveDevProxyTarget = () => {
  if (process.env.VITE_API_PROXY) {
    return process.env.VITE_API_PROXY;
  }
  return 'http://127.0.0.1:8080';
};

const DEV_PROXY_TARGET = resolveDevProxyTarget();

export default defineConfig({
  plugins: [
    vue(),
    AutoImport({
      resolvers: [ElementPlusResolver()],
    }),
    Components({
      resolvers: [
        ElementPlusResolver(),
      ],
    }),
    VitePWA({
      registerType: 'autoUpdate',
      // Icons already match globPatterns; adding manifest icons again
      // listed each 427 KB PNG twice in the precache.
      includeManifestIcons: false,
        manifest: {
          id: 'xuexitong-learning-platform',
          name: '知航学苑 - 智能教学与学习工作台',
          short_name: '知航学苑',
          description: '智能化在线学习管理系统，支持课程学习、作业管理、AI助手等功能',
          theme_color: '#195d92',
          background_color: '#faf8f5',
          display: 'standalone',
          orientation: 'portrait-primary',
          start_url: '/?source=pwa',
          scope: '/',
        icons: [
          {
            src: '/pwa-192x192.png',
            sizes: '192x192',
            type: 'image/png'
          },
          {
            src: '/pwa-512x512.png',
            sizes: '512x512',
            type: 'image/png'
          },
          {
            src: '/pwa-512x512.png',
            sizes: '512x512',
            type: 'image/png',
            purpose: 'maskable'
          }
        ],
        categories: ['education', 'productivity'],
        lang: 'zh-CN',
        dir: 'ltr',
        prefer_related_applications: false
      },
      workbox: {
        globPatterns: ['**/*.{js,css,html,ico,png,svg,woff2,woff,ttf}'],
        // Libraries only needed for PDF export, charts and knowledge graphs
        // (~2 MB) load from the network when those pages open, instead of
        // being downloaded by every service-worker install.
        globIgnores: [
          '**/assets/vendor-charts.js',
          '**/assets/vendor-docs.js',
          '**/assets/vendor-docs-extra.js',
          '**/assets/vendor-graph.js',
        ],
        maximumFileSizeToCacheInBytes: 5 * 1024 * 1024, // 5MB
        navigateFallback: '/index.html',
        navigateFallbackDenylist: [/^\/api/, /^\/ws/, /^\/files/],
        cleanupOutdatedCaches: true,
        skipWaiting: true,
        clientsClaim: true,
        importScripts: ['/purge-account-caches.js'],
        runtimeCaching: [
          {
            // Private responses must never fall back to another account's cache.
            urlPattern: /^https?:\/\/[^/]+\/(?:api|files)(?:\/|$)/i,
            handler: 'NetworkOnly',
            options: {
              fetchOptions: { cache: 'no-store' }
            }
          },
          {
            urlPattern: /^https:\/\/fonts\.(googleapis|gstatic)\.com/i,
            handler: 'CacheFirst',
            options: {
              cacheName: 'google-fonts-cache',
              expiration: {
                maxEntries: 30,
                maxAgeSeconds: 60 * 60 * 24 * 365 // 1 year
              }
            }
          }
        ]
      },
      devOptions: {
        enabled: false,
        type: 'module',
        navigateFallback: 'index.html'
      }
    })
  ],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  server: {
    host: '127.0.0.1',
    port: 5173,
    allowedHosts: true,
    proxy: {
      '/api': {
        target: DEV_PROXY_TARGET,
        changeOrigin: true
      },
      '/files': {
        target: DEV_PROXY_TARGET,
        changeOrigin: true
      },
      '/ws': {
        target: DEV_PROXY_TARGET,
        changeOrigin: true,
        ws: true
      }
    }
  },
  build: {
    chunkSizeWarningLimit: 1200,
    minify: 'esbuild',
    cssMinify: true,
    sourcemap: false,
    rollupOptions: {
      output: {
        manualChunks(id) {
          // Vite's preload helper is shared by every lazy import. Left
          // unassigned, Rollup parked it inside the jspdf chunk, which made
          // the entry preload jspdf on every first visit.
          if (id.includes('vite/preload-helper') || id.includes('commonjsHelpers')) {
            return 'vendor-runtime';
          }
          if (!id.includes('node_modules')) {
            return undefined;
          }
          if (/element-plus/.test(id)) {
            return 'vendor-ui';
          }
          if (/primevue|primeicons|@primeuix/.test(id)) {
            return 'vendor-prime';
          }
          // zrender is echarts' renderer; keep it out of the shared chunk.
          if (/echarts|zrender/.test(id)) {
            return 'vendor-charts';
          }
          if (/chart\.js/.test(id)) {
            return 'vendor-chartjs';
          }
          if (/d3/.test(id)) {
            return 'vendor-graph';
          }
          if (/lucide-vue-next/.test(id)) {
            return 'vendor-icons';
          }
          if (/jspdf/.test(id)) {
            return 'vendor-docs';
          }
          // jspdf's optional renderers, imported only during PDF export.
          // A fixed name lets the PWA precache skip them.
          if (/html2canvas|canvg|dompurify/.test(id)) {
            return 'vendor-docs-extra';
          }
          if (/sockjs-client|@stomp\/stompjs/.test(id)) {
            return 'vendor-realtime';
          }
          if (/video\.js/.test(id)) {
            return 'vendor-media';
          }
          if (/marked/.test(id)) {
            return 'vendor-markdown';
          }
          if (/vue|vue-router|pinia|vue-i18n|@intlify/.test(id)) {
            return 'vendor-core';
          }
          if (/axios/.test(id)) {
            return 'vendor-utils';
          }
          // No catch-all vendor chunk: it gathered page-only libraries
          // (html2canvas, canvg, animejs, ...) into one file that the entry
          // preloaded. Rollup now places them next to the pages using them.
          return undefined;
        },
        entryFileNames: (chunk) => `assets/${resolveChunkName(chunk, 'entry')}.js`,
        chunkFileNames: (chunk) => `assets/${resolveChunkName(chunk, 'chunk')}.js`,
        assetFileNames: (assetInfo) => {
          const rawName = assetInfo.name || '';
          const ext = rawName.includes('.') ? rawName.substring(rawName.lastIndexOf('.')).toLowerCase() : '';
          return `assets/${normalizeName(rawName, 'asset')}${ext}`;
        }
      }
    }
  }
});
