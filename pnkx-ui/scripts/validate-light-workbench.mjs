import { readFileSync } from 'node:fs'
import { strict as assert } from 'node:assert'

const read = path => readFileSync(new URL(`../${path}`, import.meta.url), 'utf8')

const designTokens = read('src/assets/styles/design-tokens.scss')
const indexScss = read('src/assets/styles/index.scss')
const modernOverrides = read('src/assets/styles/modern-overrides.scss')
const sidebarScss = read('src/assets/styles/sidebar.scss')
const layout = read('src/layout/index.vue')
const navbar = read('src/layout/components/Navbar.vue')
const logo = read('src/layout/components/Sidebar/Logo.vue')
const tagsView = read('src/layout/components/TagsView/index.vue')
const appMain = read('src/layout/components/AppMain.vue')
const login = read('src/views/login.vue')
const dashboard = read('src/views/index.vue')

const requiredTokens = [
  '--pnkx-bg: #f5f8fc',
  '--pnkx-bg-soft: #eef3fa',
  '--pnkx-surface: #ffffff',
  '--pnkx-surface-muted: #f8fafc',
  '--pnkx-border: #dfe7f0',
  '--pnkx-border-soft: #e9eff6',
  '--pnkx-text: #1f2937',
  '--pnkx-text-secondary: #526176',
  '--pnkx-text-muted: #64748b',
  '--pnkx-primary: #2563eb',
  '--pnkx-primary-soft: #dbeafe',
  '--pnkx-success-soft: #dcfce7',
  '--pnkx-warning-soft: #fef3c7',
  '--pnkx-info-soft: #dbeafe',
  '--pnkx-danger-soft: #fee2e2',
  '--pnkx-amount-income: #166534',
  '--pnkx-amount-expense: #b91c1c',
  '--pnkx-amount-neutral: #526176',
  '--pnkx-reader-bg: #f7f4ec',
  '--pnkx-reader-surface: #17202e'
]

for (const token of requiredTokens) {
  assert(designTokens.includes(token), `Missing light workbench token: ${token}`)
}

const requiredGlobalAnchors = [
  '.filter-panel',
  '.table-page',
  '.page-toolbar',
  '.batch-toolbar',
  '.p-card'
]

for (const anchor of requiredGlobalAnchors) {
  assert(indexScss.includes(anchor), `Global app styles must include ${anchor}`)
}

assert(indexScss.includes('background: var(--pnkx-bg)'), 'Global app background must use --pnkx-bg')
assert(!indexScss.includes('linear-gradient(135deg, #667eea 0%, #764ba2 100%)'), 'Global app styles must not use the old purple-blue gradient')
assert(modernOverrides.includes('.el-button--primary'), 'Primary button overrides must target .el-button--primary')
assert(modernOverrides.includes('background: var(--pnkx-primary);'), 'Primary button must use solid --pnkx-primary')
assert(!modernOverrides.includes('linear-gradient(135deg, var(--color-primary-500)'), 'Primary buttons must not use the old heavy blue gradient')
assert(!modernOverrides.includes('linear-gradient(135deg, #667eea 0%, #764ba2 100%)'), 'Primary buttons must not use the old purple-blue gradient')
assert(sidebarScss.includes('var(--pnkx-surface)') && sidebarScss.includes('var(--pnkx-primary-soft)'), 'Sidebar must use light workbench surfaces')
assert(!sidebarScss.includes('linear-gradient(180deg, #1f2d3d 0%, #304156 100%)'), 'Sidebar must not use the old heavy dark gradient')
assert(layout.includes('quick-action-dock'), 'Layout must expose the quick-action-dock anchor')
assert(navbar.includes('height: 52px') && navbar.includes('var(--pnkx-surface)'), 'Navbar must be the 52px light command bar')
assert(navbar.includes('navbar-action'), 'Navbar must expose navbar-action controls')
assert(navbar.includes('el-breadcrumb__inner'), 'Navbar breadcrumb must expose el-breadcrumb__inner styles')
assert(logo.includes('var(--pnkx-primary-soft)'), 'Sidebar logo must use the light primary soft surface')
assert(tagsView.includes('var(--pnkx-primary-soft)') && !tagsView.includes('activeStyle(tag)'), 'TagsView active styles must use light tokens, not inline theme color')
assert(appMain.includes('var(--pnkx-bg)'), 'AppMain must use --pnkx-bg surface background')
assert(login.includes('login-workbench'), 'Login page must use the light workbench anchor')
assert(login.includes('login-panel'), 'Login page must expose the login-panel anchor')
assert(login.includes('visual-card'), 'Login page must expose the visual-card anchor')
assert(!login.includes('decoration-circle'), 'Login page must remove decorative circles')
assert(dashboard.includes('workbench-dashboard'), 'Dashboard must use the workbench-dashboard anchor')
assert(dashboard.includes('wb-toolbar'), 'Dashboard must expose wb-toolbar')
assert(dashboard.includes('wb-grid'), 'Dashboard must expose wb-grid')
assert(read('src/views/homepage/workbench/workbench.scss').includes('var(--pnkx-bg)'), 'Workbench styles must bind --pnkx-bg')

console.log('Light workbench validation passed')
