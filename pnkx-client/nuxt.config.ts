// https://nuxt.com/docs/api/configuration/nuxt-config

export default defineNuxtConfig({
  srcDir: 'src',
  runtimeConfig: {
    // 布尔值：构建时由环境决定默认值，部署后可用 NUXT_PUBLIC_ANALYTICS_ENABLED=true/false 覆盖
    public: { analyticsEnabled: (process.env.NUXT_PUBLIC_ANALYTICS_ENABLED ?? String(process.env.NODE_ENV === 'production')) === 'true' }
  },
  app: {
    head: {
      charset: 'utf-8',
      viewport:
        'width=device-width,initial-scale=1,minimum-scale=1,maximum-scale=1,user-scalable=no,viewport-fit=cover',
      title: 'Pei你看雪',
      meta: [
        { name: 'keywords', content: 'Pei你看雪,博客,前端,后端,Vue,SpringBoot' },
        { name: 'description', content: 'PNKX，Pei你看雪情侣博客' },
        // OG 社交卡片兜底（文章页动态覆盖）
        { property: 'og:site_name', content: 'Pei你看雪' },
        { property: 'og:type', content: 'website' },
        { property: 'og:url', content: 'https://pnkx.top' },
        { name: 'twitter:card', content: 'summary' }
      ],
      link: [
        {
          rel: 'stylesheet',
          href: 'https://ftp.pnkx.top:8/ftp/pnkx/static/css/pnkx.min.css'
        }
      ],
      script: [
        // 星空背景
        {
          src: 'https://ftp.pnkx.top:8/ftp/pnkx/static/js/starrySky.min.js',
          defer: true
        },
        // 聊天机器人（embed 地址含 token，从环境变量 AI_EMBED_URL 读取，未配置则不注入）
        ...(process.env.AI_EMBED_URL ? [{ src: process.env.AI_EMBED_URL }] : [])
      ]
    }
  },
  build: {
    // naive-ui 依赖 vueuc（CommonJS 包），现代 Nuxt 3 的 SSR 开发服务器基于 vite-node，
    // 必须在 dev 与 prod 都进行转译，否则 SSR 时 Node 原生 ESM 加载器会报
    // "Named export 'VResizeObserver' not found"。
    transpile: [
      'naive-ui',
      'vueuc',
      '@css-render/vue3-ssr',
      '@juggle/resize-observer',
      'markdown-it'
    ]
  },
  vite: {
    // build: {
    //   chunkSizeWarningLimit: 1500,
    //   rollupOptions: {
    //     output: {
    //       manualChunks(id) {
    //         if (id.includes('node_modules')) {
    //           return id.toString().split('node_modules/')[1].split('/')[0].toString()
    //         }
    //       }
    //     }
    //   }
    // },
    optimizeDeps: {
      // 这些包的 main 指向 UMD 产物且没有 exports 字段，浏览器端拿不到全局 Vue
      // 会导致 `e.Vue` 为 undefined，页面水合时崩溃白屏。
      // 通过预打包让 esbuild 解析 module 字段并将 vue 外置，得到纯净的 ESM。
      include:
        process.env.NODE_ENV === 'development'
          ? [
              'naive-ui',
              'vueuc',
              'vue3-danmaku',
              'vue-waterfall-plugin-next',
              'markdown-it/dist/markdown-it.js',
              'markdown-it-container',
              'markdown-it-for-inline',
              'highlight.js/lib/common',
              // clipboard ships UMD; convert it to ESM before lazy article imports.
              'clipboard'
            ]
          : []
    }
  },
  css: ['@/assets/css/animation.css', '@/assets/css/component.css', '@/assets/css/cyanosis.css'],
  // 代理
  nitro: {
    devProxy: {
      '/prod-api': {
        target: `https://pnkx.top/prod-api`,
        changeOrigin: true
      },
    }
  },
  modules: [
    '@nuxtjs/tailwindcss',
    '@pinia/nuxt',
    '@pinia-plugin-persistedstate/nuxt',
    '@vueuse/nuxt',
    '@nuxtjs/device',
    'nuxt-icon',
    '@nuxtjs/color-mode'
  ],
  // @pinia/nuxt 0.5 无 pinia 配置项；defineStore/acceptHMRUpdate 由模块无条件自动导入，
  // store 目录的自动导入由下方 imports.dirs 提供（相对 srcDir）
  piniaPersistedstate: {
    storage: 'sessionStorage'
  },
  imports: {
    dirs: ['stores']
  },
  tailwindcss: {
    cssPath: '~/assets/css/tailwind.css',
    configPath: 'tailwind.config'
  },
  colorMode: {
    classSuffix: ''
  }
})
