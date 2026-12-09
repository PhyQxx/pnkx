import test from 'node:test'
import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { planActionBody, revisionBody } from '../../../src/utils/planEditing.js'

test('agent confirmations use the loaded revision and reject a different chat session', () => {
  const plan = { revision: 0, agentSessionId: 'session-a', status: 'awaiting_confirmation', steps: [{ tool_code: 'note.create', input_json: '{"title":"T","content":"C"}' }] }
  assert.deepEqual(planActionBody(plan, 'session-a'), { expectedRevision: 0, sessionId: 'session-a' })
  assert.deepEqual(planActionBody(plan), { expectedRevision: 0, sessionId: 'session-a' })
  assert.throws(() => planActionBody(plan, 'session-b'))
  assert.throws(() => planActionBody({ revision: undefined }))
  assert.throws(() => planActionBody({ revision: -1 }))
  assert.throws(() => planActionBody({ revision: null }))
  assert.deepEqual(revisionBody(plan, { title: 'updated', content: 'C' }), { sessionId: 'session-a', expectedRevision: 0, fields: { title: 'updated', content: 'C' } })
  assert.deepEqual(planActionBody({ revision: 2 }), { expectedRevision: 2 })
})

test('chat transport sends session and active plan without accepting a user identity', async () => {
  let source = await readFile(new URL('../../../src/api/px/ai/chat.js', import.meta.url), 'utf8')
  source = source.replace(/^import \{ currentTurnId, createTurnId \}[^\n]*$/m,
    `import { currentTurnId, createTurnId } from '${new URL('../../../src/utils/chatHistoryPolicy.js', import.meta.url).href}'`)
  source = source.replace(/import request[^\n]*\n/, 'const request = () => {}\n').replaceAll('import.meta.env.VUE_APP_BASE_API', '"/api"')
  const api = await import('data:text/javascript;base64,' + Buffer.from(source).toString('base64'))
  const originalFetch = globalThis.fetch, originalStorage = globalThis.localStorage
  let sent
  globalThis.localStorage = { getItem: () => null }
  globalThis.fetch = async (url, options) => { sent = JSON.parse(options.body); return {} }
  try {
    await api.chatStream('改成周日', [], null, false, 'session-a', 'plan-a')
    assert.equal(sent.sessionId, 'session-a'); assert.equal(sent.planId, 'plan-a'); assert.equal(sent.thinking, false)
    assert.equal('userId' in sent, false)
    assert.match(sent.requestId, /^[A-Za-z0-9_-]{1,64}$/)
    const policy = await import(new URL('../../../src/utils/chatHistoryPolicy.js', import.meta.url).href)
    const saved=[]; const history=policy.createChatHistoryStore({appendMessage:async data=>{saved.push(data);return{}},loadMessages:async()=>[]})
    await history.recordUser('session-a','下一条')
    await api.chatStream('下一条', [], null, null, 'session-a')
    assert.equal(sent.requestId,saved[0].turnId)
    await history.recordAssistant('session-a','答复',null)
    assert.equal(saved[1].turnId,saved[0].turnId)
    await history.recordAssistant('session-a','确认回执',null)
    assert.notEqual(saved[2].turnId,saved[0].turnId)
    await api.chatStream('hello')
    assert.equal('sessionId' in sent, false); assert.equal('planId' in sent, false)
  } finally { globalThis.fetch = originalFetch; globalThis.localStorage = originalStorage }
})
