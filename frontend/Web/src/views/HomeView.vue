<template>
  <div>
    <PageHeader title="我的记录" :subtitle="subtitle">
      <template #actions>
        <el-button type="primary" @click="$router.push('/records/new')">添加检查记录</el-button>
      </template>
    </PageHeader>

    <el-row :gutter="16" class="stats">
      <el-col :xs="12" :sm="12" :md="6">
        <StatCard label="检查记录" :value="total" unit="次" hint="按当前筛选统计" />
      </el-col>
      <el-col :xs="12" :sm="12" :md="6">
        <StatCard label="覆盖指标" :value="indicatorCount" unit="项" hint="有数值记录的指标" />
      </el-col>
      <el-col :xs="12" :sm="12" :md="6">
        <StatCard label="关注指标" :value="focusCount" unit="项" hint="录入页默认展开" />
      </el-col>
      <el-col :xs="12" :sm="12" :md="6">
        <StatCard
          label="最近一次异常"
          :value="latestAbnormal"
          unit="项"
          :hint="latest ? latest.examDate?.slice(0, 10) + ' · ' + latest.categoryName : '还没有记录'"
          :tone="latestAbnormal > 0 ? 'red' : 'green'"
        />
      </el-col>
    </el-row>

    <el-card v-if="recentPair.length === 2 || favorites.length" class="recent-card">
      <div v-if="recentPair.length === 2" class="recent-head">
        <strong>{{ latest?.categoryName }} · 近两次变化</strong>
        <el-button text type="primary" @click="compare(recentPair)">查看完整对比</el-button>
      </div>
      <div class="changes" v-if="changes.length">
        <div v-for="r in changes" :key="r.id">
          <span>{{ r.name }}</span><strong>{{ r.before }} → {{ r.after }}</strong>
          <small>变化量 {{ r.label }}</small>
        </div>
      </div>
      <p v-else-if="recentPair.length === 2" class="ok">没有可直接比较的数值变化</p>
      <div v-if="favorites.length" class="favorites">
        <span>我的关注</span>
        <router-link v-for="i in favorites" :key="i.id" :to="{ path: '/trends', query: { indicator: i.id } }">{{ i.name }}</router-link>
      </div>
    </el-card>

    <el-card v-if="followUps.length" class="fu-card">
      <template #header>
        <div class="fu-header">
          <span>随访提醒 {{ followUps.length }} 项</span>
          <span class="fu-hint">按你自己的历史复查间隔推算，不构成医疗建议</span>
        </div>
      </template>

      <div v-for="f in followUps" :key="f.id" class="fu-row">
        <div class="fu-main">
          <span class="fu-name">{{ f.indicatorName }}</span>
          <el-tag v-if="f.priority === 1" type="danger" size="small">连续异常</el-tag>
          <el-tag v-if="f.overdueDays > 0" type="warning" size="small" effect="plain">
            已超 {{ f.overdueDays }} 天
          </el-tag>
          <el-tag v-else type="info" size="small" effect="plain">还有 {{ -f.overdueDays }} 天</el-tag>
          <span class="fu-reason" :title="f.reason">{{ f.note || f.reason }}</span>
        </div>
        <div class="fu-side">
          <span class="fu-date">上次 {{ f.lastExamDate }} · 建议 {{ f.dueDate }}</span>
          <el-button link size="small" @click="dismissFollowUp(f)">忽略</el-button>
        </div>
      </div>
    </el-card>

    <el-dialog v-model="comparisonOpen" title="检查记录对比" width="min(840px, 94vw)">
      <p>{{ comparisonTitle }}</p>
      <el-table :data="comparison" stripe>
        <el-table-column prop="name" label="指标" min-width="130" fixed />
        <el-table-column prop="before" label="较早一次" min-width="130" />
        <el-table-column prop="after" label="较晚一次" min-width="130" />
        <el-table-column prop="label" label="变化量" min-width="104" />
      </el-table>
    </el-dialog>
    <el-card>
      <div class="filter-bar">
        <el-button type="primary" plain :disabled="selected.length !== 2" :loading="comparing" @click="compare(selected)">
          对比记录（{{ selected.length }}/2）
        </el-button>
        <el-button v-if="selected.length" text @click="selected = []">清空选择</el-button>
        <el-select v-model="categoryId" clearable placeholder="全部分类" @change="filterChanged" class="filter-item">
          <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
        </el-select>
        <el-date-picker
          v-model="startDate" type="date" value-format="YYYY-MM-DD"
          placeholder="开始日期" @change="filterChanged" class="filter-item"
        />
        <el-date-picker
          v-model="endDate" type="date" value-format="YYYY-MM-DD"
          placeholder="结束日期" @change="filterChanged" class="filter-item"
        />
        <el-button text @click="resetFilter" v-if="hasFilter">清空筛选</el-button>
      </div>

      <el-table
        v-if="records.length || loading"
        v-loading="loading"
        :data="records"
        stripe
        @row-click="goRecord"
      >
        <el-table-column width="56" fixed>
          <template #default="{ row }">
            <span @click.stop>
              <el-checkbox v-model="selected" :value="row.id" :aria-label="'选择记录 ' + row.id"
                :disabled="selected.length === 2 && !selected.includes(row.id)" />
            </span>
          </template>
        </el-table-column>
        <el-table-column label="日期" width="196">
          <template #default="{ row }">
            <span class="num nowrap">{{ fmtDate(row.examDate) }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="categoryName" label="类型" width="110" />
        <el-table-column prop="hospital" label="医院" min-width="160">
          <template #default="{ row }">{{ row.hospital || '—' }}</template>
        </el-table-column>
        <el-table-column label="指标数" width="90" align="right">
          <template #default="{ row }">{{ row.totalIndicators ?? '—' }}</template>
        </el-table-column>
        <el-table-column label="异常" width="110">
          <template #default="{ row }">
            <el-tag v-if="row.abnormalCount" type="danger" size="small">{{ row.abnormalCount }} 项</el-tag>
            <span v-else class="ok">未标记异常</span>
          </template>
        </el-table-column>
      </el-table>

      <EmptyState
        v-if="!loading && !records.length"
        icon="file"
        :title="hasFilter ? '这个筛选下没有记录' : '还没有检查记录'"
        :description="hasFilter ? '换个分类或日期范围试试' : '录一条过去做过的检查，趋势就有起点了'"
      >
        <el-button v-if="!hasFilter" type="primary" @click="$router.push('/records/new')">添加第一条记录</el-button>
      </EmptyState>

      <div class="pagination-wrap" v-if="total > pageSize">
        <el-pagination
          v-model:current-page="page"
          :page-size="pageSize"
          :total="total"
          layout="total, prev, pager, next"
          @current-change="fetchRecords"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup>
import { ElButton, ElCard, ElCheckbox, ElCol, ElDatePicker, ElDialog, ElMessage, ElOption, ElPagination, ElRow, ElSelect, ElTable, ElTableColumn, ElTag } from 'element-plus'
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { recordApi } from '@/api/record'
import { categoryApi } from '@/api/category'
import { trendApi } from '@/api/trend'
import { focusApi } from '@/api/focus'
import { followUpApi } from '@/api/followUp'
import PageHeader from '@/components/PageHeader.vue'
import StatCard from '@/components/StatCard.vue'
import EmptyState from '@/components/EmptyState.vue'

import { compareRecords } from '@/utils/records'
const selected = ref([])
const comparing = ref(false)
const comparisonOpen = ref(false)
const comparison = ref([])
const comparisonTitle = ref('')
async function compare(ids) {
  comparing.value = true
  try {
    const pair = await Promise.all(ids.map(id => recordApi.detail(id)))
    const [a, b] = pair.map(r => r.data).sort((a, b) => a.examDate.localeCompare(b.examDate) || a.id - b.id)
    comparisonTitle.value = [a, b].map(r => fmtDate(r.examDate) + ' · ' + r.categoryName).join(' → ')
    comparison.value = compareRecords(a, b)
    comparisonOpen.value = true
  } catch (e) { ElMessage.error(e.message) }
  finally { comparing.value = false }
}

const router = useRouter()
const records = ref([])
const categories = ref([])
const loading = ref(true)
const categoryId = ref(null)
const startDate = ref('')
const endDate = ref('')
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)
const indicatorCount = ref('-')
const focusCount = ref('-')
const followUps = ref([])

