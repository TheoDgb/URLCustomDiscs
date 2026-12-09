import { defineConfig } from 'vitepress'
import { tabsMarkdownPlugin } from 'vitepress-plugin-tabs'

const discord = 'https://discord.com/invite/tdWztKWzcm'
const modrinth = 'https://modrinth.com/plugin/url-custom-discs'

export default defineConfig({
  title: 'URLCustomDiscs',
  description: 'Create and play custom music discs from a link or an audio file, right in game. Paper plugin and Fabric/NeoForge mod.',
  lang: 'en-US',
  // The site is served from theodgb.github.io/URLCustomDiscs/. With a domain of your own, set base to '/'.
  // base: '/URLCustomDiscs/',
  base: '/',
  cleanUrls: true,
  lastUpdated: true,
  // The README images live in docs/media; they are not pages.
  srcExclude: ['media/**', 'README.md'],

  head: [
    // ['link', { rel: 'icon', type: 'image/png', href: '/URLCustomDiscs/favicon.png' }],
    ['link', { rel: 'icon', type: 'image/png', href: '/favicon.png' }],
    ['meta', { name: 'theme-color', content: '#3d9be0' }],
    // ['meta', { property: 'og:image', content: 'https://theodgb.github.io/URLCustomDiscs/logo.png' }],
    ['meta', { property: 'og:image', content: 'https://ucd-docs.theodgb.dev/logo.png' }],
  ],

  markdown: {
    config(md) {
      md.use(tabsMarkdownPlugin as any)
    },
  },

  themeConfig: {
    logo: '/logo.png',
    siteTitle: 'URLCustomDiscs',

    nav: [
      { text: 'Get started', link: '/guide/getting-started' },
      { text: 'Which mode?', link: '/guide/which-mode' },
      { text: 'Commands', link: '/guide/commands' },
      { text: 'Download', link: modrinth },
    ],

    sidebar: [
      {
        text: 'Getting started',
        items: [
          { text: 'Introduction', link: '/guide/introduction' },
          { text: 'Installation', link: '/guide/getting-started' },
          { text: 'Which mode should I use?', link: '/guide/which-mode' },
        ],
      },
      {
        text: 'Using it',
        items: [
          { text: 'Creating discs', link: '/guide/creating-discs' },
          { text: 'Commands', link: '/guide/commands' },
          { text: 'Permissions', link: '/guide/permissions' },
          { text: 'Playing songs without a jukebox', link: '/guide/playsound' },
        ],
      },
      {
        text: 'Modes',
        items: [
          { text: 'API mode (Free and Premium)', link: '/modes/api' },
          { text: 'Self-hosted mode', link: '/modes/self-hosted' },
          { text: 'Client mode (mod)', link: '/modes/client' },
        ],
      },
      {
        text: 'Server setup',
        items: [
          { text: 'Configuration', link: '/guide/configuration' },
          { text: 'Messages', link: '/guide/messages' },
          { text: 'Bedrock players (Geyser)', link: '/guide/bedrock' },
        ],
      },
      {
        text: 'Help',
        items: [
          { text: 'Common problems', link: '/guide/troubleshooting' },
          { text: 'Support the project', link: '/about/support' },
        ],
      },
      {
        text: 'About',
        items: [
          { text: 'License and disclaimer', link: '/about/license' },
          { text: 'Third-party tools', link: '/about/third-party' },
        ],
      },
    ],

    socialLinks: [
      { icon: 'github', link: 'https://github.com/TheoDgb/URLCustomDiscs' },
      { icon: 'discord', link: discord },
      { icon: 'kofi', link: 'https://ko-fi.com/mcallium' },
    ],

    search: { provider: 'local' },

    editLink: {
      pattern: 'https://github.com/TheoDgb/URLCustomDiscs/edit/main/docs/:path',
      text: 'Edit this page on GitHub',
    },

    outline: { level: [2, 3], label: 'On this page' },

    footer: {
      message: 'Free for non-commercial servers (PolyForm Noncommercial 1.0.0).',
      copyright: 'Made by TheoDgb',
    },
  },
})
