import { test, expect, skipUnlessProject } from './helpers/setup.mjs'
import { loginAs } from './helpers/mock.mjs'

test.describe('普通账号待办写入', () => {
    test.beforeEach(skipUnlessProject('desktop'))

    test('没有按钮权限仍可新增和保存自己的待办，写入被拒时保留草稿', async ({ page }) => {
        await loginAs(page, 'test-token-todo-normal-user')
        await page.route('**/dev-api/getInfo', route => route.fulfill({ json: {
            code: 200, permissions: [], roles: ['common'],
            user: { userId: 2, userName: 'common', nickName: '普通用户', avatar: '' }
        } }))
        let task = { id: 9801, content: '普通账号的待办', createBy: '2', performer: '2', status: false, label: '' }
        let created
        let updated
        let rejectWrite = false
        await page.route('**/dev-api/admin/toDo**', async route => {
            const req = route.request()
            const path = new URL(req.url()).pathname
            if (path.endsWith('/list')) {
                const rows = new URL(req.url()).searchParams.get('status') === '1' ? [] : [task]
                return route.fulfill({ json: { code: 200, rows, total: rows.length } })
            }
            if (path.endsWith('/9801')) return route.fulfill({ json: { code: 200, data: task } })
            if (path.endsWith('/toDo') && req.method() === 'POST') {
                created = req.postDataJSON()
                return route.fulfill({ json: { code: 200, data: 9802 } })
            }
            if (path.endsWith('/toDo') && req.method() === 'PUT') {
                if (rejectWrite) return route.fulfill({ json: { code: 500, msg: '记录不存在或无权操作' } })
                updated = req.postDataJSON()
                task = { ...task, ...updated }
                return route.fulfill({ json: { code: 200 } })
            }
            return route.fallback()
        })
        await page.goto('/px/life/todo')
        await page.getByRole('textbox', { name: '新待办标题' }).fill('普通账号新增')
        await page.getByRole('button', { name: '新建', exact: true }).click()
        await expect.poll(() => created?.content).toBe('普通账号新增')
        await expect(page.getByRole('textbox', { name: '新待办标题' })).toHaveValue('')

        await page.getByRole('button', { name: '普通账号的待办', exact: true }).click()
        const title = page.getByRole('textbox', { name: '待办标题', exact: true })
        await title.fill('普通账号修改成功')
        await page.getByRole('button', { name: '保存', exact: true }).click()
        await expect.poll(() => updated?.content).toBe('普通账号修改成功')
        await page.getByRole('button', { name: '普通账号修改成功', exact: true }).click()
        rejectWrite = true
        await title.fill('拒绝写入时的草稿')
        await page.getByRole('button', { name: '保存', exact: true }).click()
        await expect(page.getByText('记录不存在或无权操作', { exact: true })).toBeVisible()
        await expect(title).toHaveValue('拒绝写入时的草稿')
    })
})
