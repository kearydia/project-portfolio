<script setup>
import { nextTick, onMounted, onBeforeUnmount, ref, watch } from 'vue'
import { init, use } from 'echarts/core'
import { BarChart } from 'echarts/charts'
import { GridComponent, TooltipComponent, AriaComponent } from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

use([BarChart, GridComponent, TooltipComponent, AriaComponent, CanvasRenderer])
const props = defineProps({ points: { type: Array, required: true } })
const host = ref()
let chart, resize
async function draw() {
  await nextTick()
  if (!host.value) return
  chart ??= init(host.value)
  const colors = getComputedStyle(host.value)
  const accent = colors.getPropertyValue('--workspace-accent').trim() || '#245842'
  const muted = colors.getPropertyValue('--ink-2').trim() || '#555950'
  const rule = colors.getPropertyValue('--line').trim() || '#e5e2d8'
  chart.setOption({
    aria: { enabled: true },
    color: [accent],
    tooltip: { trigger: 'axis', valueFormatter: value => Number(value).toLocaleString('zh-CN', {
      minimumFractionDigits: 2, maximumFractionDigits: 2 }) + ' 元' },
    grid: { left: 6, right: 10, top: 14, bottom: 8, outerBoundsMode: 'same' },
    xAxis: {
      type: 'category', data: props.points.map(point => point.month),
      axisLine: { lineStyle: { color: rule } }, axisTick: { show: false },
      axisLabel: { color: muted, hideOverlap: true }
    },
    yAxis: {
      type: 'value', position: 'right', splitNumber: 4, min: 0,
      splitLine: { lineStyle: { color: rule } },
      axisLabel: { color: muted, formatter: value => value >= 10000 ? value / 10000 + ' 万' : value }
    },
    series: [{
      type: 'bar', name: '有效销售额', data: props.points.map(point => Number(point.amount)),
      barMaxWidth: 46, itemStyle: { borderRadius: [3, 3, 0, 0] }
    }]
  })
}
watch(() => props.points, draw)
onMounted(() => { draw(); resize = new ResizeObserver(() => chart?.resize()); resize.observe(host.value) })
onBeforeUnmount(() => { resize?.disconnect(); chart?.dispose(); chart = null })
</script>
<template><div ref="host" class="chart" role="img" aria-label="月度有效销售额柱状图"></div></template>
