export async function readInsight(stream, progress) {
  const reader = stream.pipeThrough(new TextDecoderStream()).getReader()
  let buffer = ''
  try {
    while (true) {
      const { value, done } = await reader.read()
      if (done) throw new Error('解读连接提前结束')
      buffer += value
      const parts = buffer.split(/\r?\n\r?\n/)
      buffer = parts.pop()
      for (const part of parts) {
        const type = /^event: (.+)$/m.exec(part)?.[1]
        const line = /^data: (.+)$/m.exec(part)?.[1]
        if (!line) continue
        const data = JSON.parse(line)
        if (type === 'progress') progress(data)
        if (type === 'error') throw new Error(data)
        if (type === 'result') return data
      }
    }
  } finally {
    await reader.cancel().catch(() => {})
  }
}
