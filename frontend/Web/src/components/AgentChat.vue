<template>
  <el-card class="agent-chat">
    <template #header>
      <div class="head">
        <div class="title-wrap">
          <span class="title">{{ title }}</span>
          <el-tag size="small" effect="plain" class="scope-tag">{{ scopeText }}</el-tag>
        </div>
        <div class="actions">
          <select v-if="sessions.length > 1" v-model="active" :disabled="asking" aria-label="切换会话" @change="selectChat">
            <option v-for="(session, index) in sessions" :key="session.id" :value="index">
              {{ session.items[0]?.text?.slice(0, 14) || '新对话' }}
            </option>
          </select>
          <el-button v-if="messages.length || sessions.length > 1" :disabled="asking" text size="small" @click="deleteChat">删除会话</el-button>
          <el-button text size="small" @click="openMemory">记忆</el-button>
          <el-button v-if="messages.length" text size="small" :disabled="asking" @click="resetChat">新对话</el-button>
        </div>
      </div>
    </template>

    <el-dialog v-model="memoryVisible" title="我记住的东西" width="460px">
      <p class="memory-hint">
        只记录你亲口说过的偏好与事实，用来调整回答的措辞，不作为检查数据。
      </p>
      <el-empty v-if="!memories.length" description="还没有记录" :image-size="70" />
      <div v-for="m in memories" :key="m.id" class="memory-item">
        <div class="memory-main">
          <el-tag size="small" effect="plain">{{ m.kind === 'preference' ? '偏好' : '事实' }}</el-tag>
          <span class="memory-key">{{ m.memoryKey }}</span>
          <span class="memory-value">{{ m.value }}</span>
        </div>
        <el-button text size="small" type="danger" @click="removeMemory(m.id)">删除</el-button>
      </div>
      <template #footer>
        <el-button size="small" :disabled="!memories.length" @click="clearMemory">全部清除</el-button>
        <el-button size="small" type="primary" @click="memoryVisible = false">关闭</el-button>
      </template>
    </el-dialog>

    <div ref="chatBox" class="chat">
      <div v-if="!messages.length" class="chat-empty">
        <p>{{ emptyHintText }}</p>
        <div class="chips">
          <el-tag v-for="q in suggestions" :key="q" class="chip" @click="ask(q)">{{ q }}</el-tag>
        </div>
      </div>

      <div v-for="(m, i) in messages" :key="i" class="msg" :class="m.role">
        <div v-if="m.role === 'user'" class="bubble user">{{ m.text }}</div>
        <div v-else class="bubble assistant">
          <el-alert
            v-if="m.data.degraded"
            type="warning" :closable="false" show-icon style="margin-bottom:10px"
            :title="(m.data.warnings && m.data.warnings[0]) || '模型不可用，已降级为规则摘要'"
          />

          <div v-if="m.data.offTopic" class="scope-block">
            <div class="scope-title">这个问题不在我的范围内</div>
            <p class="scope-note">{{ m.data.summary }}</p>
            <div class="scope-actions">
              <el-tag
                v-for="q in ((m.data.suggestions && m.data.suggestions.length) ? m.data.suggestions : suggestions)"
                :key="q" class="chip" @click="ask(q)"
              >{{ q }}</el-tag>
            </div>
          </div>

          <div v-else-if="m.data.outOfScope" class="scope-block">
            <div class="scope-title">这个问题我答不了</div>
            <p class="scope-note">
              {{ m.data.scopeNote || '它涉及病因、危害、严重程度或治疗选择，属于医学判断；我只能提供数据，不给结论。' }}
            </p>
            <div class="scope-actions">
              <el-tag
                v-for="q in scopeSuggestions(m)" :key="q"
                class="chip" @click="ask(q)"
              >{{ q }}</el-tag>
            </div>
          </div>

          <p v-if="!m.data.offTopic && !m.data.outOfScope" class="summary">{{ m.data.summary }}</p>

          <div v-if="m.data.outOfScope" class="data-head">
            {{ (m.data.highlights || []).length
                ? '与你问题相关的数据'
                : ((m.data.warnings && m.data.warnings[0]) || '这次记录里没有与它直接相关的指标') }}
          </div>

          <div v-for="(h, j) in (m.data.highlights || [])" :key="j" class="item">
            <span class="name">{{ h.indicator }}</span>
            <span class="text">{{ h.text }}</span>
            <span v-if="h.basis" class="basis" :title="h.basis">依据</span>
          </div>

          <div v-if="m.data.knowledge && (m.data.knowledge.hits || []).length" class="know">
            <div class="know-head">知识补充（带出处）</div>
            <div v-for="(k, i) in m.data.knowledge.hits" :key="i" class="know-item">
              <div class="know-text">{{ k.text }}</div>
              <div class="know-src">
                <span v-if="k.origin_level" class="know-level">{{ k.origin_level }} 级</span>
                {{ k.source_title }}<span v-if="k.locator"> · {{ k.locator }}</span>
              </div>
            </div>
          </div>

          <div v-if="m.data.triage && (m.data.triage.departments || []).length" class="triage">
            <div class="triage-head">建议就诊科室</div>
            <div v-for="(d, k) in m.data.triage.departments" :key="k" class="triage-item">
              <span class="dept">{{ d.name }}</span>
              <span class="why">{{ (d.reasons || []).join('；') }}</span>
            </div>
            <div v-if="(m.data.triage.based_on || []).length" class="triage-basis">
              依据：
              <template v-for="(b, k) in m.data.triage.based_on" :key="k">
                {{ b.name }}<span v-if="b.times > 1">（{{ b.times }} 次）</span><span v-if="k < m.data.triage.based_on.length - 1">、</span>
              </template>
            </div>
            <p class="triage-note">{{ m.data.triage.note }}</p>
          </div>

          <div v-if="m.data.hospitals && (m.data.hospitals.hospitals || []).length" class="triage">
            <div class="triage-head">白名单医院</div>
            <div v-for="(h, k) in m.data.hospitals.hospitals" :key="k" class="hospital-item">
              <div class="hrow">
                <span class="hname">{{ h.name }}</span>
                <el-tag size="small" effect="plain">{{ h.level }}</el-tag>
                <el-tag v-if="h.specialty_level" size="small" type="success" effect="plain">
                  {{ h.specialty_level }}
                </el-tag>
                <el-tag v-else-if="h.department_verified" size="small" type="info" effect="plain">
                  已核对 · 未标注重点专科
                </el-tag>
                <el-tag v-else size="small" type="info" effect="plain">科室资质未核对</el-tag>
              </div>
              <div class="hmeta">
                {{ h.department }}
                <span v-if="h.address"> · {{ h.address }}</span>
                <a v-if="h.booking_url" :href="h.booking_url" target="_blank" rel="noopener">官方预约入口</a>
              </div>
            </div>
            <p class="triage-note">{{ m.data.hospitals.note }}</p>
          </div>

          <div v-if="m.data.trace && m.data.trace.length" class="trace">
            <span class="trace-label">{{ m.data.turns }} 轮 · 工具 {{ m.data.trace.length }} 次</span>
            <el-tag v-for="(t, j) in m.data.trace" :key="j" size="small" class="tool">
              {{ t.tool }}{{ t.ok ? '' : '(失败)' }}
            </el-tag>
          </div>

          <div v-if="Object.keys(m.data.sources || {}).length" class="sources">
            <span>本次查阅</span>
            <router-link v-for="(date, id) in m.data.sources" :key="id" :to="'/records/' + id">
              {{ date?.slice(0, 10) }} · #{{ id }}
            </router-link>
          </div>
          <p v-if="m.data.disclaimer" class="disclaimer">{{ m.data.disclaimer }}</p>
        </div>
      </div>

      <div v-if="asking" class="msg assistant">
        <div class="bubble assistant thinking">
          <el-icon class="is-loading"><Loading /></el-icon>
          {{ progress }}…
        </div>
      </div>
    </div>

    <div class="ask-row">
      <el-input
        v-model="draft" type="textarea" :rows="2" resize="none" :disabled="asking"
        :placeholder="placeholderText"
        @keydown.enter.exact.prevent="send"
      />
      <el-button type="primary" :loading="asking" :disabled="!draft.trim()" @click="send">发送</el-button>
    </div>
  </el-card>
