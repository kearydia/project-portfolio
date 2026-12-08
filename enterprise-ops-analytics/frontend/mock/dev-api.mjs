// 开发期样本接口：仅在环境变量 MOCK_API=1 时由 vite.config.js 挂载，用于无数据库时预览界面。
// 合计、均值与环比均由 months / ranking 行计算。

const months = [
  { month: '2026-07', count: 128, amount: 1842360 },
  { month: '2026-08', count: 141, amount: 2063480 },
  { month: '2026-09', count: 119, amount: 1704220 },
  { month: '2026-10', count: 156, amount: 2418900 },
  { month: '2026-11', count: 173, amount: 2765140 },
  { month: '2026-12', count: 64, amount: 964580 }
]
const round2 = (value) => Math.round(value * 100) / 100
const monthsView = months.map((row, index) => {
  const base = index === 0 ? null : months[index - 1].amount
  return { ...row, growthPercent: base ? round2(((row.amount - base) / base) * 100) : null }
})
const effective = {
  amount: months.reduce((sum, row) => sum + row.amount, 0),
  count: months.reduce((sum, row) => sum + row.count, 0)
}
const customerRanking = [
  { id: 41, name: '宁波兴达机电', amount: 1286400 },
  { id: 17, name: '杭州联衡电子', amount: 1043250 },
  { id: 52, name: '苏州锐驰精工', amount: 928760 },
  { id: 23, name: '无锡恒丰物流', amount: 775320 },
  { id: 36, name: '合肥博晟材料', amount: 642180 }
]
const employeeRanking = [
  { id: 6, name: '李思远', amount: 2418560 },
  { id: 9, name: '陈嘉宁', amount: 2106340 },
  { id: 2, name: '周敏', amount: 1874920 },
  { id: 11, name: '吴蔚', amount: 1562480 },
  { id: 14, name: '许文博', amount: 1208650 }
]
const latest = monthsView[monthsView.length - 1]
const metrics = {
  effectiveAmount: effective.amount,
  effectiveCount: effective.count,
  averageOrderAmount: round2(effective.amount / effective.count),
  latestMonth: latest.month,
  latestMonthGrowthPercent: latest.growthPercent,
  topCustomerSharePercent: round2((customerRanking[0].amount / effective.amount) * 100),
  pendingCount: 23,
  returningCount: 7,
  topPlatformSharePercent: 38.4
}
const insights = [
  { level: 'warn', title: '12 月进度落后于 11 月同期', detail: '截至 12 月 4 日成交 964,580.00 元、64 笔，为 11 月全月 2,765,140.00 元的 34.9%。' },
  { level: 'good', title: '10 月环比 +41.94%', detail: '10 月有效销售额 2,418,900.00 元，较 9 月 1,704,220.00 元增加 714,680.00 元。' },
  { level: 'info', title: '头部客户占比 10.94%', detail: '宁波兴达机电近 6 个月贡献 1,286,400.00 元，占有效销售额 11,758,680.00 元的 10.94%。' },
  { level: 'warn', title: '30 笔订单仍在途', detail: '未完成 23 笔、待返回 7 笔，建议优先催办业务日期早于 11 月 19 日的订单。' }
]
const departments = [{ id: 1, name: '华东销售部' }, { id: 2, name: '华南销售部' }, { id: 3, name: '渠道部' }]
const platforms = [{ id: 1, name: '天猫旗舰店' }, { id: 2, name: '京东自营' }, { id: 3, name: '抖音商城' }]
const employees = employeeRanking.map((row, index) => ({
  id: row.id, name: row.name, status: 'ACTIVE', departmentName: departments[index % 3].name
}))
const orderRows = [
  ['HK-20261204-0063', '2026-12-04', '宁波兴达机电', '李思远', '华东销售部', '天猫旗舰店', 48620, 'COMPLETED'],
  ['HK-20261204-0062', '2026-12-04', '苏州锐驰精工', '陈嘉宁', '渠道部', null, 31240, 'PENDING'],
  ['HK-20261203-0061', '2026-12-03', '杭州联衡电子', '周敏', '华东销售部', '京东自营', 72580, 'COMPLETED'],
  ['HK-20261203-0060', '2026-12-03', '无锡恒丰物流', '吴蔚', '华南销售部', '抖音商城', 15960, 'RETURNING'],
  ['HK-20261202-0059', '2026-12-02', '合肥博晟材料', '许文博', '渠道部', '天猫旗舰店', 26430, 'COMPLETED'],
  ['HK-20261202-0058', '2026-12-02', '宁波兴达机电', '李思远', '华东销售部', null, 54170, 'COMPLETED'],
  ['HK-20261201-0057', '2026-12-01', '温州捷元紧固件', '陈嘉宁', '渠道部', '京东自营', 19480, 'VOID'],
  ['HK-20261201-0056', '2026-12-01', '杭州联衡电子', '周敏', '华东销售部', '天猫旗舰店', 63250, 'COMPLETED'],
  ['HK-20261130-0055', '2026-11-30', '苏州锐驰精工', '吴蔚', '华南销售部', '抖音商城', 38710, 'COMPLETED'],
  ['HK-20261130-0054', '2026-11-30', '徐州永泰重工', '许文博', '渠道部', null, 44920, 'PENDING']
].map(([orderNo, businessDate, customerName, employeeName, departmentName, platformName, totalAmount, status], index) => ({
  id: 63 - index, version: 1, orderNo, businessDate, customerName, employeeName, departmentName, platformName, totalAmount, status
}))

const user = { id: 2, username: 'course-admin', displayName: '周敏', role: 'OWNER' }
const session = () => ({ user, csrfToken: 'dev-mock-token' })
const routes = {
  '/auth/me': session,
  '/auth/csrf': session,
  '/auth/login': session,
  '/auth/demo-switch': session,
  '/auth/logout': () => null,
  '/auth/demo-accounts': () => [
    { username: 'course-admin', displayName: '周敏', role: 'OWNER' },
    { username: 'manager-east', displayName: '李思远', role: 'MANAGER' },
    { username: 'staff-wu', displayName: '吴蔚', role: 'STAFF' }
  ],
  '/departments/options': () => departments,
  '/platforms/options': () => platforms,
  '/stats/overview': () => ({ effective, months: monthsView, customerRanking, employeeRanking }),
  '/ai/insights': () => ({ engine: 'local', range: '2026-07 至 2026-12', metrics, insights }),
  '/orders': () => ({ list: orderRows, total: 781, effectiveTotal: effective.amount, effectiveCount: effective.count }),
  '/employees': () => ({ list: employees, total: employees.length }),
  '/customers': () => ({ list: customerRanking.map((row) => ({ id: row.id, name: row.name, enabled: true })), total: 5 }),
  '/products': () => ({ list: [], total: 0 })
}

export function mockApi() {
  return {
    name: 'dev-mock-api',
    apply: 'serve',
    configureServer(server) {
      server.middlewares.use('/api', (request, response, next) => {
        const handler = routes[request.url.split('?')[0].replace(/\/$/, '')]
        if (!handler) return next()
        response.setHeader('Content-Type', 'application/json; charset=utf-8')
        response.end(JSON.stringify({ code: 0, message: 'ok', data: handler(), fieldErrors: {} }))
      })
    }
  }
}
