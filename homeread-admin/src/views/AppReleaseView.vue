<template>
  <div>
    <div class="page-header">
      <div>
        <h2 class="page-title">Android App 版本发布</h2>
        <p class="page-subtitle">上传新版 APK 后，家人手机 App 打开即可自动检测并一键升级（旧版 APK 自动清理省盘）</p>
      </div>
      <el-button type="primary" @click="openPublishDialog">发布新版 APK</el-button>
    </div>

    <el-card shadow="never" v-loading="loading">
      <el-descriptions v-if="latest" title="当前线上最新版本" :column="2" border>
        <el-descriptions-item label="版本号">{{ latest.versionName }} (code: {{ latest.versionCode }})</el-descriptions-item>
        <el-descriptions-item label="安装包体积">{{ formatBytes(latest.apkSize) }}</el-descriptions-item>
        <el-descriptions-item label="SHA-256">{{ latest.apkSha256 }}</el-descriptions-item>
        <el-descriptions-item label="发布时间">{{ latest.createdAt }}</el-descriptions-item>
        <el-descriptions-item label="强制更新">{{ latest.forceUpdate ? '是' : '否' }}</el-descriptions-item>
        <el-descriptions-item label="更新说明">{{ latest.releaseNotes || '无' }}</el-descriptions-item>
      </el-descriptions>
      <el-empty v-else description="暂未发布过 Android APK 版本" />
    </el-card>

    <el-dialog v-model="publishVisible" title="上传发布新版 Android APK" width="480px">
      <el-form :model="form" label-width="96px">
        <el-form-item label="VersionCode">
          <el-input-number v-model="form.versionCode" :min="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="版本号名称">
          <el-input v-model="form.versionName" placeholder="如 1.0.0" />
        </el-form-item>
        <el-form-item label="强制更新">
          <el-switch v-model="form.forceUpdate" />
        </el-form-item>
        <el-form-item label="更新日志">
          <el-input v-model="form.releaseNotes" type="textarea" :rows="3" placeholder="向家人说明本次优化了什么" />
        </el-form-item>
        <el-form-item label="APK 文件">
          <input type="file" accept=".apk" @change="handleApkSelect" />
        </el-form-item>
      </el-form>
      <el-progress v-if="publishing" :percentage="uploadPercent" style="margin-top: 8px" />
      <template #footer>
        <el-button @click="publishVisible = false" :disabled="publishing">取消</el-button>
        <el-button type="primary" :loading="publishing" @click="submitPublish">上传并发布</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { appReleaseApi } from '@/api'
import { formatBytes } from '@/utils/request'
import type { AppReleaseItem } from '@/types/api'

const loading = ref(false)
const latest = ref<AppReleaseItem | null>(null)
const publishVisible = ref(false)
const publishing = ref(false)
const uploadPercent = ref(0)
const selectedApk = ref<File | null>(null)

const form = reactive({
  versionCode: 1,
  versionName: '1.0.0',
  releaseNotes: '',
  forceUpdate: false
})

async function loadLatest() {
  loading.value = true
  try {
    latest.value = await appReleaseApi.latest()
  } finally {
    loading.value = false
  }
}

function openPublishDialog() {
  form.versionCode = (latest.value?.versionCode ?? 0) + 1
  form.versionName = ''
  form.releaseNotes = ''
  form.forceUpdate = false
  selectedApk.value = null
  uploadPercent.value = 0
  publishVisible.value = true
}

function handleApkSelect(evt: Event) {
  const input = evt.target as HTMLInputElement
  selectedApk.value = input.files?.[0] ?? null
}

async function submitPublish() {
  if (!selectedApk.value || !form.versionName.trim()) {
    ElMessage.warning('请填写版本号并选择 .apk 文件')
    return
  }
  publishing.value = true
  try {
    await appReleaseApi.publish(selectedApk.value, { ...form }, (p) => {
      uploadPercent.value = p
    })
    ElMessage.success('新版 APK 发布成功，旧安装包空间已自动回收')
    publishVisible.value = false
    await loadLatest()
  } finally {
    publishing.value = false
  }
}

onMounted(loadLatest)
</script>
