<template>
  <main class="not-found-page">
    <div class="not-found-card">
      <div class="code">404</div>
      <h1>页面不存在</h1>
      <p>你访问的地址可能已失效，或尚未开放。</p>
      <div class="actions">
        <a-button type="primary" size="large" @click="goHome">返回首页</a-button>
        <a-button size="large" @click="goCreate">去创作</a-button>
      </div>
    </div>
  </main>
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router'

const router = useRouter()
const goHome = () => router.replace('/')
const goCreate = () => router.replace('/create')
</script>

<style scoped>
.not-found-page {
  min-height: 70vh;
  display: grid;
  place-items: center;
  padding: 88px 24px 48px;
  background: var(--paper-warm, #f7f5ee);
}
.not-found-card {
  text-align: center;
  max-width: 420px;
}
.code {
  font-size: 72px;
  font-weight: 700;
  letter-spacing: -0.04em;
  color: var(--mountain-green, #456f64);
  line-height: 1;
}
.not-found-card h1 {
  margin: 16px 0 8px;
  font-family: var(--font-display);
  font-size: 32px;
  color: var(--ink-deep, #203b38);
}
.not-found-card p {
  color: var(--ink-muted, #6b7280);
  margin: 0 0 28px;
}
.actions {
  display: flex;
  gap: 12px;
  justify-content: center;
}
</style>
