<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { demoAccounts, demoSwitch, signIn, statusText } from '../api.js'

const router = useRouter()
const form = reactive({ username: '', password: '' })
const busy = ref(false), problem = ref(''), demoList = ref([]), switching = ref('')
const abilities = [
  { role: 'STAFF', name: '收货专员', desc: '录入本人经办的销售订单，维护本人负责的客户档案，查看近 6 个月个人业绩。' },
  { role: 'MANAGER', name: '部门负责人', desc: '查看本部门订单与业绩统计、员工业绩排行，维护部门客户与员工档案。' },
  { role: 'OWNER', name: '老板', desc: '全部获授权业务数据，部门、账号与角色、数据维护及操作日志管理。' }
]
onMounted(async () => { demoList.value = await demoAccounts() })
async function submit() {
  if (busy.value) return
  if (!form.username.trim() || !form.password) { problem.value = '请输入账号与密码'; return }
  busy.value = true
  problem.value = ''
  try { await signIn(form.username.trim(), form.password); router.replace('/') }
  catch (error) { problem.value = error.message }
  finally { form.password = ''; busy.value = false }
}
async function useDemo(account) {
  if (switching.value) return
  switching.value = account.username
  problem.value = ''
  try { await demoSwitch(account.username); router.replace('/') }
  catch (error) { problem.value = error.message; switching.value = '' }
}
</script>

<template>
  <main class="login-shell">
    <section class="login-brand">
      <div class="login-mark">企</div>
      <h1>企业运营<br>数据分析系统</h1>
      <p class="login-slogan">订单、客户、员工与经营统计，都在同一个工作台里理清。</p>
      <div class="role-briefs">
        <div v-for="item in abilities" :key="item.role" class="role-brief">
          <strong><span class="badge" :class="'badge-' + item.role.toLowerCase()">{{ item.name }}</span></strong>
          <p>{{ item.desc }}</p>
        </div>
      </div>
    </section>
    <section class="login-panel">
      <form class="login-form" @submit.prevent="submit">
        <h2>登录工作台</h2>
        <p class="login-sub">使用分配给你的账号密码进入系统</p>
        <label for="login-account">账号</label>
        <el-input id="login-account" v-model="form.username" size="large" autocomplete="username" maxlength="40" placeholder="输入应用账号" />
        <label for="login-password">密码</label>
        <el-input id="login-password" v-model="form.password" size="large" type="password" autocomplete="current-password" placeholder="输入密码" show-password />
        <p v-if="problem" role="alert" class="problem">{{ problem }}</p>
        <el-button type="primary" size="large" native-type="submit" :loading="busy">登录</el-button>
        <div v-if="demoList.length" class="demo-block">
          <div class="demo-title">演示身份</div>
          <p class="demo-hint">无需密码，点击任一角色即可进入对应视角</p>
          <div class="demo-grid">
            <button v-for="account in demoList" :key="account.username" type="button" class="demo-card"
              :disabled="!!switching" @click="useDemo(account)">
              <span class="badge" :class="'badge-' + (account.role || 'staff').toLowerCase()">{{ statusText[account.role] || account.role }}</span>
              <strong>{{ account.displayName }}</strong>
              <small>{{ switching === account.username ? '切换中…' : account.username }}</small>
            </button>
          </div>
        </div>
      </form>
    </section>
  </main>
</template>