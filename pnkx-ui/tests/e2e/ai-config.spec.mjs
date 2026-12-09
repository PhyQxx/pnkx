import { readFileSync, mkdirSync } from 'node:fs'
import { test, expect } from './helpers/setup.mjs'
import { loginAs, clearForceMode, overrideRoute, clearRequests, waitForRequest, getRequests } from './helpers/mock.mjs'

const defaults = { revision: 0, readOnlyEnabled: true, planningEnabled: true, conversationEnabled: true, supplyQueriesEnabled: true, financeQueriesEnabled: true, supplyPlanningEnabled: true, extendedQueries: 'reminder,reading,medicine,assignment', extendedPlanning: 'reminder,reading,finance,inventory,supply,assignment,export',
    userIds: '7', modelIds: '1', maxIters: 4, maxToolCalls: 8, maxContextChars: 48000, maxContextMessages: 64, keepTurns: 4 }
let token
test.beforeEach(async ({ page }, info) => {
    token = `test-token-ai-config-${info.project.name}`
    await clearRequests(token)
    const routers = JSON.parse(readFileSync(new URL('../mock-server/fixtures/auth.json', import.meta.url)))['GET /getRouters']
    await overrideRoute(token, 'GET', '/getRouters', { code: 200, data: [...routers.data, {
        path: '/settings', component: 'Layout', name: 'AiSettingsMenu', meta: { title: '设置' }, children: [
            { path: 'ai', name: 'AiModel', component: 'px/life/aiModel/index', meta: { title: 'AI配置' } }
        ]
    }] })
    await overrideRoute(token, 'GET', '/aiModel/list', { code: 200, rows: [{ id: 1, modelName: '测试模型', modelKey: 'test-model', isEnabled: '1', isDefault: '1' }] })
    await overrideRoute(token, 'GET', '/aiConfig/features', { code: 200, data: defaults })
    await loginAs(page, token)
    await clearForceMode(page)
})

test('two tabs preserve model settings and save feature switches with a revision', async ({ page }, info) => {
    await page.goto('/settings/ai?force=pc')
    await expect(page.getByRole('heading', { name: 'AI 配置' })).toBeVisible()
    await expect(page.getByRole('button', { name: '新增模型' })).toBeVisible()
    await page.getByRole('tab', { name: '功能配置' }).click()
    const supply = page.getByRole('switch', { name: '采购、库存与餐饮查询', exact: true })
    await expect(supply).toBeChecked()
    await page.locator('.feature-card').filter({ hasText: '采购、库存与餐饮查询' }).locator('.el-switch').click()
    await page.locator('.feature-card').filter({ hasText: '财务只读查询' }).locator('.el-switch').click()
    const supplyPlanning = page.getByRole('switch', { name: '采购与餐饮草稿', exact: true })
    await expect(supplyPlanning).toBeChecked()
    await page.locator('.feature-card').filter({ hasText: '采购与餐饮草稿' }).locator('.el-switch').click()
    await page.locator('.feature-card').filter({ hasText: '阅读与内容整理' }).locator('.domain-controls label').filter({ hasText: '查询' }).locator('.el-switch').click()
    await page.getByPlaceholder('* 表示所有登录用户；或填写用户编号，用英文逗号分隔').fill('7,8')
    await overrideRoute(token, 'PUT', '/aiConfig/features', { code: 200, data: { ...defaults, revision: 1, supplyQueriesEnabled: false, financeQueriesEnabled: false, supplyPlanningEnabled: false, extendedQueries: 'assignment,medicine,reminder', userIds: '7,8' } })
    await page.getByRole('button', { name: '保存功能配置' }).click()
    await waitForRequest(token, r => r.path === '/aiConfig/features' && r.method === 'PUT' && r.body.revision === 0 && r.body.supplyQueriesEnabled === false && r.body.financeQueriesEnabled === false && r.body.supplyPlanningEnabled === false && r.body.userIds === '7,8' && !r.body.extendedQueries.split(',').includes('reading'))
    await expect(page.getByText('AI 功能配置已保存，新请求立即生效', { exact: true })).toBeVisible()
    await expect(supply).not.toBeChecked()
    await expect(supplyPlanning).not.toBeChecked()
    await expect(page.getByRole('switch', { name: '阅读与内容整理查询', exact: true })).not.toBeChecked()
    // Screenshots stay inside the workspace and contain only synthetic fixture data.
    const output = new URL(`../../../docs/ui-review/ai-config/${info.project.name}.png`, import.meta.url)
    mkdirSync(new URL('.', output), { recursive: true })
    await page.getByRole('heading', { name: 'AI 配置' }).scrollIntoViewIfNeeded()
    await page.screenshot({ path: output.pathname, fullPage: true, animations: 'disabled' })
    await page.getByRole('tab', { name: '模型配置' }).click()
    await expect(page.getByRole('button', { name: '新增模型' })).toBeVisible()
    await overrideRoute(token, 'POST', '/aiModel', { code: 200, msg: 'fixture saved' })
    await page.getByRole('button', { name: '新增模型' }).click()
    await page.getByPlaceholder('如：DeepSeek', { exact: true }).fill('合成测试模型')
    await page.getByPlaceholder('如：deepseek-chat', { exact: true }).fill('synthetic-model')
    await page.getByPlaceholder('如：https://api.deepseek.com', { exact: true }).fill('https://example.invalid')
    await page.getByPlaceholder('请输入API Key', { exact: true }).fill('synthetic-test-key')
    await page.getByRole('button', { name: '保存', exact: true }).click()
    await waitForRequest(token, r => r.path === '/aiModel' && r.method === 'POST' && r.body.modelKey === 'synthetic-model')
})

test('load retry and save failure preserve entered configuration', async ({ page }) => {
    await overrideRoute(token, 'GET', '/aiConfig/features', { code: 500, msg: 'fixture load failure' })
    await page.goto('/settings/ai?force=pc')
    await page.getByRole('tab', { name: '功能配置' }).click()
    await expect(page.getByText('功能配置加载失败，请重新加载；尚未保存的内容会保留。')).toBeVisible()
    await overrideRoute(token, 'GET', '/aiConfig/features', { code: 200, data: defaults })
    await page.getByRole('button', { name: '重新加载', exact: true }).click()
    const input = page.getByPlaceholder('* 表示所有登录用户；或填写用户编号，用英文逗号分隔')
    await input.fill('9')
    await overrideRoute(token, 'PUT', '/aiConfig/features', { code: 500, msg: '配置已被其他人修改' })
    await page.getByRole('button', { name: '保存功能配置' }).click()
    await expect(page.getByText('保存失败，当前填写内容已保留。若配置已被其他人修改，请重新加载后再保存。')).toBeVisible()
    await expect(input).toHaveValue('9')
})

test('ordinary users do not request or edit global feature settings', async ({ page }) => {
    await page.route('**/dev-api/getInfo', route => route.fulfill({ json: { code: 200, roles: ['common'], permissions: [],
        user: { userId: 7, userName: 'fixture', nickName: '普通测试用户', avatar: '' } } }))
    await page.goto('/settings/ai?force=pc')
    await page.getByRole('tab', { name: '功能配置' }).click()
    await expect(page.getByText('仅系统参数管理员可管理全局 AI 功能配置')).toBeVisible()
    await expect(page.getByRole('button', { name: '保存功能配置' })).toHaveCount(0)
    expect(await getRequests(token, { path: '/aiConfig/features' })).toHaveLength(0)
})
