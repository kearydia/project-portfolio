<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api, appealStatusText, money, session, statusText } from '../api.js'

const canManage = computed(() => ['MANAGER', 'OWNER'].includes(session.user?.role))
const query = reactive({ status: '', employeeId: null })
const applied = ref({})
const page = ref(1), size = ref(10), listing = ref({ list: [], total: 0, pending: 0 })
const employees = ref([])
const loading = ref(false), busy = ref(false), issue = ref('')
const createDialog = ref(false), createBusy = ref(false), createProblem = ref(''), fields = ref({})
const create1Form = reactive({ orderId: null, reason: '', expectedAmount: null })
const orderOptions = ref([])
const decideDialog = ref(false), decideBusy = ref(false), decideProblem = ref('')
const decideForm = reactive({ id: null, version: null, result: 'ACCEPTED', note: '', summary: null })
const appealStatusOptions = Object.entries(appealStatusText).map(([value, label]) => ({ value, label }))
const cleanParams = () => Object.fromEntries(Object.entries(query).filter(([,value]) => value !== '' && value != null))
async function list(reset = false) {
  if (reset) { page.value = 1; applied.value = cleanParams() }
  loading.value = true
  issue.value = ''
  try { listing.value = await api('/appeals', { params: { ...applied.value, page: page.value, pageSize: size.value } }) }
  catch (error) { issue.value = error.message }
  finally { loading.value = false }
}
async function lookupEmployees(q) {
  try { employees.value = (await api('/employees', { params: { q, pageSize: 100 } })).list } catch { employees.value = [] }
}
async function searchOrders(q) {
  try {
    const data = await api('/orders', { params: { orderNo: q || undefined, pageSize: 20 } })
    orderOptions.value = data.list.filter(row => row.status !== 'VOID')
  } catch { orderOptions.value = [] }
}
onMounted(() => {
  list()
  searchOrders('')
  if (canManage.value) lookupEmployees('')
})
function start() {
  Object.assign(create1Form, { orderId: null, reason: '', expectedAmount: null })
  createProblem.value = ''
  fields.value = {}
  createDialog.value = true
}
async function submitCreate() {
  if (createBusy.value) return
  if (!create1Form.orderId) { createProblem.value = '请选择要申诉的订单'; return }
  if (!create1Form.reason.trim()) { createProblem.value = '请填写申诉理由'; return }
  createBusy.value = true
  createProblem.value = ''
  try {
    await api('/appeals', { method: 'POST', data: {
      orderId: create1Form.orderId,
      reason: create1Form.reason.trim(),
      expectedAmount: create1Form.expectedAmount ?? null } })
    createDialog.value = false
    ElMessage.success('申诉已提交，请等待负责人处理')
    list(true)
  } catch (error) { createProblem.value = error.message; fields.value = error.fields }
  finally { createBusy.value = false }
}
async function withdraw(row) {
  try { await ElMessageBox.confirm('确认撤回这条申诉？撤回后不能重新激活。', '撤回申诉', { type: 'warning' }) }
  catch { return }
  try {
    await api('/appeals/' + row.id + '/withdraw', { method: 'POST' })
    ElMessage.success('申诉已撤回')
    list()
  } catch (error) { ElMessage.error(error.message) }
}
function decide(row) {
  Object.assign(decideForm, { id: row.id, version: row.version, result: 'ACCEPTED', note: '',
    summary: { orderNo: row.orderNo, employeeName: row.employeeName, reason: row.reason, expectedAmount: row.expectedAmount, orderAmount: row.orderAmount } })
  decideProblem.value = ''
  decideDialog.value = true
}
async function submitDecide() {
  if (decideBusy.value) return
  if (!decideForm.note.trim()) { decideProblem.value = '请填写处理意见'; return }
  decideBusy.value = true
  decideProblem.value = ''
  try {
    await api('/appeals/' + decideForm.id + '/decide', { method: 'POST',
      data: { status: decideForm.result, expectedVersion: decideForm.version, note: decideForm.note.trim() } })
    decideDialog.value = false
    ElMessage.success('申诉已处理')
    list()
  } catch (error) { decideProblem.value = error.message }
  finally { decideBusy.value = false }
}
</script>
<template>
  <section class="card">
    <div class="controls">
      <h2>业绩申诉</h2>
      <div>
        <el-select v-model="query.status" clearable placeholder="申诉状态" style="width:140px">
          <el-option v-for="s in appealStatusOptions" :key="s.value" :value="s.value" :label="s.label" />
        </el-select>
        <el-select v-if="canManage" v-model="query.employeeId" clearable filterable remote :remote-method="lookupEmployees" placeholder="申诉人" style="width:160px">
          <el-option v-for="e in employees" :key="e.id" :value="e.id" :label="e.name" />
        </el-select>
        <el-button @click="list(true)">查询</el-button>
        <el-button type="primary" @click="start">发起申诉</el-button>
      </div>
    </div>
    <el-alert v-if="issue" :title="issue" type="error" :closable="false" show-icon />
    <el-alert type="info" :closable="false" show-icon class="dialog-note"
      title="销售员可对自己经办的订单业绩提出质疑；部门负责人处理本部门申诉，老板处理全部申诉。申诉不会直接改动订单，处理通过后请由负责人在订单中执行对应调整。" />
    <el-table :data="listing.list" v-loading="loading" empty-text="暂无申诉记录" row-key="id">
      <el-table-column prop="orderNo" label="订单编号" min-width="165" show-overflow-tooltip />
      <el-table-column prop="businessDate" label="订单日期" width="110" />
      <el-table-column label="订单金额" align="right" width="120"><template #default="{ row }">{{ money(row.orderAmount) }}</template></el-table-column>
      <el-table-column label="订单状态" width="95"><template #default="{ row }"><span :class="'pill pill-' + row.orderStatus.toLowerCase()">{{ statusText[row.orderStatus] }}</span></template></el-table-column>
      <el-table-column prop="employeeName" label="申诉人" width="100" />
      <el-table-column prop="reason" label="申诉理由" min-width="170" show-overflow-tooltip />
      <el-table-column label="期望金额" align="right" width="110"><template #default="{ row }">{{ money(row.expectedAmount) }}</template></el-table-column>
      <el-table-column label="状态" width="95"><template #default="{ row }"><span :class="'pill pill-appeal-' + row.status.toLowerCase()">{{ appealStatusText[row.status] }}</span></template></el-table-column>
      <el-table-column prop="handlerName" label="处理人" width="100" />
      <el-table-column prop="handleNote" label="处理意见" min-width="150" show-overflow-tooltip />
      <el-table-column label="操作" width="150"><template #default="{ row }">
        <el-button v-if="row.status === 'OPEN' && row.employeeId === session.user?.employeeId" link type="warning" @click="withdraw(row)">撤回</el-button>
        <el-button v-if="canManage && row.status === 'OPEN'" link type="primary" @click="decide(row)">处理</el-button>
      </template></el-table-column>
    </el-table>
    <div class="table-footer"><span>待处理 <strong>{{ listing.pending ?? 0 }}</strong> 条</span>
      <el-pagination v-model:current-page="page" v-model:page-size="size" :page-sizes="[10,20,50]" :total="listing.total" layout="total, sizes, prev, pager, next" @current-change="list()" @size-change="list(true)" />
    </div>
  </section>
  <el-dialog v-model="createDialog" title="发起业绩申诉" width="min(92vw, 560px)" :close-on-click-modal="false">
    <el-alert v-if="createProblem" :title="createProblem" :description="Object.values(fields).join('；')" type="error" :closable="false" />
    <el-form label-width="96px">
      <el-form-item label="选择订单">
        <el-select v-model="create1Form.orderId" filterable remote :remote-method="searchOrders" placeholder="按订单号搜索本人经办订单" style="width:100%">
          <el-option v-for="order in orderOptions" :key="order.id" :value="order.id"
            :label="order.orderNo + ' · ' + order.businessDate + ' · ' + money(order.totalAmount) + ' 元 · ' + statusText[order.status]" />
        </el-select>
      </el-form-item>
      <el-form-item label="申诉理由">
        <el-input v-model="create1Form.reason" type="textarea" :rows="4" maxlength="500" show-word-limit
          placeholder="请说明质疑内容，如：订单已实际回款但状态未更新、金额录入有误等（最多 500 字）" />
      </el-form-item>
      <el-form-item label="期望金额">
        <el-input-number v-model="create1Form.expectedAmount" :min="0" :max="999999999999" :precision="2" placeholder="选填" />
      </el-form-item>
    </el-form>
    <template #footer><el-button :disabled="createBusy" @click="createDialog = false">取消</el-button><el-button type="primary" :loading="createBusy" @click="submitCreate">提交申诉</el-button></template>
  </el-dialog>
  <el-dialog v-model="decideDialog" title="处理申诉" width="min(92vw, 560px)" :close-on-click-modal="false">
    <el-alert v-if="decideProblem" :title="decideProblem" type="error" :closable="false" />
    <div v-if="decideForm.summary" class="appeal-summary">
      <div><span>订单</span><strong>{{ decideForm.summary.orderNo }}</strong></div>
      <div><span>申诉人</span><strong>{{ decideForm.summary.employeeName }}</strong></div>
      <div><span>订单金额</span><strong>{{ money(decideForm.summary.orderAmount) }} 元</strong></div>
      <div><span>期望金额</span><strong>{{ money(decideForm.summary.expectedAmount) }} 元</strong></div>
      <p>{{ decideForm.summary.reason }}</p>
    </div>
    <el-radio-group v-model="decideForm.result">
      <el-radio value="ACCEPTED" border>通过（认可业绩）</el-radio>
      <el-radio value="REJECTED" border>驳回（维持原业绩）</el-radio>
    </el-radio-group>
    <el-input v-model="decideForm.note" type="textarea" :rows="3" maxlength="500" show-word-limit placeholder="请填写处理意见（1 至 500 字）" class="dialog-note" />
    <template #footer><el-button :disabled="decideBusy" @click="decideDialog = false">取消</el-button><el-button type="primary" :loading="decideBusy" @click="submitDecide">提交处理结果</el-button></template>
  </el-dialog>
</template>
