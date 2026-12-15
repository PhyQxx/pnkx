import { readFileSync } from 'node:fs'
import { runInNewContext } from 'node:vm'
import { test } from 'node:test'
import assert from 'node:assert/strict'

function worker(windows = []) {
    const listeners = new Map(), shown = [], opened = [], focused = []
    const clients = windows.map(url => ({
        url,
        focus: async () => { focused.push(url) }
    }))
    const self = {
        location: { origin: 'https://example.test' },
        registration: { showNotification: async (...args) => shown.push(args) },
        clients: { matchAll: async () => clients, openWindow: async url => opened.push(url) },
        addEventListener: (type, listener) => listeners.set(type, listener)
    }
    runInNewContext(readFileSync(new URL('../../public/pnkx-web-push.js', import.meta.url), 'utf8'), { self, URL })
    return { listeners, shown, opened, focused }
}

test('reminder notifications show clipped title/body and fallback when absent; test ignores custom text', async () => {
    const { listeners, shown } = worker()
    const events = [
        { kind: 'test', title: 'IGNORED', body: 'IGNORED', tag: 'test-1' },
        { kind: 'reminder', title: '收到一封未读邮件', body: '请打开个人邮箱查看。', tag: 'life-1' },
        { kind: 'reminder', title: '  ', body: '', tag: 'life-2' },
        { kind: 'reminder', title: '标'.repeat(100), body: '文'.repeat(240), tag: 'life-3' },
        { kind: 'unknown', title: 'NO', body: 'NO', tag: 'bad-1' }
    ]
    for (const payload of events) {
        let action
        listeners.get('push')({
            data: { json: () => payload },
            waitUntil: value => { action = value }
        })
        await action
    }
    assert.equal(shown.length, 4)
    assert.equal(shown[0][0], 'PNKX 测试通知')
    assert.ok(!shown[0][1].body.includes('IGNORED'))
    assert.equal(shown[1][0], '收到一封未读邮件')
    assert.equal(shown[1][1].body, '请打开个人邮箱查看。')
    assert.equal(shown[2][0], 'PNKX 提醒')
    assert.equal(shown[2][1].body, '你有一条新的提醒，打开 PNKX 查看。')
    assert.equal(shown[3][0].length, 80)
    assert.ok(shown[3][0].endsWith('…'))
    assert.equal(shown[3][1].body.length, 200)
    assert.ok(shown[3][1].body.endsWith('…'))
})

test('click uses only the fixed same-origin reminder page when no reminder tab is open', async () => {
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

test('click focuses an existing desktop reminder tab instead of opening a duplicate', async () => {
    const { listeners, opened, focused } = worker(['https://example.test/mytool/reminder'])
    let action
    listeners.get('notificationclick')({
        notification: { data: {}, close() {} },
        waitUntil: value => { action = value }
    })
    await action
    assert.deepEqual(focused, ['https://example.test/mytool/reminder'])
    assert.deepEqual(opened, [])
})
