<template>
  <div>
    <div class="page-header">
      <div>
        <h2 class="page-title">串行格式转换队列</h2>
        <p class="page-subtitle">严格单线程串行执行（并发 = 1），转码成功后立即清理原始文件与临时目录</p>
      </div>
      <div style="display: flex; align-items: center; gap: 12px">
        <el-switch v-model="autoRefresh" active-text="每 5 秒自动刷新" />
        <el-button @click="loadTasks" :loading="loading">刷新队列</el-button>
      </div>
    </div>

    <el-card shadow="never">
      <el-table :data="tasks" v-loading="loading" stripe>
        <el-table-column prop="id" label="任务 ID" width="85" />
        <el-table-column prop="bookId" label="书籍 ID" width="85" />
        <el-table-column prop="taskType" label="任务类型" width="145" />
        <el-table-column label="转换方向" width="145">
          <template #default="{ row }">{{ row.sourceFormat }} → {{ row.targetFormat }}</template>
        </el-table-column>
        <el-table-column label="状态" width="105">
          <template #default="{ row }">
            <el-tag :type="statusType(row.status)" size="small">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="retryCount" label="重试" width="65" />
        <el-table-column prop="errorMessage" label="失败原因" min-width="220" show-overflow-tooltip />
        <el-table-column prop="finishedAt" label="完成时间" width="168" />
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'FAILED'"
              link
              type="primary"
              size="small"
              @click="openRetryDialog(row)"
            >
              重试
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="retryVisible" title="重试格式转换任务" width="440px">
      <el-form label-position="top">
        <el-form-item label="TXT 分章正则（仅 TXT 需要调整分章时填写，留空沿用原规则）">
          <el-input v-model="retryRegex" placeholder="如 ^第[0-9一二三四五六七八九十百千万]+[章回].*$" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="retryVisible = false">取消</el-button>
        <el-button type="primary" :loading="retrying" @click="confirmRetry">重新入队</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, onUnmounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { adminConvertApi } from '@/api'
import type { ConvertTaskItem, ConvertTaskStatus } from '@/types/api'

const loading = ref(false)
const autoRefresh = ref(true)
const tasks = ref<ConvertTaskItem[]>([])

const retryVisible = ref(false)
const retrying = ref(false)
const retryTaskId = ref<number | null>(null)
const retryRegex = ref('')
let timer: number | undefined

function statusType(status: ConvertTaskStatus): 'info' | 'warning' | 'success' | 'danger' {
  if (status === 'SUCCESS') return 'success'
  if (status === 'FAILED') return 'danger'
  if (status === 'RUNNING') return 'warning'
  return 'info'
}

async function loadTasks() {
  loading.value = true
  try {
    const res = await adminConvertApi.list({ page: 1, size: 30 })
    tasks.value = res.records
  } finally {
    loading.value = false
  }
}

function openRetryDialog(row: ConvertTaskItem) {
  retryTaskId.value = row.id
  retryRegex.value = row.chapterRegex || ''
  retryVisible.value = true
}

async function confirmRetry() {
  if (!retryTaskId.value) return
  retrying.value = true
  try {
    await adminConvertApi.retry(retryTaskId.value, retryRegex.value)
    ElMessage.success('任务已重新加入串行队列')
    retryVisible.value = false
    await loadTasks()
  } finally {
    retrying.value = false
  }
}

function syncTimer() {
  if (timer) {
    window.clearInterval(timer)
    timer = undefined
  }
  if (autoRefresh.value) {
    timer = window.setInterval(() => {
      const hasActive = tasks.value.some((t) => t.status === 'PENDING' || t.status === 'RUNNING')
      if (hasActive) {
        loadTasks()
      }
    }, 5000)
  }
}

watch(autoRefresh, syncTimer)

onMounted(() => {
  loadTasks()
  syncTimer()
})

onUnmounted(() => {
  if (timer) window.clearInterval(timer)
})
</script>
