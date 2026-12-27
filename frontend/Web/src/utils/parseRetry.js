function waitForRetry(ms, signal) {
  return new Promise((resolve, reject) => {
    const abort = () => {
      clearTimeout(timer)
      reject(signal.reason)
    }
    const timer = setTimeout(() => {
      signal.removeEventListener('abort', abort)
      resolve()
    }, ms)
    signal.addEventListener('abort', abort, { once: true })
  })
}

// 只重试被服务端明确限流的当前页，避免重复提交已识别图片或重放超时请求。
export async function parseWithRetry(request, signal, onWait, wait = waitForRetry) {
  signal.throwIfAborted()
  try {
    return await request(signal)
  } catch (error) {
    const seconds = error.retryAfter
    if (error.status !== 429 || !Number.isInteger(seconds) || seconds < 1 || seconds > 60) {
      throw error
    }
    signal.throwIfAborted()
    onWait(seconds)
    signal.throwIfAborted()
    await wait(seconds * 1000, signal)
    signal.throwIfAborted()
    return request(signal)
  }
}
