<template>
  <el-container class="admin-shell">
    <el-aside width="220px" class="admin-aside">
      <div class="brand">
        <el-icon :size="22"><Reading /></el-icon>
        <span>家阅 HomeRead</span>
      </div>
      <el-menu
        :default-active="route.path"
        router
        background-color="#1e293b"
        text-color="#cbd5e1"
        active-text-color="#60a5fa"
        class="aside-menu"
      >
        <el-menu-item index="/dashboard">
          <el-icon><Odometer /></el-icon>
          <span>系统概览</span>
        </el-menu-item>
        <el-menu-item index="/books">
          <el-icon><Notebook /></el-icon>
          <span>书库与上传</span>
        </el-menu-item>
        <el-menu-item index="/convert-queue">
          <el-icon><Refresh /></el-icon>
          <span>串行转码队列</span>
        </el-menu-item>
        <el-menu-item index="/users">
          <el-icon><User /></el-icon>
          <span>家人账号</span>
        </el-menu-item>
        <el-menu-item index="/storage">
          <el-icon><Delete /></el-icon>
          <span>空间与回收</span>
        </el-menu-item>
        <el-menu-item index="/app-release">
          <el-icon><Cellphone /></el-icon>
          <span>App 版本发布</span>
        </el-menu-item>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="admin-header">
        <span class="header-title">{{ route.meta.title || '管理后台' }}</span>
        <div class="header-actions">
          <span class="user-badge">{{ authStore.user?.nickname || '管理员' }}</span>
          <el-button link type="danger" @click="handleLogout">退出登录</el-button>
        </div>
      </el-header>

      <el-main class="admin-main">
        <router-view />
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()

onMounted(() => {
  if (!authStore.user) {
    authStore.fetchProfile().catch(() => {})
  }
})

function handleLogout() {
  authStore.logout()
  router.push('/login')
}
</script>

<style scoped>
.admin-shell {
  height: 100vh;
}

.admin-aside {
  background-color: var(--hr-sidebar-bg);
  color: #fff;
  display: flex;
  flex-direction: column;
}

.brand {
  height: 56px;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 20px;
  font-size: 17px;
  font-weight: 600;
  border-bottom: 1px solid rgba(255, 255, 255, 0.08);
}

.aside-menu {
  border-right: none;
  flex: 1;
}

.admin-header {
  height: 56px;
  background-color: #fff;
  border-bottom: 1px solid var(--hr-border);
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 24px;
}

.header-title {
  font-size: 16px;
  font-weight: 600;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 16px;
}

.user-badge {
  font-size: 14px;
  color: var(--hr-text-secondary);
}

.admin-main {
  padding: 20px 24px;
  overflow-y: auto;
}
</style>
