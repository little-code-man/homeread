<template>
  <div class="login-page">
    <el-card class="login-card" shadow="hover">
      <div class="login-header">
        <el-icon :size="32" color="#2563eb"><Reading /></el-icon>
        <h1>家阅 HomeRead</h1>
        <p>家庭私享书库管理员后台</p>
      </div>
      <el-form :model="form" label-position="top" @submit.prevent="handleSubmit">
        <el-form-item label="管理员账号">
          <el-input v-model="form.username" placeholder="请输入账号（默认 admin）" size="large" />
        </el-form-item>
        <el-form-item label="密码">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            placeholder="请输入密码"
            size="large"
          />
        </el-form-item>
        <el-button
          type="primary"
          size="large"
          :loading="loading"
          native-type="submit"
          style="width: 100%; margin-top: 8px"
        >
          登录管理后台
        </el-button>
      </el-form>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const authStore = useAuthStore()
const loading = ref(false)

const form = reactive({
  username: 'admin',
  password: ''
})

async function handleSubmit() {
  if (!form.username || !form.password) {
    ElMessage.warning('请输入账号和密码')
    return
  }
  loading.value = true
  try {
    await authStore.login(form.username, form.password)
    ElMessage.success('登录成功')
    router.push('/dashboard')
  } catch (err) {
    if (err instanceof Error && err.message.includes('仅管理员')) {
      ElMessage.error(err.message)
    }
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.login-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  background: linear-gradient(135deg, #f1f5f9 0%, #e2e8f0 100%);
}

.login-card {
  width: 390px;
  border-radius: 12px;
}

.login-header {
  text-align: center;
  margin-bottom: 24px;
}

.login-header h1 {
  margin: 10px 0 4px;
  font-size: 22px;
}

.login-header p {
  margin: 0;
  font-size: 13px;
  color: var(--hr-text-secondary);
}
</style>
