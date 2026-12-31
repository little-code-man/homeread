import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { tokenStorage } from '@/utils/request'

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/LoginView.vue'),
    meta: { public: true }
  },
  {
    path: '/',
    component: () => import('@/layout/AdminLayout.vue'),
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/DashboardView.vue'),
        meta: { title: '系统概览' }
      },
      {
        path: 'books',
        name: 'Books',
        component: () => import('@/views/BooksView.vue'),
        meta: { title: '书库与上传' }
      },
      {
        path: 'convert-queue',
        name: 'ConvertQueue',
        component: () => import('@/views/ConvertQueueView.vue'),
        meta: { title: '串行转码队列' }
      },
      {
        path: 'users',
        name: 'Users',
        component: () => import('@/views/UsersView.vue'),
        meta: { title: '家人账号' }
      },
      {
        path: 'storage',
        name: 'Storage',
        component: () => import('@/views/StorageView.vue'),
        meta: { title: '空间与回收' }
      },
      {
        path: 'app-release',
        name: 'AppRelease',
        component: () => import('@/views/AppReleaseView.vue'),
        meta: { title: 'App 版本发布' }
      }
    ]
  }
]

const router = createRouter({
  history: createWebHistory('/admin/'),
  routes
})

router.beforeEach((to) => {
  const hasToken = Boolean(tokenStorage.getAccessToken())
  if (!to.meta.public && !hasToken) {
    return { path: '/login' }
  }
  if (to.path === '/login' && hasToken) {
    return { path: '/dashboard' }
  }
  return true
})

export default router
