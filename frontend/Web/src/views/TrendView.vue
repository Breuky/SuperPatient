<template>
  <div>
    <PageHeader title="趋势分析" subtitle="同一指标的多次复查走势，参考区间按每次报告分段绘制" />

    <el-card v-loading="loading">
      <div class="filter-bar">
        <el-select
            v-model="selectedId"
            class="indicator-select"
            placeholder="选择指标"
            @change="loadTrend"
            :disabled="!trendable.length"
          >
            <el-option
              v-for="item in visibleTrendable" :key="item.indicatorId"
              :label="`${item.indicatorName} (${item.unit} · ${item.recordCount}次)`"
              :value="item.indicatorId"
            />
          </el-select>
          <el-select v-model="otherIds" multiple :multiple-limit="3" clearable
            class="indicator-select" placeholder="添加对比指标（最多三项）" @change="loadTrend">
            <el-option v-for="i in trendable.filter(i => i.indicatorId !== selectedId)"
              :key="i.indicatorId" :label="i.indicatorName" :value="i.indicatorId" />
          </el-select>
          <el-checkbox v-model="onlyFocused" @change="onFocusFilterChange">只看关注指标</el-checkbox>
          <span v-if="onlyFocused && !visibleTrendable.length" class="focus-empty">
            还没有关注的指标，去录入页点亮 ★
          </span>
      </div>

      <EmptyState
        v-if="!trendable.length && !loading"
        icon="trend"
        title="还没有可分析的指标"
        description="至少录一条带数值的检查记录，才能画出趋势"
      />

      <template v-if="trendData && selectedId">
        <div v-for="series in [trendData, ...others]" :key="series.indicator.id">
          <h3>{{ series.indicator.name }} · {{ series.indicator.unit }}</h3>
          <TrendChart :indicator="series.indicator" :points="series.points" />
        </div>
        <p v-if="others.length">各图按各自检查日期与单位绘制。下方明细为主指标。</p>
        <div class="chart-hint">
          绿色区域为该次检查适用的参考区间；不同医院/不同时期的区间可能不同，因此区间会呈阶梯变化。
        </div>

        <el-card v-if="trendData.points.length" header="历史数据" style="margin-top:16px" body-style="padding: 0">
          <el-table :data="trendData.points" stripe>
            <el-table-column prop="examDate" label="日期" width="140" align="center" />
            <el-table-column label="结果" min-width="180" align="center">
              <template #default="{ row }">
                <span :class="valueClass(row.isAbnormal)" style="font-size:15px;font-weight:500">
                  {{ row.value }} <small style="color:#999;font-weight:400;font-size:12px">{{ trendData.indicator.unit }}</small>
                </span>
                <el-tag v-if="row.isAbnormal === 1" type="danger" style="margin-left:8px">↑ 偏高</el-tag>
                <el-tag v-else-if="row.isAbnormal === 2" class="tag-low" style="margin-left:8px">↓ 偏低</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="参考区间" min-width="200" align="center">
              <template #default="{ row }">
                <span style="color:#909399">{{ rangeText(row) }}</span>
                <el-tag
                  v-if="row.refMin != null || row.refMax != null"
                  size="small"
                  type="info"
                  style="margin-left:6px"
                >{{ row.refSource === 'report' ? '本次报告' : row.refSource === 'default' ? '指标默认' : '参考规则' }}</el-tag>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </template>
    </el-card>
  </div>
</template>

<script setup>
import { ElCard, ElCheckbox, ElMessage, ElOption, ElSelect, ElTable, ElTableColumn, ElTag } from 'element-plus'
import { ref, computed, onMounted } from 'vue'
import { trendApi } from '@/api/trend'
import { focusApi } from '@/api/focus'
import TrendChart from '@/components/TrendChart.vue'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'

import { useRoute } from 'vue-router'
const route = useRoute()
const trendable = ref([])
const trendData = ref(null)
const selectedId = ref(null)
const otherIds = ref([])
const others = ref([])
let version = 0
const loading = ref(true)
const onlyFocused = ref(false)
const focusIds = ref(new Set())

const visibleTrendable = computed(() =>
  onlyFocused.value
    ? trendable.value.filter(t => focusIds.value.has(t.indicatorId))
    : trendable.value
)

function onFocusFilterChange() {
  const list = visibleTrendable.value
  if (!list.some(t => t.indicatorId === selectedId.value)) {
    selectedId.value = list.length ? list[0].indicatorId : null
    trendData.value = null
    if (selectedId.value) loadTrend()
  }
}

function rangeText(row) {
  const ind = trendData.value?.indicator || {}
  const hasRange = row.refMin != null || row.refMax != null
  const min = hasRange ? row.refMin : ind.normalMin
  const max = hasRange ? row.refMax : ind.normalMax
  if (min == null && max == null) return '-'
  return `${min ?? '-'} ~ ${max ?? '-'}`
}

function valueClass(isAbnormal) {
  if (isAbnormal === 1) return 'value-abnormal-high'
  if (isAbnormal === 2) return 'value-abnormal-low'
  return ''
}

async function loadTrend() {
  const current = ++version
  if (!selectedId.value) return
  otherIds.value = otherIds.value.filter(id => id !== selectedId.value)
  loading.value = true
  try {
    const results = await Promise.all([selectedId.value, ...otherIds.value].map(indicatorId => trendApi.get({ indicatorId })))
    if (version !== current) return
    trendData.value = results[0].data
    others.value = results.slice(1).map(r => r.data).filter(Boolean)
  } catch (e) {
    if (version === current) {
      trendData.value = null
      ElMessage.error(e.message)
    }
  } finally { if (version === current) loading.value = false }
}

onMounted(async () => {
  try {
    const focusRes = await focusApi.list()
    focusIds.value = new Set((focusRes.data || []).map(i => i.id))
  } catch (e) { console.error(e) }
  try {
    const res = await trendApi.getTrendable()
    trendable.value = res.data
    if (res.data.length) {
      selectedId.value = res.data.find(i => String(i.indicatorId) === route.query.indicator)?.indicatorId ?? res.data[0].indicatorId
      await loadTrend()
    }
  } catch (e) { console.error(e) }
  loading.value = false
})
</script>

<style scoped>
.filter-bar { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; margin-bottom: 16px; }
.indicator-select { width: 400px; }
.focus-empty { font-size: 12px; color: var(--text-hint); }
.chart-hint {
  color: var(--text-hint, #999);
  font-size: 12px;
  margin: -4px 0 12px 4px;
}
</style>
