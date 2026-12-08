<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { onBeforeRouteLeave, useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api, download, money, orderStatusOptions, session, statusText } from '../api.js'

const canEdit = computed(() => ['MANAGER', 'OWNER'].includes(session.user?.role))
const route = useRoute()
const emptyQuery = { dateFrom: '', dateTo: '', departmentId: null, employeeId: null, customerName: '', status: '', orderNo: '', platformId: null }
const query = reactive({ ...emptyQuery })
const statusViews = [{ value: '', label: '全部' }, ...orderStatusOptions]
const applied = ref({})
const page = ref(1), size = ref(10), listing = ref({ list: [], total: 0 })
const departments = ref([]), employees = ref([]), customers = ref([]), products = ref([]), platforms = ref([])
const loading = ref(false), busy = ref(false), exportBusy = ref(false), issue = ref('')
const optionsIssue = ref('')
let listRequest = 0
const dialog = ref(false), mode = ref('create'), initial = ref(''), formProblem = ref(''), fields = ref({})
const form = reactive({ id: null, expectedVersion: null, businessDate: '', customerId: null, employeeId: null,
  platformId: null, status: 'COMPLETED', customerName: '', employeeName: '', items: [] })
let key = 0
const statusForm = reactive({ id: null, version: null, current: '', status: '', reason: '' })
const statusDialog = ref(false), statusBusy = ref(false), statusProblem = ref('')
const fileInput = ref(null), importing = ref(false)
const importResult = ref(null), importDialog = ref(false)
const cleanParams = () => Object.fromEntries(Object.entries(query).filter(([,value]) => value !== '' && value != null))
function fail(error) { issue.value = error.message }
async function list(reset = false) {
  if (reset) { page.value = 1; applied.value = cleanParams() }
  const request = ++listRequest
  loading.value = true
  issue.value = ''
  try {
    const data = await api('/orders', { params: { ...applied.value, page: page.value, pageSize: size.value } })
    if (request === listRequest) listing.value = data
  } catch (error) {
    if (request === listRequest) fail(error)
  } finally {
    if (request === listRequest) loading.value = false
  }
}
function clear() {
  Object.assign(query, emptyQuery)
  list(true)
}
function setStatus(status) {
  query.status = status
  list(true)
}
function loadFromRoute() {
  const { dateFrom, dateTo, departmentId, employeeId, status } = route.query
  const date = value => typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value) ? value : ''
  const id = value => typeof value === 'string' && /^\d+$/.test(value) && Number.isSafeInteger(Number(value)) && Number(value) > 0 ? Number(value) : null
  Object.assign(query, emptyQuery, {
    dateFrom: date(dateFrom), dateTo: date(dateTo), departmentId: id(departmentId),
    employeeId: canEdit.value ? id(employeeId) : null, status: statusViews.some(view => view.value === status) ? status : ''
  })
  list(true)
}
watch(() => route.query, loadFromRoute)
async function lookup(name, q) {
  try {
    const params = { q, pageSize: 100 }
    if (name === 'products') params.enabled = true
    const { list: rows } = await api('/' + name, { params })
    if (name === 'employees') employees.value = rows
    if (name === 'products') products.value = rows
    if (name === 'customers') customers.value = rows.filter(row => row.enabled)
  } catch (error) { ElMessage.error(error.message) }
}
onMounted(async () => {
  loadFromRoute()
  try {
    departments.value = await api('/departments/options')
    platforms.value = await api('/platforms/options')
  } catch (error) { optionsIssue.value = error.message }
  if (canEdit.value) lookup('employees')
})
function newLine(saved) {
  return { key: ++key, lineId: saved?.lineId ?? null, productId: saved?.productId ?? null, quantity: saved?.quantity ?? 1, saved }
}
const editable = computed(() => mode.value !== 'view')
const dirty = computed(() => editable.value && dialog.value && JSON.stringify(form) !== initial.value)
function rate(line) {
  if (!line.productId) return null
  if (line.saved?.productId === line.productId) return line.saved.unitPrice
  return products.value.find(row => row.id === line.productId)?.unitPrice ?? null
}
const estimate = computed(() => form.items.reduce((sum, line) => sum + Math.round((rate(line) ?? 0) * 100) * (line.quantity || 0), 0) / 100)
const statusChoices = computed(() => {
  const list = orderStatusOptions.filter(option => option.value !== statusForm.current)
  return statusForm.current === 'VOID' ? list.filter(option => option.value === 'COMPLETED') : list
})
function start() {
  const local = new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Shanghai', year: 'numeric', month: '2-digit', day: '2-digit' }).format(new Date())
  Object.assign(form, { id: null, expectedVersion: null, businessDate: local, customerId: null,
    platformId: null, status: 'COMPLETED', customerName: '', employeeId: null, employeeName: canEdit.value ? '' : session.user.displayName, items: [newLine()] })
  open('create')
}
async function details(row, next) {
  try {
    const data = await api('/orders/' + row.id)
    Object.assign(form, { id: row.id, expectedVersion: data.order.version, businessDate: data.order.businessDate,
      customerId: data.order.customerId, platformId: data.order.platformId, status: data.order.status,
      customerName: data.order.customerName, employeeId: data.order.employeeId, employeeName: data.order.employeeName, items: data.items.map(newLine) })
    open(next)
  } catch (error) { ElMessage.error(error.message) }
}
function open(next) {
  mode.value = next
  formProblem.value = ''
  fields.value = {}
  initial.value = JSON.stringify(form)
  dialog.value = true
  if (next !== 'view') { lookup('customers'); lookup('products') }
}
async function allowLeave() {
  if (!session.user || !dirty.value) return true
  try { await ElMessageBox.confirm('有未保存的订单修改，确认放弃？', '离开编辑', { type: 'warning' }); return true }
  catch { return false }
}
async function dismiss(done) {
  if (!busy.value && await allowLeave()) { if (done) done(); else dialog.value = false }
}
onBeforeRouteLeave(allowLeave)
async function save() {
  if (busy.value) return
  if (!form.customerId || !form.businessDate || (canEdit.value && mode.value === 'create' && !form.employeeId) ||
      !form.items.length || form.items.some(row => !row.productId || !Number.isInteger(row.quantity) || row.quantity < 1)) {
    formProblem.value = '请填写有效的日期、客户、经办人与商品明细'
    return
  }
  busy.value = true
  formProblem.value = ''
  fields.value = {}
  try {
    const data = { businessDate: form.businessDate, customerId: form.customerId, platformId: form.platformId ?? null,
      items: form.items.map(row => ({ lineId: row.lineId, productId: row.productId, quantity: row.quantity })) }
    if (mode.value === 'edit') data.expectedVersion = form.expectedVersion
    else {
      data.status = form.status || 'COMPLETED'
      if (canEdit.value) data.employeeId = form.employeeId
    }
    await api(mode.value === 'edit' ? '/orders/' + form.id : '/orders',
      { method: mode.value === 'edit' ? 'PUT' : 'POST', data })
    initial.value = JSON.stringify(form)
    dialog.value = false
    ElMessage.success('订单已保存')
    list()
  } catch (error) { formProblem.value = error.message; fields.value = error.fields }
  finally { busy.value = false }
}
function openStatus(row) {
  Object.assign(statusForm, { id: row.id, version: row.version, current: row.status, status: '', reason: '' })
  statusProblem.value = ''
  statusDialog.value = true
}
async function submitStatus() {
  if (statusBusy.value) return
  if (!statusForm.status) { statusProblem.value = '请选择目标状态'; return }
  if (!statusForm.reason.trim()) { statusProblem.value = '请填写 1 至 200 字的变更原因'; return }
  statusBusy.value = true
  statusProblem.value = ''
  try {
    await api('/orders/' + statusForm.id + '/status', { method: 'POST',
      data: { status: statusForm.status, expectedVersion: statusForm.version, reason: statusForm.reason.trim() } })
    statusDialog.value = false
    ElMessage.success('订单状态已更新')
    list()
  } catch (error) { statusProblem.value = error.message; if (error.status === 409) list() }
  finally { statusBusy.value = false }
}
async function exportFile() {
  if (exportBusy.value) return
  exportBusy.value = true
  try { download(await api('/orders/export', { method: 'POST', data: applied.value, blob: true }), '销售订单.xlsx') }
  catch (error) { ElMessage.error(error.message) }
  finally { exportBusy.value = false }
}
async function template() {
  try { download(await api('/orders/import-template', { blob: true }), '订单导入模板.xlsx') }
  catch (error) { ElMessage.error(error.message) }
}
function pickFile() { fileInput.value?.click() }
async function importFile(event) {
  const file = event.target.files?.[0]
  event.target.value = ''
  if (!file || importing.value) return
  importing.value = true
  try {
    const data = new FormData()
    data.append('file', file)
    importResult.value = await api('/orders/import', { method: 'POST', data, timeout: 60000 })
    importDialog.value = true
    list(true)
  } catch (error) { ElMessage.error(error.message) }
  finally { importing.value = false }
}
</script>

