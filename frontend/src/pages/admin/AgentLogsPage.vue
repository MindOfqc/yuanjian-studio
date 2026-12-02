<template>
  <div class="agent-logs-page">
    <WorkspacePageHeader title="执行日志" subtitle="按记录时间和状态查询智能体执行及创作事件" />
    <div class="container">
      <a-card :bordered="false">
        <a-form :model="{ range, status }" layout="inline" class="filters" @finish="search">
          <a-form-item label="记录时间">
            <a-range-picker v-model:value="range" show-time format="YYYY-MM-DD HH:mm:ss" />
          </a-form-item>
          <a-form-item label="状态">
            <a-select v-model:value="status" style="width: 130px" :options="statuses" />
          </a-form-item>
          <a-form-item><a-button type="primary" html-type="submit">查询</a-button></a-form-item>
          <a-form-item><a-button @click="reset">重置</a-button></a-form-item>
        </a-form>
        <p class="hint">状态为记录自身状态；创作事件以 __event_ 开头，不计入监控成功率。</p>
        <a-table
          :columns="columns" :data-source="rows" :loading="loading" :pagination="pagination"
          :scroll="{ x: 1050 }" row-key="id" @change="changePage">
          <template #bodyCell="{ column, record }">
            <template v-if="column.dataIndex === 'status'">
              <a-tag :color="record.status === 'SUCCESS' ? 'green' : record.status === 'FAILED' ? 'red' : 'blue'">
                {{ statusLabels[record.status as keyof typeof statusLabels] || record.status }}
              </a-tag>
            </template>
            <template v-else-if="column.dataIndex === 'durationMs'">{{ record.durationMs == null ? '—' : `${record.durationMs} ms` }}</template>
            <template v-else-if="column.dataIndex === 'errorMessage'">{{ record.errorMessage || '—' }}</template>
          </template>
        </a-table>
      </a-card>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import type { Dayjs } from 'dayjs'
import { message } from 'ant-design-vue'
import WorkspacePageHeader from '@/components/WorkspacePageHeader.vue'
import request from '@/request'

type LogRow = { id: string | number; taskId: string; agentName: string; status: string; createTime: string; durationMs: number | null; errorMessage: string | null }
const rows = ref<LogRow[]>([])
const loading = ref(false)
const range = ref<[Dayjs, Dayjs] | null>(null)
const status = ref('')
const statusLabels = { SUCCESS: '成功', FAILED: '失败', RUNNING: '运行中' }
const statuses = [{ label: '全部', value: '' }, ...Object.entries(statusLabels).map(([value, label]) => ({ value, label }))]
const pagination = ref({ current: 1, pageSize: 20, total: 0, showSizeChanger: true })
const columns = [
  { title: '记录时间', dataIndex: 'createTime', width: 190 },
  { title: '任务 ID', dataIndex: 'taskId', width: 220, ellipsis: true },
  { title: '智能体 / 事件', dataIndex: 'agentName', width: 240, ellipsis: true },
  { title: '状态', dataIndex: 'status', width: 100 },
  { title: '耗时', dataIndex: 'durationMs', width: 110 },
  { title: '错误信息', dataIndex: 'errorMessage', ellipsis: true },
]

async function load() {
  loading.value = true
  try {
    const response = await request.get<{ data: { records: LogRow[]; totalRow: string | number } }>('/admin/agent-logs', {
      params: { page: pagination.value.current, pageSize: pagination.value.pageSize, status: status.value || undefined,
        startTime: range.value?.[0].format('YYYY-MM-DDTHH:mm:ss'), endTime: range.value?.[1].format('YYYY-MM-DDTHH:mm:ss') },
    })
    rows.value = response.data.data.records
    pagination.value.total = Number(response.data.data.totalRow)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '查询日志失败')
  } finally { loading.value = false }
}
function search() { pagination.value.current = 1; void load() }
function reset() { range.value = null; status.value = ''; search() }
function changePage(page: { current?: number; pageSize?: number }) {
  pagination.value.current = page.current || 1
  pagination.value.pageSize = page.pageSize || 20
  void load()
}
onMounted(load)
</script>

<style scoped>
.container { max-width: 1400px; margin: 0 auto; padding: 0 20px 40px; }
.filters { display: flex; flex-wrap: wrap; row-gap: 12px; }
.hint { color: var(--ink-muted); margin: 20px 0; }
@media (max-width: 768px) { .container { padding: 0 12px 24px; } }
</style>
