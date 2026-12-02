import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import test from 'node:test'
import ts from 'typescript'

const source = await readFile(new URL('../src/utils/sse.ts', import.meta.url), 'utf8')
const js = ts.transpile(source, { module: ts.ModuleKind.ESNext, target: ts.ScriptTarget.ES2020 })
const { connectSSE, closeSSE } = await import(`data:text/javascript;base64,${Buffer.from(js).toString('base64')}`)

test('reconnects once, does not restart the task, and stops at completion', () => {
  const originals = [globalThis.EventSource, globalThis.setTimeout, globalThis.clearTimeout]
  const sources = []
  const timers = new Map()
  let nextTimer = 0
  class FakeEventSource {
    constructor(url) { this.url = url; this.closed = false; sources.push(this) }
    close() { this.closed = true }
  }
  globalThis.EventSource = FakeEventSource
  globalThis.setTimeout = (callback, delay) => { assert.equal(delay, 3000); const id = ++nextTimer; timers.set(id, callback); return id }
  globalThis.clearTimeout = (id) => timers.delete(id)
  try {
    let opens = 0, errors = 0, completions = 0
    const messages = []
    const connection = connectSSE('task/1', {
      onOpen: () => opens++, onError: () => errors++, onComplete: () => completions++,
      onMessage: (msg) => messages.push(msg.type),
    })
    assert.equal(sources[0].url, '/api/article/progress/task%2F1')
    sources[0].onopen()
    assert.equal(opens, 0)
    sources[0].onmessage({ data: '{"type":"SSE_READY"}', lastEventId: 'epoch:0' })
    assert.equal(opens, 1)
    sources[0].onmessage({ data: '{"type":"AGENT3_STREAMING","content":"A"}', lastEventId: 'epoch:1' })
    sources[0].onerror({})
    sources[0].onerror({})
    assert.equal(errors, 1)
    assert.equal(timers.size, 1)
    const retry = [...timers.values()][0]; timers.clear(); retry()
    assert.equal(sources[1].url, '/api/article/progress/task%2F1?lastEventId=epoch%3A1')
    sources[1].onopen()
    sources[1].onmessage({ data: '{"type":"SSE_READY"}', lastEventId: '' })
    sources[1].onmessage({ data: '{"type":"AGENT3_STREAMING","content":"B"}', lastEventId: 'epoch:2' })
    sources[1].onmessage({ data: '{"type":"SSE_REPLAY_DONE"}', lastEventId: 'epoch:2' })
    assert.equal(opens, 1)
    sources[1].onmessage({ data: '{"type":"ALL_COMPLETE"}' })
    assert.deepEqual(messages, ['AGENT3_STREAMING', 'AGENT3_STREAMING', 'ALL_COMPLETE'])
    assert.equal(completions, 1)
    assert.equal(sources[1].closed, true)
    sources[1].onerror({})
    assert.equal(timers.size, 0)
    closeSSE(connection)
  } finally {
    ;[globalThis.EventSource, globalThis.setTimeout, globalThis.clearTimeout] = originals
  }
})

test('closing during a disconnect cancels the pending retry', () => {
  const originals = [globalThis.EventSource, globalThis.setTimeout, globalThis.clearTimeout]
  let pending
  const sources = []
  class FakeEventSource { constructor() { sources.push(this) } close() {} }
  globalThis.EventSource = FakeEventSource
  globalThis.setTimeout = (callback) => { pending = callback; return 1 }
  globalThis.clearTimeout = () => { pending = undefined }
  try {
    const connection = connectSSE('task', { onMessage: () => {} })
    sources[0].onerror({})
    assert.equal(typeof pending, 'function')
    closeSSE(connection)
    assert.equal(pending, undefined)
  } finally {
    ;[globalThis.EventSource, globalThis.setTimeout, globalThis.clearTimeout] = originals
  }
})


test('reports a replay gap and does not forward protocol messages', () => {
  const originals = [globalThis.EventSource, globalThis.setTimeout, globalThis.clearTimeout]
  const sources = []
  class FakeEventSource { constructor() { sources.push(this) } close() {} }
  globalThis.EventSource = FakeEventSource
  try {
    let gaps = 0, recovered = 0, opens = 0
    const messages = []
    const connection = connectSSE('task', {
      onMessage: (msg) => messages.push(msg), onOpen: () => opens++,
      onReplayUnavailable: () => gaps++, onRecovered: () => recovered++,
    })
    sources[0].onmessage({ data: '{"type":"SSE_READY"}', lastEventId: 'epoch:0' })
    sources[0].onmessage({ data: '{"type":"SSE_RESET"}', lastEventId: 'epoch:0' })
    sources[0].onmessage({ data: '{"type":"SSE_REPLAY_DONE"}', lastEventId: 'epoch:0' })
    assert.equal(opens, 1)
    assert.equal(gaps, 1)
    assert.equal(recovered, 1)
    assert.deepEqual(messages, [])
    closeSSE(connection)
  } finally {
    ;[globalThis.EventSource, globalThis.setTimeout, globalThis.clearTimeout] = originals
  }
})
