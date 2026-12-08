<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { api, money, session } from '../api.js'
import SalesChart from '../components/SalesChart.vue'
const role = computed(() => session.user?.role)
const isOwner = computed(() => role.value === 'OWNER')
const canManage = computed(() => role.value !== 'STAFF')
const filters = reactive({ dateFrom: '', dateTo: '', departmentId: null, employeeId: null })
const summary = ref(), departments = ref([]), employees = ref([])
const error = ref(''), lookupError = ref(''), busy = ref(false)
const ai = ref(), aiError = ref(''), applied = ref({})
const orderLink = computed(() => ({
  path: '/orders',
  query: { ...applied.value, ...summary.value?.period, status: 'COMPLETED' }
}))
const average = computed(() => {
  const total = summary.value?.effective
  return total?.count ? Number(total.amount) / total.count : null
})
const periodLabel = computed(() => {
  const period = summary.value?.period
  if (period?.dateFrom && period.dateTo) {
    return period.dateFrom === period.dateTo ? period.dateFrom : period.dateFrom + ' 至 ' + period.dateTo
  }
  const months = summary.value?.months
  if (!months?.length) return ''
  const first = months[0].month
  const last = months.at(-1).month
  return first === last ? first : first + ' 至 ' + last
})
async function refresh() {
  error.value = ''
  busy.value = true
  try {
    const params = Object.fromEntries(Object.entries(filters).filter(([,value]) => value != null && value !== ''))
    summary.value = await api('/stats/overview', { params })
    applied.value = params
  } catch (problem) { error.value = problem.message; summary.value = undefined }
  finally { busy.value = false }
}
function resetFilters() {
  Object.assign(filters, { dateFrom: '', dateTo: '', departmentId: null, employeeId: null })
  refresh()
}
async function loadAi() {
  aiError.value = ''
  try { ai.value = await api('/ai/insights', { timeout: 30000 }) }
  catch (problem) { aiError.value = problem.message }
}
onMounted(async () => {
  refresh()
  loadAi()
  if (canManage.value) {
    try {
      if (isOwner.value) departments.value = await api('/departments/options')
      employees.value = (await api('/employees', { params: { pageSize: 100 } })).list
    } catch (problem) { lookupError.value = problem.message }
  }
})
</script>
<template>
  <section v-if="canManage" class="card overview-filters">
    <el-form class="filters" @submit.prevent="refresh">
      <el-date-picker v-model="filters.dateFrom" type="date" value-format="YYYY-MM-DD" placeholder="起始日期" aria-label="起始日期" />
      <el-date-picker v-model="filters.dateTo" type="date" value-format="YYYY-MM-DD" placeholder="截止日期" aria-label="截止日期" />
      <el-select v-if="isOwner" v-model="filters.departmentId" clearable placeholder="成交部门" aria-label="成交部门"><el-option v-for="d in departments" :key="d.id" :label="d.name" :value="d.id" /></el-select>
      <el-select v-model="filters.employeeId" clearable filterable placeholder="经办人" aria-label="经办人"><el-option v-for="row in employees" :key="row.id" :label="row.name" :value="row.id" /></el-select>
      <div class="filter-actions">
        <el-button native-type="submit" type="primary" :loading="busy">更新数据</el-button>
        <el-button :disabled="busy" @click="resetFilters">重置</el-button>
      </div>
    </el-form>
  </section>
  <el-alert v-if="lookupError" title="部分筛选选项未加载" :description="lookupError" type="warning" show-icon :closable="false" />
  <el-alert v-if="error" :title="error" type="error" :closable="false" show-icon />
  <div class="overview-main" v-loading="busy">
    <template v-if="summary">
      <section class="card report-card">
        <header class="work-card-title report-header">
          <div><h2>月度销售表现</h2><p>{{ periodLabel }} · 仅计已完成订单</p></div>
          <RouterLink v-if="summary.period" :to="orderLink" class="work-link">查看已完成订单 →</RouterLink>
        </header>
        <div class="report-body">
          <dl class="report-metrics">
            <div class="report-total"><dt>有效销售额</dt><dd>{{ money(summary.effective.amount) }} <small>元</small></dd></div>
            <div class="report-secondary"><dt>有效订单</dt><dd>{{ summary.effective.count.toLocaleString('zh-CN') }} <small>笔</small></dd></div>
            <div class="report-secondary"><dt>平均每笔金额</dt><dd>{{ money(average) }} <small v-if="average != null">元</small></dd></div>
          </dl>
          <div class="report-trend">
            <h3>月度趋势 <small>人民币元</small></h3>
            <SalesChart :points="summary.months" />
          </div>
        </div>
      </section>
      <div class="ranking-grid">
        <section class="card"><h2>客户消费排行</h2><p v-if="!summary.customerRanking.length" class="panel-empty">当前范围暂无有效消费</p>
          <div class="rank-item" v-for="(item,index) in summary.customerRanking" :key="item.id"><span>{{ index+1 }}</span><span :title="item.name">{{ item.name }}</span><strong>{{ money(item.amount) }} <small>元</small></strong></div>
        </section>
        <section v-if="canManage" class="card"><h2>员工业绩排行</h2><p v-if="!summary.employeeRanking?.length" class="panel-empty">当前范围暂无有效业绩</p>
          <div class="rank-item" v-for="(item,index) in summary.employeeRanking" :key="item.id"><span>{{ index+1 }}</span><span :title="item.name">{{ item.name }}</span><strong>{{ money(item.amount) }} <small>元</small></strong></div>
        </section>
        <section class="card insights-brief">
          <header class="work-card-title"><h2>近 6 个月经营提示</h2><RouterLink to="/insights" class="work-link">查看分析 →</RouterLink></header>
          <p v-if="aiError" class="panel-empty" role="status">{{ aiError }}</p>
          <p v-else-if="!ai || !ai.insights.length" class="panel-empty">{{ ai ? '暂无分析结论' : '正在获取经营提示…' }}</p>
          <ul v-else>
            <li v-for="(insight, index) in ai.insights.slice(0, 3)" :key="index" :class="'brief-' + insight.level">
              <strong>{{ insight.title }}</strong><p>{{ insight.detail }}</p>
            </li>
          </ul>
        </section>
      </div>
      <section class="card monthly-details">
        <h2>月度明细</h2>
        <el-table :data="summary.months" empty-text="暂无统计数据">
          <el-table-column prop="month" label="月份" /><el-table-column prop="count" label="订单数" align="right" />
          <el-table-column label="销售额（元）" align="right"><template #default="{ row }">{{ money(row.amount) }}</template></el-table-column>
          <el-table-column label="环比" align="right"><template #default="{ row }">{{ row.growthPercent == null ? '—' : money(row.growthPercent) + '%' }}</template></el-table-column>
        </el-table>
      </section>
    </template>
  </div>
</template>