</template>

<script setup>
import { ElAlert, ElButton, ElCard, ElDialog, ElEmpty, ElIcon, ElInput, ElTag } from 'element-plus'
import { Loading } from '@element-plus/icons-vue'
import { computed, nextTick, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { useAuthStore } from '@/stores/auth'
import { insightApi } from '@/api/insight'
import { memoryApi } from '@/api/memory'

const props = defineProps({
  /** 有值 = 锁定这条记录；不传 = 全局助手，范围是当前用户全部记录 */
  recordId: { type: Number, default: null },
  title: { type: String, default: 'AI 解读' },
  emptyHint: { type: String, default: '' },
  placeholder: { type: String, default: '' }
})

const messages = ref([])
const draft = ref('')
const asking = ref(false)
const chatBox = ref(null)

const scopeText = computed(() => props.recordId ? '本次记录' : '全部记录')
const placeholderText = computed(() => props.placeholder || (props.recordId
  ? '例如：和上次比哪些项变差了？这次哪些项没查？（Enter 发送）'
  : '例如：我一共查过几次检查？哪项指标一直偏高？（Enter 发送）'))
const suggestions = computed(() => props.recordId
  // 数值和异常标记页面上已经有了，这里引导问「对比 / 来源 / 缺项」这类看不出来的
  ? ['和上次比哪些项变差了？', '这几项的参考区间为什么和上次不一样？', '这次哪些项没查？']
  : ['我一共查过几次检查？', '哪项指标有问题？', '我的血糖最近怎么样？'])
const emptyHintText = computed(() => props.emptyHint || (props.recordId
  ? '数值和异常标记页面上已经能看到。这里更适合问对比和来源，比如「和上次比哪些项变差了」。'
  : '可以问全部记录：一共查过几次、哪项一直偏高、某个指标这几年怎么变。'))

const auth = useAuthStore()
const progress = ref('')
let pending
let disposed = false
onBeforeUnmount(() => { disposed = true; pending?.abort() })
const chatKey = computed(() => 'sp-chat:' + auth.user?.id + ':' + (props.recordId ?? 'all'))
const active = ref(0)
const sessions = ref([])
function emptyChat() { return { id: Date.now().toString(36), items: [] } }
function persist() {
  if (!auth.user?.id || disposed) return
  try { sessionStorage.setItem(chatKey.value, JSON.stringify({ sessions: sessions.value, active: active.value })) }
  catch { /* 存储不可用时仍可在本页继续会话 */ }
}
function selectChat() {
  messages.value = sessions.value[active.value].items
  draft.value = ''
  persist()
  scrollToEnd()
}
watch(chatKey, key => {
  if (!auth.user?.id) return
  let state
  try { state = JSON.parse(sessionStorage.getItem(key)) } catch { /* 新会话 */ }
  sessions.value = state?.sessions?.length ? state.sessions : [emptyChat()]
  active.value = sessions.value[state?.active] ? state.active : 0
  selectChat()
}, { immediate: true })
onMounted(scrollToEnd)

/** 把一条解读压成纯文本，作为下一轮的上下文 */
function flatten(data) {
  const parts = [data.summary || '']
  for (const h of data.highlights || []) parts.push((h.indicator || '') + ' ' + (h.text || ''))
  return parts.join('\n')
}

function historyPayload() {
  return messages.value.map(m => ({
    role: m.role,
    content: m.role === 'user' ? m.text : flatten(m.data)
  }))
}

/** 越界时给「能做什么」的可点选项 */
function scopeSuggestions(m) {
  const ind = (m.data.highlights || [])[0] && m.data.highlights[0].indicator
  const list = []
  if (ind) list.push(ind + '最近几次怎么样？')
  list.push('这次有哪几项超出参考区间？')
  if (ind) list.push(ind + '的参考区间是多少？')
  return list
}

async function ask(q) {
  draft.value = q
  await send()
}

async function send() {
  const question = draft.value.trim()
  if (!question || asking.value) return

  const history = historyPayload()
  messages.value.push({ role: 'user', text: question })
  draft.value = ''
  asking.value = true
  persist()
  scrollToEnd()

  try {
    progress.value = '正在连接'
    pending = new AbortController()
    const timer = setTimeout(() => pending.abort(), 90000)
    try {
      const data = await insightApi.stream(props.recordId, question, history, text => {
        progress.value = text
      }, pending.signal)
      messages.value.push({ role: 'assistant', data })
    } finally { clearTimeout(timer) }
  } catch (e) {
    if (disposed) return
    messages.value.push({
      role: 'assistant',
      data: {
        summary: '这次请求失败了：' + e.message,
        highlights: [], warnings: [e.message], degraded: true, disclaimer: ''
      }
    })
  } finally {
    asking.value = false
    if (!disposed) persist()
    scrollToEnd()
  }
}

// ---------- 长期记忆 ----------
const memoryVisible = ref(false)
const memories = ref([])

async function openMemory() {
  memoryVisible.value = true
  try {
    const res = await memoryApi.list()
    memories.value = res.data || res || []
  } catch (e) {
    memories.value = []
  }
}

async function removeMemory(id) {
  await memoryApi.remove(id)
  await openMemory()
}

async function clearMemory() {
  await memoryApi.clear()
  memories.value = []
}

function resetChat() {
  sessions.value.unshift(emptyChat())
  active.value = 0
  selectChat()
}

function deleteChat() {
  if (!window.confirm('删除当前会话？此操作无法撤销。')) return
  sessions.value.splice(active.value, 1)
  if (!sessions.value.length) sessions.value.push(emptyChat())
  active.value = 0
  selectChat()
}

function scrollToEnd() {
  nextTick(() => {
    if (chatBox.value) chatBox.value.scrollTop = chatBox.value.scrollHeight
  })
}

defineExpose({ resetChat })
</script>

<style scoped>
.sources { display: flex; flex-wrap: wrap; gap: 10px; font-size: 12px; margin-top: 12px; }
.sources a { color: var(--green-dark); }
.actions select { max-width: 150px; padding: 5px; border-radius: 6px; border: 1px solid var(--border); }
.head, .actions { flex-wrap: wrap; gap: 8px; }
.head { display: flex; align-items: center; justify-content: space-between; }
.title-wrap { display: flex; align-items: center; gap: 8px; }
.title { font-weight: 600; }
.scope-tag { color: var(--text-hint); }
.actions { display: flex; align-items: center; gap: 10px; }
.hint { font-size: var(--font-xs); font-weight: 400; color: var(--text-hint); }

.chat { max-height: 460px; overflow-y: auto; padding-right: 4px; }
.chat-empty { padding: 8px 0 4px; color: var(--text-hint); font-size: var(--font-sm); }
.chips { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 12px; }
.chip { cursor: pointer; }
.chip:hover { color: var(--green-dark); border-color: var(--green); }

.msg { display: flex; margin-bottom: 12px; }
.msg.user { justify-content: flex-end; }
.bubble { border-radius: var(--radius-md); padding: 10px 14px; }
.bubble.user {
  max-width: 86%;
  background: var(--green-light);
  color: var(--text-primary);
  font-size: var(--font-sm);
  line-height: 1.6;
}
.bubble.assistant { width: 100%; background: var(--bg-white); border: 1px solid var(--border); }
.bubble.thinking { display: flex; align-items: center; gap: 8px; color: var(--text-hint); font-size: var(--font-sm); }

.summary { font-size: var(--font-sm); line-height: 1.7; color: var(--text-primary); }
.item { display: flex; align-items: baseline; gap: 8px; padding: 6px 0; border-top: 1px solid var(--border-light); }
.name { font-weight: 600; white-space: nowrap; font-size: var(--font-sm); }
.text { color: var(--text-secondary); font-size: var(--font-sm); }
.basis { font-size: var(--font-xs); color: var(--text-hint); border-bottom: 1px dashed var(--border-strong); cursor: help; }

.scope-block {
  padding: 12px 14px;
  border-radius: var(--radius-md);
  background: var(--bg-hover, #f7f8fa);
  border-left: 3px solid var(--border-strong, #c8c9cc);
}
.scope-title { font-size: var(--font-sm); font-weight: 600; color: var(--text-primary); }
.scope-note { margin-top: 4px; font-size: var(--font-sm); line-height: 1.65; color: var(--text-secondary); }
.scope-actions { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 10px; }
.data-head { margin: 12px 0 2px; font-size: var(--font-xs); color: var(--text-hint); }

.know { margin-top: 10px; padding: 10px 12px; background: var(--bg-primary); border-radius: var(--radius-sm); }
.know-head { font-size: var(--font-xs); color: var(--text-hint); margin-bottom: 6px; }
.know-item { padding: 4px 0; border-top: 0.5px dashed var(--border-light); }
.know-item:first-of-type { border-top: none; }
.know-text { font-size: var(--font-xs); color: var(--text-secondary); line-height: 1.5; }
.know-level { display:inline-block; padding:0 4px; margin-right:4px; border-radius:3px; background: var(--bg-hover, #eee); color: var(--text-secondary); }
.know-src { font-size: 11px; color: var(--text-hint); margin-top: 2px; }
.memory-hint { font-size: var(--font-xs); color: var(--text-hint); margin: 0 0 10px; }
.memory-item { display:flex; align-items:center; justify-content:space-between; gap:8px; padding:6px 0; border-top:0.5px dashed var(--border-light); }
.memory-item:first-of-type { border-top:none; }
.memory-main { display:flex; align-items:center; gap:6px; flex-wrap:wrap; }
.memory-key { font-size: var(--font-xs); color: var(--text-secondary); }
.memory-value { font-size: var(--font-sm); color: var(--text-primary); }
.triage { margin-top: 10px; padding: 10px 12px; background: var(--bg-primary); border-radius: var(--radius-sm); }
.triage-head { font-size: var(--font-xs); color: var(--text-hint); margin-bottom: 6px; }
.triage-item { display: flex; gap: 8px; align-items: baseline; padding: 3px 0; }
.triage-item .dept { font-weight: 600; color: var(--text-primary); font-size: var(--font-sm); }
.triage-item .why { font-size: var(--font-xs); color: var(--text-secondary); }
.triage-basis { font-size: var(--font-xs); color: var(--text-hint); margin-top: 6px; }
.hospital-item { padding: 6px 0; border-top: 0.5px dashed var(--border-light); }
.hospital-item:first-of-type { border-top: none; }
.hrow { display: flex; align-items: center; gap: 6px; flex-wrap: wrap; }
.hname { font-weight: 600; font-size: var(--font-sm); color: var(--text-primary); }
.hmeta { font-size: var(--font-xs); color: var(--text-hint); margin-top: 2px; }
.hmeta a { color: var(--green-dark, #0a8f4c); text-decoration: underline; margin-left: 6px; }
.triage-note { font-size: var(--font-xs); color: var(--text-hint); margin: 4px 0 0; }
.trace { display: flex; flex-wrap: wrap; align-items: center; gap: 6px; margin-top: 10px; }
.trace-label { font-size: var(--font-xs); color: var(--text-hint); margin-right: 4px; }
.tool { font-family: ui-monospace, monospace; }
.disclaimer { margin-top: 10px; font-size: var(--font-xs); color: var(--text-hint); }

.ask-row { display: flex; align-items: flex-end; gap: 10px; margin-top: 14px; }
.ask-row .el-textarea { flex: 1; }
</style>