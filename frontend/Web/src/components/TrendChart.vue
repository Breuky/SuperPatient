<template>
  <div class="chart-wrap">
    <div ref="chartRef" class="chart" v-show="hasData"></div>
    <div v-if="!hasData" class="empty">暂无趋势数据</div>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted, onBeforeUnmount } from 'vue'
import * as echarts from 'echarts/core'
import { LineChart } from 'echarts/charts'
import { GridComponent, TooltipComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

echarts.use([LineChart, GridComponent, TooltipComponent, CanvasRenderer])

const props = defineProps({
  indicator: { type: Object, default: null },
  points: { type: Array, default: () => [] }
})

const chartRef = ref(null)
let chart = null

const hasData = computed(() => props.points && props.points.length > 0)

/**
 * 每个点用自己的参考区间（本次报告印刷值），缺失时回落指标默认区间。
 * 同一指标不同医院区间不同，所以不能画一条固定的带。
 */
function refOf(point) {
  const ind = props.indicator || {}
  if (point?.refMin != null || point?.refMax != null) return [point.refMin, point.refMax]
  return [ind.normalMin ?? null, ind.normalMax ?? null]
}

function refLabel(point) {
  const [min, max] = refOf(point)
  if (min != null && max != null) return `${min} ~ ${max}`
  if (min != null) return `> ${min}`
  if (max != null) return `< ${max}`
  return '-'
}

function buildOption() {
  const points = props.points || []
  const dates = points.map(p => p.examDate || '')
  const values = points.map(p => p.value)
  const unit = props.indicator?.unit || ''
  const name = props.indicator?.name || '指标'

  // 参考带你用两个堆叠 series 实现，step 让区间在两次复查之间保持阶梯状
  const bandBase = points.map(p => refOf(p)[0])
  const bandSpan = points.map(p => {
    const [min, max] = refOf(p)
    return min != null && max != null ? Number((max - min).toFixed(4)) : null
  })
  const hasBand = bandBase.some((v, i) => v != null && bandSpan[i] != null)

  const series = []

  if (hasBand) {
    series.push({
      name: '__refBase',
      type: 'line',
      stack: 'refBand',
      step: 'end',
      data: bandBase,
      symbol: 'none',
      lineStyle: { opacity: 0 },
      areaStyle: { opacity: 0 },
      silent: true,
      z: 0,
      tooltip: { show: false }
    })
    series.push({
      name: '__refSpan',
      type: 'line',
      stack: 'refBand',
      step: 'end',
      data: bandSpan,
      symbol: 'none',
      lineStyle: { opacity: 0 },
      areaStyle: { color: 'rgba(7,193,96,0.12)' },
      silent: true,
      z: 0,
      tooltip: { show: false }
    })
  }

  series.push({
    name,
    type: 'line',
    data: values,
    smooth: true,
    symbol: 'circle',
    symbolSize: 8,
    z: 3,
    lineStyle: { color: '#07C160', width: 2 },
    itemStyle: {
      color(p) {
        const pt = points[p.dataIndex]
        if (pt?.isAbnormal === 1) return '#FA5151'
        if (pt?.isAbnormal === 2) return '#1890FF'
        return '#07C160'
      }
    },
    label: {
      show: true,
      position: 'top',
      color: '#333',
      fontSize: 11,
      fontWeight: 500,
      formatter(p) {
        const pt = points[p.dataIndex]
        const val = p.value
        if (pt?.isAbnormal === 1) return `{high|${val}↑}`
        if (pt?.isAbnormal === 2) return `{low|${val}↓}`
        return `{normal|${val}}`
      },
      rich: {
        normal: { color: '#07C160' },
        high: { color: '#FA5151' },
        low: { color: '#1890FF' }
      }
    }
  })

  return {
    grid: { top: 30, right: 20, bottom: 35, left: 60 },
    tooltip: {
      trigger: 'axis',
      renderMode: 'richText',
      formatter(list) {
        const idx = list?.[0]?.dataIndex ?? 0
        const pt = points[idx]
        if (!pt) return ''
        const flag = pt.isAbnormal === 1 ? ' ↑ 偏高' : pt.isAbnormal === 2 ? ' ↓ 偏低' : ''
        return [pt.examDate, name + ' ' + pt.value + ' ' + unit + flag, '参考区间 ' + refLabel(pt)].join('\n')
      }
    },
    xAxis: {
      type: 'category',
      data: dates,
      axisLine: { lineStyle: { color: '#e0e0e0' } },
      axisLabel: { color: '#999', fontSize: 10 },
      axisTick: { show: false }
    },
    yAxis: {
      type: 'value',
      name: unit,
      nameLocation: 'end',
      nameRotate: 0,
      nameGap: 12,
      nameTextStyle: { color: '#666', fontSize: 11, fontWeight: 500 },
      axisLabel: { color: '#999', fontSize: 10 },
      splitLine: { lineStyle: { color: '#f0f0f0' } }
    },
    series
  }
}

function initChart() {
  if (!chartRef.value || !hasData.value) return
  chart ??= echarts.init(chartRef.value)
  chart.resize()
  chart.setOption(buildOption(), { notMerge: true })
}

function handleResize() {
  chart?.resize()
}

onMounted(() => {
  initChart()
  window.addEventListener('resize', handleResize)
})

let unwatch = null
unwatch = watch(() => [props.points, props.indicator], () => {
  initChart()
}, { deep: true, flush: 'post' })

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  chart?.dispose()
  if (unwatch) unwatch()
})
</script>

<style scoped>
.chart-wrap {
  background: var(--bg-white);
  border-radius: var(--radius-md);
  padding: 8px;
  margin-bottom: 10px;
}
.chart { width: 100%; height: 280px; }
.empty {
  padding: 40px 0;
  text-align: center;
  color: var(--text-hint);
  font-size: var(--font-sm);
}
</style>
