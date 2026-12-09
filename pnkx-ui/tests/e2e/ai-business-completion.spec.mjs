import { readFileSync, mkdirSync } from 'node:fs'
import { test, expect } from './helpers/setup.mjs'
import { loginAs, clearForceMode, overrideRoute, clearRequests, setStream } from './helpers/mock.mjs'
const planId = 'aabbcc01-0123456789abcdef0123456789a'
const exportId = 'eeffcc01-0123456789abcdef0123456789a'
let token

test.beforeEach(async ({ page }, info) => {
  token = `test-token-complete-business-${info.project.name}`
  await clearRequests(token)
  const routers = JSON.parse(readFileSync(new URL('../mock-server/fixtures/auth.json', import.meta.url)))['GET /getRouters']
  await overrideRoute(token, 'GET', '/getRouters', { code: 200, data: [...routers.data, {
    path: '/ai', component: 'Layout', name: 'CompleteAi', meta: { title: 'AI' }, children: [{ path: 'chat', name: 'AiChat', component: 'px/ai/chat/index', meta: { title: 'AI对话' } }]
  }, { path: '/food', component: 'Layout', name: 'CompleteFood', meta: { title: '餐饮' }, children: [{ path: 'recipes', name: 'CompleteRecipes', component: 'px/life/recipe/index', meta: { title: '菜谱' } }] }] })
  await overrideRoute(token, 'GET', '/ai/chat/sessions', { code: 200, data: [] })
  await overrideRoute(token, 'GET', '/aiModel/list', { code: 200, rows: [{ id: 2, modelName: '合成模型', isDefault: '1' }] })
  await loginAs(page, token); await clearForceMode(page)
})

test('completed personal export downloads through authenticated request and shows expired failures', async ({ page }, info) => {
  const plan = { id: planId, title: '个人导出', status: 'succeeded', revision: 1, steps: [{ step_number: 1, tool_code: 'personal.export', status: 'succeeded', input_json: JSON.stringify({ scopes: ['inventory'], format: 'json', startDate: '2026-12-01', endDate: '2026-12-09' }), result_json: JSON.stringify({ sourceType: 'personal_export', sourceId: exportId, recordCount: 1, format: 'json' }) }] }
  await overrideRoute(token, 'GET', `/operation-plans/${planId}`, { code: 200, data: plan })
  await setStream(token, '/ai/chat/stream', [{ data: '已有个人导出，请下载。' }, { event: 'operation-plan', data: JSON.stringify({ planId }) }, { data: '[DONE]' }])
  const authorizations = []
  let expired = false
  await page.route(`**/personalExports/${exportId}/download`, async route => {
    authorizations.push(route.request().headers().authorization)
    await route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(expired ? { code: 500, msg: '导出已过期，请重新申请' } : { data: { inventory: [{ name: '合成物品' }] } }) })
  })
  await page.goto(info.project.name === 'desktop' ? '/ai/chat?force=pc' : '/m/ai/chat')
  await page.locator('.chat-sender [contenteditable="true"]').fill('查看个人导出')
  await page.getByRole('button', { name: '发送消息', exact: true }).click()
  const button = page.getByRole('button', { name: '下载个人导出（1 条）' })
  await expect(button).toBeVisible()
  const event = page.waitForEvent('download'); await button.click()
  const download = await event; expect(download.suggestedFilename()).toBe('个人数据导出.json')
  expect(authorizations[0]).toBe(`Bearer ${token}`)
  expired = true; await button.click()
  await expect(page.getByText('导出已过期，请重新申请', { exact: true })).toBeVisible()
  const output = new URL(`../../../docs/ui-review/ai-business/${info.project.name}-export.png`, import.meta.url)
  mkdirSync(new URL('.', output), { recursive: true }); await page.screenshot({ path: output.pathname, fullPage: true })
})

test('recipe inventory associations survive candidate loading and save on both clients', async ({ page }, info) => {
  const recipe = { id: 1, title: '合成菜谱', servings: 1, notes: '做法', ingredients: [{ id: 1, name: '鸡蛋', quantity: '6个', inventoryItemId: null }] }
  await overrideRoute(token, 'GET', '/recipe/withIngredients/1', { code: 200, data: recipe })
  await overrideRoute(token, 'GET', '/agent-business/inventory-options', { code: 200, data: { items: [{ id: '10', name: '鸡蛋', current_stock: '4.00', unit: '个' }] } })
  let saved
  await page.route('**/recipe', async route => { saved = route.request().postDataJSON(); await route.fulfill({ json: { code: 200 } }) })
  if (info.project.name === 'desktop') {
    await overrideRoute(token, 'GET', '/recipe/list', { code: 200, rows: [recipe], total: 1 })
    await page.goto('/food/recipes?force=pc')
    await page.getByText('点击编辑', { exact: true }).click()
  } else await page.goto('/m/recipe/detail?id=1')
  await page.getByRole('combobox', { name: '关联本人库存' }).click()
  await page.getByRole('option', { name: '鸡蛋 · 4.00 个' }).click()
  if (info.project.name === 'desktop') {
    await page.locator('.ingredient-head').click()
    await expect(page.locator('.ingredient-row')).toHaveCSS('display', 'grid')
  } else await page.getByText('所需食材', { exact: true }).click()
  await expect(page.locator('.el-select-dropdown:visible')).toHaveCount(0)
  const output = new URL(`../../../docs/ui-review/ai-business/${info.project.name}-recipe-links.png`, import.meta.url)
  mkdirSync(new URL('.', output), { recursive: true }); await page.screenshot({ path: output.pathname, fullPage: true })
  await page.getByRole('button', { name: info.project.name === 'desktop' ? '保存' : '保存食材库存关联', exact: true }).click()
  await expect.poll(() => saved?.ingredients?.[0]?.inventoryItemId).toBe('10')
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1)).toBeTruthy()
})
