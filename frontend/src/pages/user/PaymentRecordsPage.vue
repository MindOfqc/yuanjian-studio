<template>
  <main class="records-page">
    <div class="records-container">
      <header class="page-heading">
        <div><p class="eyebrow">ACCOUNT / ORDERS</p><h1>支付记录</h1><p>查看您的会员订单和支付状态。</p></div>
        <RouterLink to="/vip" class="vip-link">查看会员权益 →</RouterLink>
      </header>
      <section class="records-card" aria-label="历史订单">
        <div class="card-heading"><h2>历史订单</h2><span v-if="!loading && !error">{{ records.length }} 笔</span></div>
        <div v-if="loading" class="state" role="status">正在加载支付记录…</div>
        <div v-else-if="error" class="state" role="alert"><p>{{ error }}</p><button type="button" @click="loadRecords">重新加载</button></div>
        <div v-else-if="!records.length" class="state"><p>暂无支付记录</p><RouterLink to="/vip">了解会员权益</RouterLink></div>
        <div v-else class="order-list">
          <article v-for="record in records" :key="record.id" class="order">
            <div class="order-main"><strong>{{ record.description || '会员订单' }}</strong><span>订单号 {{ record.id }}</span><span>创建时间 {{ formatDate(record.createTime) }}</span></div>
            <div class="order-details"><strong>{{ formatAmount(record.amount, record.currency) }}</strong><span :class="['status', statusClass(record.status)]">{{ statusText(record.status) }}</span><span v-if="record.status === 'REFUNDED' && record.refundTime">退款时间 {{ formatDate(record.refundTime) }}</span></div>
          </article>
        </div>
      </section>
      <p class="note">待支付订单显示创建时的价格；支付成功后显示优惠后的实付金额。</p>
    </div>
  </main>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { getPaymentRecords } from '@/api/paymentController'

const records = ref<API.PaymentRecord[]>([])
const loading = ref(true)
const error = ref('')
async function loadRecords() {
  loading.value = true
  error.value = ''
  try {
    const response = await getPaymentRecords()
    if (response.data.code !== 0) throw new Error(response.data.message || '加载失败')
    records.value = response.data.data || []
  } catch {
    error.value = '支付记录加载失败，请稍后重试。'
  } finally { loading.value = false }
}
function formatDate(value?: string) {
  if (!value) return '—'
  const date = new Date(value)
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString('zh-CN', { hour12: false })
}
function formatAmount(amount?: number, currency?: string) {
  if (amount == null) return '—'
  const code = (currency || 'USD').toUpperCase()
  try { return new Intl.NumberFormat('zh-CN', { style: 'currency', currency: code }).format(amount) }
  catch { return `${code} ${amount.toFixed(2)}` }
}
function statusText(status?: string) {
  return ({ PENDING: '待支付', SUCCEEDED: '支付成功', FAILED: '支付失败', REFUNDED: '已退款' } as Record<string, string>)[status || ''] || status || '未知状态'
}
function statusClass(status?: string) { return status === 'SUCCEEDED' ? 'success' : status === 'FAILED' ? 'failed' : '' }
onMounted(loadRecords)
</script>

<style scoped>
.records-page { min-height: 70vh; padding: 64px 24px 90px; background: var(--paper, #f7f5ee); color: var(--ink-deep, #203b38); }
.records-container { max-width: 980px; margin: 0 auto; }
.page-heading { display: flex; justify-content: space-between; align-items: flex-end; gap: 20px; margin-bottom: 32px; }
.eyebrow { color: #54756c; font-size: 12px; letter-spacing: .16em; font-weight: 600; }
h1 { margin: 8px 0; font-size: 36px; } .page-heading p:last-child, .note { color: #5e706a; }
.vip-link, .state a { color: #356d5c; font-weight: 600; }
.records-card { background: #fff; border: 1px solid #e1e8e2; border-radius: 16px; overflow: hidden; box-shadow: 0 12px 32px rgba(32,59,56,.05); }
.card-heading { display: flex; align-items: center; justify-content: space-between; padding: 22px 28px; border-bottom: 1px solid #e7ece8; color: #5e706a; }
h2 { margin: 0; color: #203b38; font-size: 18px; }.order { display: flex; justify-content: space-between; gap: 24px; padding: 24px 28px; border-bottom: 1px solid #eef1ee; }.order:last-child { border-bottom: 0; }
.order-main, .order-details { display: flex; flex-direction: column; gap: 8px; }.order-main span, .order-details span:not(.status) { color: #61736c; font-size: 13px; }.order-details { align-items: flex-end; text-align: right; }.order-details strong { font-size: 20px; }
.status { padding: 4px 10px; border-radius: 20px; background: #f3f1e8; color: #775b23; font-size: 13px; }.status.success { color: #24634d; background: #e9f4ed; }.status.failed { color: #a03a36; background: #faeeee; }
.state { text-align: center; padding: 60px 20px; color: #61736c; }.state button { border: 0; background: transparent; color: #356d5c; cursor: pointer; text-decoration: underline; }.note { margin-top: 18px; font-size: 13px; }
@media (max-width: 600px) { .records-page { padding: 40px 16px 60px; }.page-heading { align-items: flex-start; flex-direction: column; } h1 { font-size: 30px; }.card-heading, .order { padding: 20px; }.order { flex-wrap: wrap; }.order-details { align-items: flex-start; text-align: left; } }
</style>
