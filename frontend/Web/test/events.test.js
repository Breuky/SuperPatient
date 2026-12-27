import test from 'node:test'
import assert from 'node:assert/strict'
import { readInsight } from '../src/utils/events.js'

function split(text) {
  return new ReadableStream({ start(controller) {
    for (const byte of new TextEncoder().encode(text)) controller.enqueue(Uint8Array.of(byte))
    controller.close()
  } })
}

test('跨字节中文和多条 SSE 消息', async () => {
  const steps = []
  const result = await readInsight(split('event: progress\ndata: "查询"\n\nevent: result\ndata: {"summary":"完成"}\n\n'), s => steps.push(s))
  assert.deepEqual(steps, ['查询'])
  assert.equal(result.summary, '完成')
})

test('中断和服务错误不会产生空回答', async () => {
  await assert.rejects(readInsight(split('')), /提前结束/)
  await assert.rejects(readInsight(split('event: error\ndata: "失败"\n\n')), /失败/)
})
