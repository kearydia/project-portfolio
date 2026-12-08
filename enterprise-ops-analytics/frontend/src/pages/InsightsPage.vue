<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { api, money, session } from '../api.js'

const role = computed(() => session.user?.role)
const isOwner = computed(() => role.value === 'OWNER')
const filters = reactive({ dateFrom: '', dateTo: '', platformId: null })
const report = ref(), platforms = ref([])
const error = ref(''), busy = ref(false)
const levelMeta = {
  ai: { icon: '✦', label: 'AI' },
  warn: { icon: '⚠', label: '预警' },
  good: { icon: '↑', label: '利好' },
  info: { icon: 'ℹ', label: '提示' }
}
const metricsView = computed(() => {
  const metrics = report.value?.metrics || {}
  return [
    { label: '有效销售额（元）', value: money(metrics.effectiveAmount) },
    { label: '有效订单（笔）', value: metrics.effectiveCount ?? '—' },
    { label: '平均客单价（元）', value: money(metrics.averageOrderAmount) },
    { label: '最新月份', value: metrics.latestMonth || '—' },
    { label: '环比涨幅', value: metrics.latestMonthGrowthPercent == null ? '—' : money(metrics.latestMonthGrowthPercent) + '%' },
    { label: '头部客户占比', value: metrics.topCustomerSharePercent == null ? '—' : money(metrics.topCustomerSharePercent) + '%' },
    { label: '未完成 / 待返回（笔）', value: (metrics.pendingCount ?? 0) + ' / ' + (metrics.returningCount ?? 0) },
    { label: '第一渠道占比', value: metrics.topPlatformSharePercent == null ? '—' : money(metrics.topPlatformSharePercent) + '%' }
  ]
})
async function refresh() {
  error.value = ''
  busy.value = true
  try {
    const params = Object.fromEntries(Object.entries(filters).filter(([,value]) => value != null && value !== ''))
    report.value = await api('/ai/insights', { params, timeout: 30000 })
  } catch (problem) { error.value = problem.message; report.value = undefined }
  finally { busy.value = false }
}
onMounted(async () => {
  refresh()
  try { platforms.value = await api('/platforms/options') } catch { platforms.value = [] }
})
</script>
<template>
  <section class="card">
    <el-form class="filters" @submit.prevent="refresh">
      <el-date-picker v-model="filters.dateFrom" type="date" value-format="YYYY-MM-DD" placeholder="起始日期（默认近 6 个月）" />
      <el-date-picker v-model="filters.dateTo" type="date" value-format="YYYY-MM-DD" placeholder="截止日期" />
      <el-select v-model="filters.platformId" clearable placeholder="销售平台" v-if="platforms.length"><el-option v-for="p in platforms" :key="p.id" :label="p.name" :value="p.id" /></el-select>
      <el-button native-type="submit" type="primary" :loading="busy">开始分析</el-button>
    </el-form>
  </section>
  <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
  <div v-loading="busy" style="min-height:200px">
    <template v-if="report">
      <section class="card ai-head">
        <div>
          <h2>经营分析报告</h2>
          <p class="muted">统计范围 {{ report.range }} · 仅「已完成」订单计入业绩 · 数据范围随登录角色自动收敛</p>
        </div>
        <span :class="report.engine === 'doubao' ? 'engine-badge engine-doubao' : 'engine-badge engine-local'">
          {{ report.engine === 'doubao' ? '✦ 豆包大模型 + 本地引擎' : '内置本地分析引擎' }}
        </span>
      </section>
      <div class="grid metric-grid">
        <section v-for="item in metricsView" :key="item.label" class="card metric">
          <span>{{ item.label }}</span><strong>{{ item.value }}</strong>
        </section>
      </div>
      <section class="card">
        <h2>分析结论</h2>
        <el-empty v-if="!report.insights.length" description="暂无分析结论" :image-size="60" />
        <div v-for="(insight, index) in report.insights" :key="index" :class="'insight insight-' + insight.level">
          <span class="insight-icon" aria-hidden="true">{{ levelMeta[insight.level]?.icon || 'ℹ' }}</span>
          <div>
            <strong>{{ insight.title }}</strong>
            <p>{{ insight.detail }}</p>
          </div>
        </div>
      </section>
    </template>
  </div>
</template>
