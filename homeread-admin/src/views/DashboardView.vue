<template>
  <div>
    <div class="page-header">
      <div>
        <h2 class="page-title">系统概览</h2>
        <p class="page-subtitle">阿里云 ECS 2核 2G 家庭私享电子书平台运行状态</p>
      </div>
      <el-button @click="loadData" :loading="loading">刷新数据</el-button>
    </div>

    <el-row :gutter="16" style="margin-bottom: 16px">
      <el-col :span="6">
        <el-card shadow="never">
          <el-statistic title="书库总计" :value="bookTotal" suffix="本" />
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never">
          <el-statistic title="家庭账号" :value="userTotal" suffix="人" />
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never">
          <el-statistic title="转码任务记录" :value="taskTotal" suffix="条" />
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="never">
          <el-statistic
            title="ECS 磁盘使用率"
            :value="storage?.diskUsagePercent ?? 0"
            :precision="1"
            suffix="%"
          />
        </el-card>
      </el-col>
    </el-row>

    <el-card shadow="never">
      <template #header>
        <span>书库目录占用详情</span>
      </template>
      <el-descriptions :column="2" border v-if="storage">
        <el-descriptions-item label="磁盘总容量">{{ formatBytes(storage.diskTotalBytes) }}</el-descriptions-item>
        <el-descriptions-item label="磁盘剩余可用">{{ formatBytes(storage.diskUsableBytes) }}</el-descriptions-item>
        <el-descriptions-item label="正式书库 (books/)">{{ formatBytes(storage.booksDirBytes) }}</el-descriptions-item>
        <el-descriptions-item label="封面缓存 (covers/)">{{ formatBytes(storage.coversDirBytes) }}</el-descriptions-item>
        <el-descriptions-item label="App 安装包 (apks/)">{{ formatBytes(storage.apksDirBytes) }}</el-descriptions-item>
        <el-descriptions-item label="待回收临时区 (tmp/)">{{ formatBytes(storage.tmpDirBytes) }}</el-descriptions-item>
      </el-descriptions>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { adminBookApi, adminConvertApi, adminStorageApi, adminUserApi } from '@/api'
import { formatBytes } from '@/utils/request'
import type { StorageOverview } from '@/types/api'

const loading = ref(false)
const bookTotal = ref(0)
const userTotal = ref(0)
const taskTotal = ref(0)
const storage = ref<StorageOverview | null>(null)

async function loadData() {
  loading.value = true
  try {
    const [books, users, tasks, disk] = await Promise.all([
      adminBookApi.list({ page: 1, size: 1 }),
      adminUserApi.list(),
      adminConvertApi.list({ page: 1, size: 1 }),
      adminStorageApi.overview()
    ])
    bookTotal.value = books.total
    userTotal.value = users.length
    taskTotal.value = tasks.total
    storage.value = disk
  } finally {
    loading.value = false
  }
}

onMounted(loadData)
</script>
