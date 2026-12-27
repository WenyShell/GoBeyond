import assert from 'node:assert/strict'
import test from 'node:test'
import { readChatStream, sendChatWithStream } from '../src/utils/chatStream.js'

const encoder = new TextEncoder()

function streamOf(text, chunkSize = 1) {
  const bytes = encoder.encode(text)
  return new ReadableStream({
    start(controller) {
      for (let i = 0; i < bytes.length; i += chunkSize) controller.enqueue(bytes.slice(i, i + chunkSize))
      controller.close()
    }
  })
}

function response(body) {
  return new Response(body, { headers: { 'Content-Type': 'text/event-stream; charset=UTF-8' } })
}

test('decodes split UTF-8, multiline data, mixed SSE boundaries and a terminal result', async () => {
  const events = ': keepalive\r\n\r\nevent: status\rdata: {"label":"查线路"}\r\r' +
    'event: delta\r\ndata: {"delta":\r\ndata: "**川西**🌄"}\r\n\r\n' +
    'data: {"type":"delta","text":"行程"}\n\nevent: done\r\n' +
    'data: {"code":200,"data":{"sessionId":"s1","toolSteps":["查线路"],"cards":[],"followUps":["看报价"]}}\r\n\r\n'
  for (const chunkSize of [1, 2, 3, 17, 64, 4096]) {
    const seen = []
    const result = await readChatStream(streamOf(events, chunkSize), {
      onStatus: step => seen.push(step.label),
      onDelta: delta => seen.push(delta)
    })
    assert.deepEqual(seen, ['查线路', '**川西**🌄', '行程'])
    assert.deepEqual(result, { sessionId: 's1', toolSteps: ['查线路'], cards: [], followUps: ['看报价'] })
  }
})

test('requires a complete done event and falls back once after discarding partial output', async () => {
  const seen = []
  const payload = { sessionId: 'session-1', message: '看川西' }
  const signal = new AbortController().signal
  const actual = await sendChatWithStream(payload, {
    signal,
    onDelta: delta => seen.push(delta),
    onFallback: () => { seen.length = 0 }
  }, {
    url: '/api/ai/chat/stream',
    token: 'test-token',
    fetchStream: async (url, options) => {
      assert.equal(url, '/api/ai/chat/stream')
      assert.equal(options.method, 'POST')
      assert.equal(options.headers.Authorization, 'Bearer test-token')
      assert.deepEqual(JSON.parse(options.body), payload)
      return response(streamOf('event: delta\ndata: 部分\n\nevent: done\ndata: {}\n'))
    },
    chat: async (input, config) => {
      assert.deepEqual(seen, [])
      assert.deepEqual(input, payload)
      assert.equal(config.signal, signal)
      seen.push('fallback')
      return { reply: '完整回复' }
    }
  })
  assert.deepEqual(seen, ['fallback'])
  assert.deepEqual(actual, { reply: '完整回复' })
})

test('falls back for the legacy anonymous 401, wrong content type and network failures', async () => {
  for (const fetchStream of [
    async () => new Response('unauthorized', { status: 401 }),
    async () => new Response('<html>proxy error</html>'),
    async () => { throw new TypeError('network failed') }
  ]) {
    const actual = await sendChatWithStream({}, {}, {
      url: '/api/ai/chat/stream', fetchStream, chat: async () => 'legacy'
    })
    assert.equal(actual, 'legacy')
  }
})

test('propagates authenticated 401, SSE application errors and cancellation without a duplicate request', async () => {
  for (const [fetchStream, token, expected] of [
    [async () => new Response(null, { status: 401 }), 'token', { code: 401 }],
    [async () => Response.json({ code: 401, message: '登录失效' }), 'token', { code: 401 }],
    [async () => response(streamOf('event: error\ndata: {"code":401,"message":"请登录"}\n\n')), null, { code: 401 }],
    [async () => response(streamOf('event: error\ndata: {"message":"模型不可用"}\n\n')), null, /模型不可用/]
  ]) {
    await assert.rejects(sendChatWithStream({}, {}, {
      url: '/api/ai/chat/stream', fetchStream, token, chat: () => assert.fail('unexpected retry')
    }), expected)
  }

  const controller = new AbortController()
  await assert.rejects(sendChatWithStream({}, {
    signal: controller.signal,
    onDelta: () => controller.abort()
  }, {
    url: '/api/ai/chat/stream',
    fetchStream: async () => response(streamOf('event: delta\ndata: 结束\n\n')),
    chat: () => assert.fail('unexpected retry')
  }), { name: 'AbortError' })
})