const hasFilter = computed(() => !!(categoryId.value || startDate.value || endDate.value))
const latest = ref(null)
const favorites = ref([])
const recentPair = ref([])
const changes = ref([])
let generation = 0
async function recentChanges(rows, version) {
  changes.value = []
  recentPair.value = []
  if (!rows.length) return
  const pair = rows.filter(r => r.categoryId === rows[0].categoryId).slice(0, 2)
  if (pair.length < 2) return
  try {
    const [b, a] = await Promise.all(pair.map(r => recordApi.detail(r.id)))
    if (version !== generation) return
    changes.value = compareRecords(a.data, b.data).filter(r => r.delta != null && r.delta !== 0).slice(0, 4)
    recentPair.value = pair.map(r => r.id)
  } catch { /* 记录列表仍可单独使用 */ }
}
function filterChanged() {
  page.value = 1
  fetchRecords()
}
const latestAbnormal = computed(() => latest.value?.abnormalCount ?? 0)
const subtitle = computed(() => {
  if (!latest.value) return '还没有记录'
  return '共 ' + total.value + ' 条 · 最近一次 ' + latest.value.examDate?.slice(0, 10)
})

async function fetchRecords() {
  const version = ++generation
  loading.value = true
  try {
    const res = await recordApi.list({
      categoryId: categoryId.value || undefined,
      startDate: startDate.value || undefined,
      endDate: endDate.value || undefined,
      page: page.value,
      pageSize: pageSize.value
    })
    if (version !== generation) return
    if (page.value === 1) {
      latest.value = res.data.rows[0] || null
      recentChanges(res.data.rows, version)
    }
    records.value = res.data.rows
    total.value = res.data.total
  } catch (e) { console.error(e) }
  loading.value = false
}