<template>
  <section class="card orders-workbench">
    <div class="work-card-title order-head">
      <div><h2>订单台账</h2><p>金额合计覆盖全部匹配结果，仅计已完成订单</p></div>
      <div class="order-actions">
        <el-dropdown trigger="click" @command="action => action === 'template' ? template() : pickFile()">
          <el-button :loading="importing">导入 Excel</el-button>
          <template #dropdown><el-dropdown-menu>
            <el-dropdown-item command="template">下载导入模板</el-dropdown-item><el-dropdown-item command="upload">上传 Excel</el-dropdown-item>
          </el-dropdown-menu></template>
        </el-dropdown>
        <el-button :loading="exportBusy" :disabled="loading || !!issue" @click="exportFile">导出 Excel</el-button>
        <el-button type="primary" @click="start">新增订单</el-button>
        <input ref="fileInput" type="file" accept=".xlsx" hidden @change="importFile" />
      </div>
    </div>
    <div class="order-views" role="group" aria-label="按订单状态筛选">
      <button v-for="state in statusViews" :key="state.value" type="button"
        :aria-pressed="(applied.status || '') === state.value" @click="setStatus(state.value)">{{ state.label }}</button>
    </div>
    <el-form class="filters order-filters" @submit.prevent="list(true)">
      <el-date-picker v-model="query.dateFrom" type="date" value-format="YYYY-MM-DD" placeholder="起始日期" aria-label="起始日期" />
      <el-date-picker v-model="query.dateTo" type="date" value-format="YYYY-MM-DD" placeholder="截止日期" aria-label="截止日期" />
      <el-select v-model="query.departmentId" clearable placeholder="成交部门" aria-label="成交部门"><el-option v-for="d in departments" :key="d.id" :value="d.id" :label="d.name" /></el-select>
      <el-select v-model="query.platformId" clearable placeholder="销售平台" aria-label="销售平台"><el-option v-for="p in platforms" :key="p.id" :value="p.id" :label="p.name" /></el-select>
      <el-select v-if="canEdit" v-model="query.employeeId" clearable filterable remote :remote-method="q => lookup('employees',q)" placeholder="经办人" aria-label="经办人"><el-option v-for="e in employees" :key="e.id" :value="e.id" :label="e.name" /></el-select>
      <el-input v-model="query.customerName" clearable placeholder="客户名称" aria-label="客户名称" />
      <el-input v-model="query.orderNo" clearable placeholder="订单号" aria-label="订单号" />
      <div class="filter-actions"><el-button native-type="submit" :loading="loading">查询</el-button><el-button @click="clear">重置</el-button></div>
    </el-form>
    <el-alert v-if="optionsIssue" title="部分筛选选项未加载" :description="optionsIssue" type="warning" :closable="false" show-icon />
    <div v-if="issue" class="order-error" role="alert"><span>{{ issue }}</span><el-button @click="list()">重试查询</el-button></div>
    <template v-else>
    <div class="order-totals" aria-live="polite">
      <span v-if="loading">正在查询订单…</span>
      <template v-else>
        <span>共 <strong>{{ listing.total.toLocaleString('zh-CN') }}</strong> 条匹配记录</span>
        <span class="order-effective">有效销售额 <strong>{{ money(listing.effectiveTotal) }}</strong> 元 · {{ listing.effectiveCount ?? 0 }} 笔</span>
      </template>
    </div>
    <el-table :data="listing.list" v-loading="loading" :empty-text="loading ? '正在查询订单…' : '当前筛选下没有订单'" row-key="id">
      <el-table-column prop="orderNo" label="订单编号" min-width="165" show-overflow-tooltip /><el-table-column prop="businessDate" label="订单日期" width="116" class-name="order-date" />
      <el-table-column prop="customerName" label="客户" min-width="120" show-overflow-tooltip /><el-table-column prop="employeeName" label="经办人" width="110" show-overflow-tooltip /><el-table-column prop="departmentName" label="成交部门" min-width="116" show-overflow-tooltip />
      <el-table-column label="销售平台" min-width="116" show-overflow-tooltip><template #default="{ row }">{{ row.platformName || '线下自营' }}</template></el-table-column>
      <el-table-column label="订单金额" align="right" width="130"><template #default="{ row }">{{ money(row.totalAmount) }}</template></el-table-column>
      <el-table-column label="状态" width="96" class-name="order-state"><template #default="{ row }"><span :class="'pill pill-' + row.status.toLowerCase()">{{ statusText[row.status] }}</span></template></el-table-column>
      <el-table-column label="操作" width="185"><template #default="{ row }">
        <el-button link type="primary" @click="details(row,'view')">查看</el-button>
        <el-button v-if="canEdit && row.status !== 'VOID'" link type="primary" @click="details(row,'edit')">编辑</el-button>
        <el-button v-if="canEdit" link type="warning" :disabled="busy" @click="openStatus(row)">状态</el-button>
      </template></el-table-column>
    </el-table>
    <div class="table-footer"><el-pagination v-model:current-page="page" v-model:page-size="size" :page-sizes="[10,20,50,100]" :total="listing.total" :disabled="loading" layout="sizes, prev, pager, next" @current-change="list()" @size-change="list(true)" /></div>
    </template>
  </section>
  <el-dialog v-model="dialog" :title="mode === 'create' ? '新增订单' : mode === 'edit' ? '编辑订单' : '订单详情'" width="min(92vw, 850px)" :before-close="dismiss" :close-on-click-modal="false">
    <el-alert v-if="formProblem" :title="formProblem" :description="Object.values(fields).join('；')" type="error" :closable="false" />
    <div class="filters">
      <el-date-picker v-model="form.businessDate" :disabled="!editable" type="date" value-format="YYYY-MM-DD" placeholder="订单日期" />
      <el-select v-model="form.customerId" :disabled="!editable" filterable remote :remote-method="q => lookup('customers',q)" placeholder="客户">
        <el-option v-if="form.customerId && !customers.some(c => c.id === form.customerId)" :value="form.customerId" :label="form.customerName || ('客户 ' + form.customerId)" disabled />
        <el-option v-for="c in customers" :key="c.id" :value="c.id" :label="c.name" />
      </el-select>
      <el-select v-model="form.platformId" :disabled="!editable" clearable placeholder="销售平台（可空）">
        <el-option v-for="p in platforms" :key="p.id" :value="p.id" :label="p.name" />
      </el-select>
      <el-select v-if="canEdit && mode === 'create'" v-model="form.employeeId" filterable remote :remote-method="q => lookup('employees',q)" placeholder="经办人"><el-option v-for="e in employees.filter(item => item.status === 'ACTIVE')" :key="e.id" :value="e.id" :label="e.name" /></el-select>
      <span v-else-if="form.employeeName" class="muted">经办人 {{ form.employeeName }}</span>
      <el-select v-if="mode === 'create'" v-model="form.status" placeholder="订单状态">
        <el-option v-for="s in orderStatusOptions.filter(o => o.value !== 'VOID')" :key="s.value" :value="s.value" :label="s.label" />
      </el-select>
      <span v-else class="muted">状态 {{ statusText[form.status] }}</span>
    </div>
    <div class="order-lines">
      <div class="order-line muted"><span>商品</span><span>数量</span><span>单价（元）</span><span></span></div>
      <div class="order-line" v-for="(line,index) in form.items" :key="line.key">
        <el-select v-model="line.productId" :disabled="!editable" filterable remote :remote-method="q => lookup('products',q)" placeholder="选择商品">
          <el-option v-if="line.saved && line.productId === line.saved.productId && !products.some(p => p.id === line.productId)" :value="line.productId" :label="line.saved.productName" disabled />
          <el-option v-for="p in products" :key="p.id" :value="p.id" :label="p.name" />
        </el-select>
        <el-input-number v-model="line.quantity" :disabled="!editable" :min="1" :max="1000000" :precision="0" aria-label="数量" />
        <span>{{ money(rate(line)) }}</span>
        <el-button v-if="editable" link type="danger" :disabled="form.items.length <= 1" @click="form.items.splice(index,1)">移除</el-button>
      </div>
    </div>
    <div class="controls"><el-button v-if="editable" :disabled="form.items.length >= 100" @click="form.items.push(newLine())">添加明细</el-button><span>{{ editable ? '预估金额，以成交价为准' : '订单金额' }} <strong>{{ money(estimate) }}</strong> 元</span></div>
    <template #footer><el-button :disabled="busy" @click="dismiss()">{{ editable ? '取消' : '关闭' }}</el-button><el-button v-if="editable" type="primary" :loading="busy" @click="save">保存订单</el-button></template>
  </el-dialog>
  <el-dialog v-model="statusDialog" title="变更订单状态" width="min(92vw, 480px)" :close-on-click-modal="false">
    <el-alert v-if="statusProblem" :title="statusProblem" type="error" :closable="false" show-icon />
    <div class="status-current">当前状态：<span :class="'pill pill-' + statusForm.current.toLowerCase()">{{ statusText[statusForm.current] }}</span></div>
    <el-radio-group v-model="statusForm.status" class="status-radios">
      <el-radio v-for="option in statusChoices" :key="option.value" :value="option.value" border>{{ option.label }}</el-radio>
    </el-radio-group>
    <el-input v-model="statusForm.reason" type="textarea" :rows="3" maxlength="200" show-word-limit
      placeholder="请填写状态变更原因（1 至 200 字），如：客户申请退货、订单信息有误等" />
    <div class="status-note muted">只有「已完成」订单计入业绩统计；「无效」订单只能恢复为「已完成」。</div>
    <template #footer>
      <el-button :disabled="statusBusy" @click="statusDialog = false">取消</el-button>
      <el-button type="primary" :loading="statusBusy" :disabled="!statusForm.status" @click="submitStatus">确认变更</el-button>
    </template>
  </el-dialog>
  <el-dialog v-model="importDialog" title="导入结果" width="min(92vw, 560px)">
    <template v-if="importResult">
      <div class="import-summary">
        <span>成功导入 <strong>{{ importResult.orders }}</strong> 笔订单</span>
        <span>共 <strong>{{ importResult.lines }}</strong> 条商品明细</span>
      </div>
      <div v-if="importResult.created?.length" class="import-block">
        <h3>生成订单号</h3>
        <div class="token-box">{{ importResult.created.join('\n') }}</div>
      </div>
      <div v-if="importResult.errors?.length" class="import-block">
        <h3>未导入行（{{ importResult.errors.length }}）</h3>
        <el-alert v-for="(error, index) in importResult.errors" :key="index" :title="error" type="warning" :closable="false" show-icon />
      </div>
      <div v-else class="muted">全部行导入成功，没有错误。</div>
    </template>
    <template #footer><el-button type="primary" @click="importDialog = false">知道了</el-button></template>
  </el-dialog>
</template>
