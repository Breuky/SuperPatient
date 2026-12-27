import api from './index'
import { readInsight } from '@/utils/events'

export const insightApi = {
  /** mode: simple（证据包单次生成）| agent（模型自己调工具取数） */
  report(recordId, mode = 'agent', question = '', history = []) {
    return api.post('/insights/report', { recordId, mode, question, history }, { timeout: 90000 })
  },
  async stream(recordId, question, history, progress, signal) {
    const response = await fetch('/api/insights/report/stream', {
      method: 'POST', signal,
      headers: { 'Content-Type': 'application/json', token: localStorage.getItem('token') || '' },
      body: JSON.stringify({ recordId, question, history, mode: 'agent' })
    })
    if (response.status === 401) {
      localStorage.removeItem('token')
      localStorage.removeItem('user')
      window.location.assign('/login')
      throw new Error('请重新登录')
    }
    if (!response.headers.get('content-type')?.includes('text/event-stream')) {
      const error = await response.json().catch(() => ({}))
      throw new Error(error.msg || '无法建立解读连接')
    }
    return readInsight(response.body, progress)
  },
  /** 最近的调用留痕，用于观察 Agent 行为 */
  logs(limit = 50) {
    return api.get('/insights/logs', { params: { limit } })
  },
  /** 按题型的聚合统计：哪类问题最多、最贵、最容易降级 */
  stats() {
    return api.get('/insights/stats')
  }
}
