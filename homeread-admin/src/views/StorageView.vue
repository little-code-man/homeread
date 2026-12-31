<template>
  <div>
    <div class="page-header">
      <div>
        <h2 class="page-title">存储监控与空间回收</h2>
        <p class="page-subtitle">转码自动清理原文件、删书物理释放磁盘、定期巡检清理孤儿文件与残留临时目录</p>
      </div>
      <el-button type="warning" :loading="cleaning" @click="handleCleanup">立即扫描清理孤儿/临时文件</el-button>
    </div>

    <el-alert
      v-if="lastCleanup"
      type="success"
      show-icon
      style="margin-bottom: 16px"
      :title="`本次巡检完成：清理临时目录 ${lastCleanup.deletedTmpDirs} 个、孤儿文件 ${lastCleanup.deletedOrphanFiles} 个，共计释放 ${formatBytes(lastCleanup.reclaimedBytes)}`"
    />

    <el-card shadow="never" v-loading="loading">
      <template v-if="overview">
        <el-alert
          v-if="overview.warning"
          title="ECS 磁盘使用率已达到预警水位（>= 80%），建议清理已读完书籍或执行空间回收"
          type="warning"
          show-icon
          style="margin-bottom: 16px"
        />
        <el-progress
          :percentage="overview.diskUsagePercent"
          :status="overview.warning ? 'warning' : 'success'"
          :stroke-width="18"
          style="margin-bottom: 20px"
        />
        <el-descriptions :column="2" border>
          <el-descriptions-item label="磁盘总容量">{{ formatBytes(overview.diskTotalBytes) }}</el-descriptions-item>
          <el-descriptions-item label="已用空间">{{ formatBytes(overview.diskUsedBytes) }}</el-descriptions-item>
          <el-descriptions-item label="正式电子书 (books/)">{{ formatBytes(overview.booksDirBytes) }}</el-descriptions-item>
          <el-descriptions-item label="封面缩略图 (covers/)">{{ formatBytes(overview.coversDirBytes) }}</el-descriptions-item>
          <el-descriptions-item label="Android 安装包 (apks/)">{{ formatBytes(overview.apksDirBytes) }}</el-descriptions-item>
          <el-descriptions-item label="待回收临时区 (tmp/)">{{ formatBytes(overview.tmpDirBytes) }}</el-descriptions-item>
        </el-descriptions>
      </template>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { adminStorageApi } from '@/api'
import { formatBytes } from '@/utils/request'
import type { StorageCleanupResult, StorageOverview } from '@/types/api'

const loading = ref(false)
const cleaning = ref(false)
const overview = ref<StorageOverview | null>(null)
const lastCleanup = ref<StorageCleanupResult | null>(null)

async function loadOverview() {
  loading.value = true
  try {
    overview.value = await adminStorageApi.overview()
  } finally {
    loading.value = false
  }
}

async function handleCleanup() {
  cleaning.value = true
  try {
    lastCleanup.value = await adminStorageApi.cleanup()
    ElMessage.success(`空间回收完成，共释放 ${formatBytes(lastCleanup.value.reclaimedBytes)}`)
    await loadOverview()
  } finally {
    cleaning.value = false
  }
}

onMounted(loadOverview)
</script>
