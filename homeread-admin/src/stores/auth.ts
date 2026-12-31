import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { authApi } from '@/api'
import { tokenStorage } from '@/utils/request'
import type { UserProfile } from '@/types/api'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<UserProfile | null>(null)
  const accessToken = ref<string | null>(tokenStorage.getAccessToken())

  const isAuthenticated = computed(() => Boolean(accessToken.value))

  async function login(username: string, password: string) {
    const res = await authApi.login(username, password)
    if (res.user.role !== 'ADMIN') {
      throw new Error('仅管理员账号可登录 Web 管理后台')
    }
    accessToken.value = res.accessToken
    user.value = res.user
    tokenStorage.setTokens(res.accessToken, res.refreshToken)
  }

  async function fetchProfile() {
    if (!accessToken.value) return
    user.value = await authApi.me()
  }

  function logout() {
    accessToken.value = null
    user.value = null
    tokenStorage.clear()
  }

  return {
    user,
    accessToken,
    isAuthenticated,
    login,
    fetchProfile,
    logout
  }
})
