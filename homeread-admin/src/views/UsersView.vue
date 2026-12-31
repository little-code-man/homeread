<template>
  <div>
    <div class="page-header">
      <div>
        <h2 class="page-title">家人账号管理</h2>
        <p class="page-subtitle">封闭私享书库，由管理员直接创建家人登录账号</p>
      </div>
      <el-button type="primary" @click="dialogVisible = true">新增家人账号</el-button>
    </div>

    <el-card shadow="never">
      <el-table :data="users" v-loading="loading" stripe>
        <el-table-column prop="id" label="ID" width="70" />
        <el-table-column prop="username" label="登录账号" width="150" />
        <el-table-column prop="nickname" label="家人昵称" width="150" />
        <el-table-column label="角色" width="105">
          <template #default="{ row }">
            <el-tag :type="row.role === 'ADMIN' ? 'warning' : 'primary'" size="small">
              {{ row.role === 'ADMIN' ? '管理员' : '家庭成员' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="95">
          <template #default="{ row }">
            <el-switch
              :model-value="row.enabled"
              :disabled="row.role === 'ADMIN'"
              @change="(val: string | number | boolean) => handleToggle(row.id, Boolean(val))"
            />
          </template>
        </el-table-column>
        <el-table-column prop="lastActiveAt" label="最近活跃" width="170" />
        <el-table-column prop="createdAt" label="创建时间" width="170" />
        <el-table-column label="操作" width="120" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openResetDialog(row)">重置密码</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" title="新增家人账号" width="420px">
      <el-form :model="createForm" label-width="84px">
        <el-form-item label="登录账号">
          <el-input v-model="createForm.username" placeholder="如 mom / dad" />
        </el-form-item>
        <el-form-item label="展示昵称">
          <el-input v-model="createForm.nickname" placeholder="如 妈妈" />
        </el-form-item>
        <el-form-item label="初始密码">
          <el-input v-model="createForm.password" type="password" show-password placeholder="至少 6 位" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="handleCreate">确定创建</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="resetVisible" :title="`重置密码：${resetTargetName}`" width="400px">
      <el-form label-position="top">
        <el-form-item label="输入新密码（6~64 位）">
          <el-input v-model="resetNewPassword" type="password" show-password />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="resetVisible = false">取消</el-button>
        <el-button type="primary" :loading="resetting" @click="confirmReset">确认重置</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { adminUserApi } from '@/api'
import type { UserItem } from '@/types/api'

const loading = ref(false)
const creating = ref(false)
const dialogVisible = ref(false)
const users = ref<UserItem[]>([])

const resetVisible = ref(false)
const resetting = ref(false)
const resetTargetId = ref<number | null>(null)
const resetTargetName = ref('')
const resetNewPassword = ref('')

const createForm = reactive({
  username: '',
  nickname: '',
  password: ''
})

async function loadUsers() {
  loading.value = true
  try {
    users.value = await adminUserApi.list()
  } finally {
    loading.value = false
  }
}

async function handleCreate() {
  creating.value = true
  try {
    await adminUserApi.create({ ...createForm })
    ElMessage.success('家人账号创建成功')
    dialogVisible.value = false
    createForm.username = ''
    createForm.nickname = ''
    createForm.password = ''
    await loadUsers()
  } finally {
    creating.value = false
  }
}

async function handleToggle(id: number, enabled: boolean) {
  await adminUserApi.toggleEnabled(id, enabled)
  ElMessage.success(enabled ? '已启用账号' : '已禁用账号')
  await loadUsers()
}

function openResetDialog(row: UserItem) {
  resetTargetId.value = row.id
  resetTargetName.value = `${row.nickname} (${row.username})`
  resetNewPassword.value = ''
  resetVisible.value = true
}

async function confirmReset() {
  if (!resetTargetId.value || resetNewPassword.value.length < 6) {
    ElMessage.warning('新密码至少需要 6 位')
    return
  }
  resetting.value = true
  try {
    await adminUserApi.resetPassword(resetTargetId.value, resetNewPassword.value)
    ElMessage.success('密码重置成功')
    resetVisible.value = false
  } finally {
    resetting.value = false
  }
}

onMounted(loadUsers)
</script>
