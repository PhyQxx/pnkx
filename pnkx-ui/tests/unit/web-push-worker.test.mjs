import { readFileSync } from 'node:fs'
import { runInNewContext } from 'node:vm'
import { test } from 'node:test'
import assert from 'node:assert/strict'

function worker() {
    const listeners = new Map(), shown = [], opened = []
    const self = {
        location: { origin: 'https://example.test' },
        registration: { showNotification: async (...args) => shown.push(args) },
        clients: { matchAll: async () => [], openWindow: async url => opened.push(url) },
        addEventListener: (type, listener) => listeners.set(type, listener)
    }
    runInNewContext(readFileSync(new URL('../../public/pnkx-web-push.js', import.meta.url), 'utf8'), { self, URL })
    return { listeners, shown, opened }
}

test('lock-screen notifications ignore submitted private text', async () => {
    const { listeners, shown } = worker()
    for (const kind of ['test', 'reminder', 'unknown']) {
        let action
        listeners.get('push')({ data: { json: () => ({ kind, title: 'PRIVATE', body: 'PRIVATE', tag: 'life-1' }) },
            waitUntil: value => { action = value } })
        await action
    }
    assert.equal(shown.length, 2)
    assert.deepEqual(shown.map(item => item[0]), ['PNKX 测试通知', 'PNKX 提醒'])
    assert.ok(!JSON.stringify(shown).includes('PRIVATE'))
})

test('click uses only the fixed same-origin reminder page', async () => {
    const { listeners, opened } = worker()
    let action, closed = false
    listeners.get('notificationclick')({
        notification: { data: { url: 'https://untrusted.example' }, close() { closed = true } },
        waitUntil: value => { action = value }
    })
    await action
    assert.equal(closed, true)
    assert.deepEqual(opened, ['https://example.test/m/reminder'])
})
