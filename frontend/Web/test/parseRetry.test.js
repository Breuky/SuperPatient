import test from 'node:test'
import assert from 'node:assert/strict'
import { parseWithRetry } from '../src/utils/parseRetry.js'

const limited = (retryAfter = 60) => Object.assign(new Error('限流'), { status: 429, retryAfter })

test('六页中只重试触发短期限流的第四页', async () => {
  const { signal } = new AbortController()
  const calls = []
  const results = []
  for (let page = 1; page <= 6; page++) {
    results.push(await parseWithRetry(s => {
      assert.equal(s, signal)
      calls.push(page)
      if (calls.length === 4) throw limited(12)
      return page
    }, signal, seconds => calls.push('等待' + seconds), ms => assert.equal(ms, 12000)))
  }
  assert.deepEqual(calls, [1, 2, 3, 4, '等待12', 4, 5, 6])
  assert.deepEqual(results, [1, 2, 3, 4, 5, 6])
})

test('重复限流仅重试一次，长等待、无效等待和网络错误直接返回', async () => {
  const { signal } = new AbortController()
  for (const error of [limited(), limited(61), limited(NaN), limited(0), new Error('超时')]) {
    let count = 0
    await assert.rejects(parseWithRetry(async () => {
      count++
      throw error
    }, signal, () => {}, () => {}), error)
    assert.equal(count, error.retryAfter === 60 ? 2 : 1)
  }
})

test('离开页面时取消等待，不再发送图片', async () => {
  const controller = new AbortController()
  let calls = 0
  const pending = parseWithRetry(() => {
    calls++
    throw limited()
  }, controller.signal, () => queueMicrotask(() => controller.abort()))
  await assert.rejects(pending, { name: 'AbortError' })
  await assert.rejects(parseWithRetry(() => calls++, controller.signal, () => {}), { name: 'AbortError' })
  assert.equal(calls, 1)
})