function resetFilter() {
  categoryId.value = null
  startDate.value = ''
  endDate.value = ''
  page.value = 1
  fetchRecords()
}

function fmtDate(v) {
  if (!v) return '—'
  return v.replace('T', ' ').slice(0, 16)
}

function goRecord(row) { router.push('/records/' + row.id) }

async function loadSummary() {
  try {
    const [t, f, fu] = await Promise.allSettled([
      trendApi.getTrendable(), focusApi.list(), followUpApi.list()
    ])
    if (t.status === 'fulfilled') indicatorCount.value = t.value.data.length
    if (f.status === 'fulfilled') {
      focusCount.value = f.value.data.length
      const available = new Set((t.value?.data || []).map(i => i.indicatorId))
      favorites.value = f.value.data.filter(i => available.has(i.id))
    }
    if (fu.status === 'fulfilled') followUps.value = fu.value.data || []
    else ElMessage.warning('随访提醒暂时无法加载')
  } catch (e) { console.error(e) }
}

async function dismissFollowUp(item) {
  try {
    await followUpApi.updateStatus(item.id, 'dismissed')
    followUps.value = followUps.value.filter(x => x.id !== item.id)
    ElMessage.success('已忽略，下次检查后仍会重新计算')
  } catch (e) { ElMessage.error(e.message || '操作失败') }
}

onMounted(async () => {
  try {
    const catRes = await categoryApi.list()
    categories.value = catRes.data
  } catch (e) { console.error(e) }
  fetchRecords()
  loadSummary()
})
</script>

<style scoped>
.recent-head, .favorites { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 8px; }
.favorites { justify-content: flex-start; font-size: 13px; }
.favorites a { color: var(--green-dark); background: var(--green-light); padding: 5px 10px; border-radius: 8px; }
.changes { display: grid; grid-template-columns: repeat(auto-fit, minmax(185px, 1fr)); gap: 12px; margin: 10px 0; }
.changes > div { display: grid; gap: 4px; padding: 12px; background: var(--bg-subtle); border-radius: 10px; font-size: 13px; }
.changes small { color: var(--text-hint); }
.stats { margin-bottom: 4px; }
.stats :deep(.el-col) { margin-bottom: 16px; }

.filter-bar {
  display: flex;
  flex-wrap: wrap;
  gap: 10px;
  align-items: center;
  margin-bottom: 14px;
}
.filter-item { width: 180px; }

.ok { color: var(--text-hint); font-size: var(--font-sm); }

.fu-card { border-left: 3px solid var(--orange); }
.fu-header { display: flex; align-items: baseline; gap: 10px; }
.fu-hint { font-size: var(--font-xs); font-weight: 400; color: var(--text-hint); }
.fu-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 8px 0;
  border-top: 1px solid var(--border-light);
}
.fu-row:first-of-type { border-top: none; }
.fu-main { display: flex; align-items: center; gap: 8px; min-width: 0; }
.fu-name { font-weight: 600; white-space: nowrap; }
.fu-reason { font-size: var(--font-xs); color: var(--text-hint); }
.fu-side { display: flex; align-items: center; gap: 10px; flex: none; }
.fu-date { font-size: var(--font-xs); color: var(--text-hint); }
.nowrap { white-space: nowrap; }
.pagination-wrap { display: flex; justify-content: center; margin-top: 18px; }

:deep(.el-table__row) { cursor: pointer; }
</style>
