<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { api, platformKindText } from '../api.js'

const kindOptions = Object.entries(platformKindText).map(([value, label]) => ({ value, label }))
const query = reactive({ q: '' })
const page = ref(1), size = ref(10), listing = ref({ list: [], total: 0 })
const loading = ref(false), busy = ref(false), issue = ref('')
const dialog = ref(false), mode = ref('create'), formProblem = ref(''), fields = ref({})
const form = reactive({ id: null, code: '', name: '', kind: 'MALL', contact: '', enabled: true })
const tokenDialog = ref(false), tokenBusy = ref(false), tokenInfo = ref(null), tokenPlatform = ref('')
const curlExample = computed(() => {
  const token = tokenInfo.value?.token || '<平台对接令牌>'
  return `curl -X POST http://<服务器地址>/api/integration/orders \\
  -H "Content-Type: application/json" \\
  -H "X-Platform-Token: ${token}" \\
  -d '{"externalOrderNo":"PL-1001","businessDate":"2026-12-01","customerName":"客户甲","employeeNo":"A-1","status":"COMPLETED","items":[{"sku":"SKU-1","quantity":2}]}'`
})
async function list(reset = false) {
  if (reset) page.value = 1
  loading.value = true
  issue.value = ''
  try { listing.value = await api('/platforms', { params: { q: query.q || undefined, page: page.value, pageSize: size.value } }) }
  catch (error) { issue.value = error.message }
  finally { loading.value = false }
}
onMounted(() => list())
function start() {
  Object.assign(form, { id: null, code: '', name: '', kind: 'MALL', contact: '', enabled: true })
  mode.value = 'create'
  formProblem.value = ''
  fields.value = {}
  dialog.value = true
}
function edit(row) {
  Object.assign(form, { id: row.id, code: row.code, name: row.name, kind: row.kind, contact: row.contact || '', enabled: row.enabled })
  mode.value = 'edit'
  formProblem.value = ''
  fields.value = {}
  dialog.value = true
}
async function save() {
  if (busy.value) return
  busy.value = true
  formProblem.value = ''
  fields.value = {}
  try {
    const data = { code: form.code.trim(), name: form.name.trim(), kind: form.kind, contact: form.contact.trim() || null, enabled: form.enabled }
    await api(mode.value === 'edit' ? '/platforms/' + form.id : '/platforms', { method: mode.value === 'edit' ? 'PUT' : 'POST', data })
    dialog.value = false
    ElMessage.success('平台已保存')
    list()
  } catch (error) { formProblem.value = error.message; fields.value = error.fields }
  finally { busy.value = false }
}
async function remove(row) {
  try {
    await ElMessageBox.confirm(`确认删除平台「${row.name}」？删除后该平台的对接令牌立即失效。`, '删除平台', { type: 'warning' })
  } catch { return }
  try {
    await api('/platforms/' + row.id, { method: 'DELETE' })
    ElMessage.success('平台已删除')
    list()
  } catch (error) { ElMessage.error(error.message) }
}
async function issueToken(row) {
  if (tokenBusy.value) return
  tokenBusy.value = true
  try {
    tokenInfo.value = await api('/platforms/' + row.id + '/token', { method: 'POST' })
    tokenPlatform.value = row.name
    tokenDialog.value = true
    list()
  } catch (error) { ElMessage.error(error.message) }
  finally { tokenBusy.value = false }
}
async function copy(text) {
  try { await navigator.clipboard.writeText(text); ElMessage.success('已复制') }
  catch { ElMessage.warning('复制失败，请手动选择复制') }
}
</script>
<template>
  <section class="card">
    <div class="controls">
      <h2>销售平台对接</h2>
      <div>
        <el-input v-model="query.q" clearable placeholder="搜索编码 / 名称" style="width:200px" @keyup.enter="list(true)" />
        <el-button @click="list(true)">搜索</el-button>
        <el-button type="primary" @click="start">新增平台</el-button>
      </div>
    </div>
    <el-alert v-if="issue" :title="issue" type="error" :closable="false" show-icon />
    <el-alert type="info" :closable="false" show-icon class="dialog-note"
      title="为每个平台签发独立令牌后，外部销售系统即可通过 POST /api/integration/orders 推送订单（请求头 X-Platform-Token），按平台单号幂等去重。" />
    <el-table :data="listing.list" v-loading="loading" empty-text="还没有接入任何平台" row-key="id">
      <el-table-column prop="code" label="平台编码" width="130" /><el-table-column prop="name" label="平台名称" min-width="140" />
      <el-table-column label="类型" width="110"><template #default="{ row }">{{ platformKindText[row.kind] || row.kind }}</template></el-table-column>
      <el-table-column prop="contact" label="对接联系人" min-width="120" />
      <el-table-column label="状态" width="90"><template #default="{ row }"><span :class="row.enabled ? 'pill pill-completed' : 'pill pill-void'">{{ row.enabled ? '启用' : '停用' }}</span></template></el-table-column>
      <el-table-column label="令牌" width="130"><template #default="{ row }">{{ row.tokenHint ? '尾号 ' + row.tokenHint : '未签发' }}</template></el-table-column>
      <el-table-column prop="lastSyncAt" label="最近推送" width="165" />
      <el-table-column label="操作" width="220"><template #default="{ row }">
        <el-button link type="primary" @click="edit(row)">编辑</el-button>
        <el-button link type="success" :loading="tokenBusy" @click="issueToken(row)">{{ row.tokenHint ? '重签令牌' : '签发令牌' }}</el-button>
        <el-button link type="danger" @click="remove(row)">删除</el-button>
      </template></el-table-column>
    </el-table>
    <div class="table-footer"><span>共 {{ listing.total }} 个平台</span>
      <el-pagination v-model:current-page="page" v-model:page-size="size" :page-sizes="[10,20,50]" :total="listing.total" layout="total, sizes, prev, pager, next" @current-change="list()" @size-change="list(true)" />
    </div>
  </section>
  <el-dialog v-model="dialog" :title="mode === 'create' ? '新增平台' : '编辑平台'" width="min(92vw, 520px)" :close-on-click-modal="false">
    <el-alert v-if="formProblem" :title="formProblem" :description="Object.values(fields).join('；')" type="error" :closable="false" />
    <el-form label-width="96px" class="platform-form">
      <el-form-item label="平台编码"><el-input v-model="form.code" maxlength="40" placeholder="如 douyin、taobao" /></el-form-item>
      <el-form-item label="平台名称"><el-input v-model="form.name" maxlength="80" placeholder="如 抖音小店" /></el-form-item>
      <el-form-item label="平台类型"><el-select v-model="form.kind"><el-option v-for="k in kindOptions" :key="k.value" :value="k.value" :label="k.label" /></el-select></el-form-item>
      <el-form-item label="对接联系人"><el-input v-model="form.contact" maxlength="120" placeholder="选填" /></el-form-item>
      <el-form-item label="启用状态"><el-switch v-model="form.enabled" /></el-form-item>
    </el-form>
    <template #footer><el-button :disabled="busy" @click="dialog = false">取消</el-button><el-button type="primary" :loading="busy" @click="save">保存</el-button></template>
  </el-dialog>
  <el-dialog v-model="tokenDialog" :title="'平台对接令牌 - ' + tokenPlatform" width="min(92vw, 680px)">
    <div class="warning-strip">令牌明文仅此一次展示，请立即复制保存到平台侧；重新签发后旧令牌立即失效。</div>
    <div class="token-box">{{ tokenInfo?.token }}</div>
    <div class="controls"><span class="muted">签发时间 {{ tokenInfo?.issuedAt }}</span><el-button size="small" @click="copy(tokenInfo?.token || '')">复制令牌</el-button></div>
    <h3>推送订单示例（幂等：相同平台单号重复推送返回原订单）</h3>
    <div class="token-box curl">{{ curlExample }}</div>
    <div class="controls"><el-button size="small" @click="copy(curlExample)">复制示例</el-button></div>
  </el-dialog>
</template>
