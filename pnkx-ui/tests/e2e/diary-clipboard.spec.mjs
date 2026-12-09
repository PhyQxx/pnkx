import { test, expect, skipUnlessProject } from './helpers/setup.mjs'
import { loginAs } from './helpers/mock.mjs'

test.beforeEach(skipUnlessProject('desktop'))

test('日记编辑抽屉可以复制选中的正文', async ({ page, context }) => {
    await loginAs(page)
    await context.grantPermissions(['clipboard-read', 'clipboard-write'])
    await page.goto('/px/life/diary?diaryId=9201')

    const editor = page.getByRole('dialog', { name: '编辑日记' }).locator('.ql-editor')
    const selectedText = '早上八点出发'
    await expect(editor).toContainText(selectedText)
    await page.evaluate(() => navigator.clipboard.writeText('复制前的内容'))
    await editor.evaluate((element, length) => {
        element.focus()
        const text = element.querySelector('p').firstChild
        const selection = element.ownerDocument.getSelection()
        selection.setBaseAndExtent(text, 0, text, length)
    }, selectedText.length)

    await page.keyboard.press('ControlOrMeta+C')
    await expect.poll(() => page.evaluate(() => navigator.clipboard.readText())).toBe(selectedText)
})
