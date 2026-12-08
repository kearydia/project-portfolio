<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { demoAccounts, demoSwitch, session, signOut, statusText } from './api.js'

const route = useRoute()
const router = useRouter()
const mobileMenu = ref(false)
const business = [['/', '概', '数据概览'], ['/insights', '智', 'AI 智能分析'], ['/orders', '单', '销售订单'],
  ['/appeals', '申', '业绩申诉'], ['/customers', '客', '客户档案'], ['/products', '品', '产品档案']]
const role = computed(() => session.user?.role)
const groups = computed(() => {
  const list = [{ label: '运营业务', links: business }]
  if (['MANAGER', 'OWNER'].includes(role.value)) list.push({ label: '部门管理', links: [['/employees', '员', '员工档案']] })
  if (role.value === 'OWNER') list.push({ label: '系统管理', links: [['/platforms', '台', '平台对接'], ['/departments', '部', '部门管理'],
    ['/users', '账', '账号与角色'], ['/maintenance', '维', '数据维护'], ['/logs', '志', '操作日志']] })
  return list
})
const badge = computed(() => 'badge badge-' + (role.value || 'staff').toLowerCase())
const scopes = { STAFF: '本人经办订单与本人负责客户', MANAGER: '本部门订单与统计', OWNER: '全公司（所有部门）' }
const demoList = ref([]), switching = ref(false)
watch(() => route.path, () => { mobileMenu.value = false })
watch(() => session.user?.username, async (name) => {
  demoList.value = name ? await demoAccounts() : []
}, { immediate: true })
async function switchTo(username) {
  if (switching.value || !username || username === session.user?.username) return
  switching.value = true
  try { await demoSwitch(username); location.reload() }
  catch (error) { ElMessage.error(error.message); switching.value = false }
}
async function logout() {
  try { await signOut(); router.replace('/login') } catch (error) { ElMessage.error(error.message) }
}
</script>

<template>
  <RouterView v-if="route.path === '/login' || !session.user" />
  <div v-else class="shell">
    <aside class="site-side">
      <div class="brand">
        <span class="brand-mark">企</span>
        <div class="brand-text"><strong>企业运营分析</strong><small>运营数据管理工作台</small></div>
      </div>
      <button class="menu-toggle" type="button" aria-controls="business-nav" :aria-expanded="mobileMenu"
        @click="mobileMenu = !mobileMenu">{{ mobileMenu ? '收起菜单' : '展开菜单' }}</button>
      <nav id="business-nav" class="nav" :class="{ 'nav-open': mobileMenu }" aria-label="业务导航">
        <div v-for="group in groups" :key="group.label" class="nav-group">
          <div class="nav-label">{{ group.label }}</div>
          <RouterLink v-for="[path,icon,label] in group.links" :key="path" :to="path" class="nav-link">
            <span class="nav-symbol" aria-hidden="true">{{ icon }}</span><span>{{ label }}</span>
          </RouterLink>
        </div>
      </nav>
      <div class="side-foot">当前身份<strong>{{ statusText[role] }}</strong></div>
    </aside>
    <div class="site-main">
      <header class="site-header">
        <nav class="crumb" aria-label="面包屑"><span>企业运营</span><i>/</i><strong>{{ route.meta.title }}</strong></nav>
        <div class="header-account">
          <el-dropdown v-if="demoList.length" trigger="click" placement="bottom-end" @command="switchTo">
            <button type="button" class="identity-pill" :disabled="switching" title="切换演示身份">
              <span :class="badge">{{ statusText[role] }}</span>
              <span class="identity-name">{{ session.user.displayName }}</span>
              <span class="caret" aria-hidden="true"></span>
            </button>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item v-for="account in demoList" :key="account.username" :command="account.username"
                  :disabled="account.username === session.user.username">
                  <span class="identity-option">
                    <span class="badge" :class="'badge-' + (account.role || 'staff').toLowerCase()">{{ statusText[account.role] || account.role }}</span>
                    <span class="identity-option-name">{{ account.displayName }}</span>
                    <small>{{ account.username }}</small>
                  </span>
                </el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
          <div v-else class="identity-static">
            <span class="identity-name">{{ session.user.displayName }}</span>
            <span :class="badge">{{ statusText[role] }}</span>
          </div>
          <el-button text @click="logout">退出</el-button>
        </div>
      </header>
      <main class="content">
        <div class="page-head">
          <h1>{{ route.meta.title }}</h1>
          <div class="scope"><strong>数据范围</strong><span>{{ scopes[role] }}</span></div>
        </div>
        <RouterView :key="route.path" />
      </main>
    </div>
  </div>
</template>
