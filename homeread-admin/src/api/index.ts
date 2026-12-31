import { request } from '@/utils/request'
import type {
  AppReleaseItem,
  BookDeleteCheck,
  BookItem,
  BookUploadResponse,
  BookVisibility,
  CategoryItem,
  ConvertTaskItem,
  LoginResponse,
  PageResult,
  StorageCleanupResult,
  StorageOverview,
  UserItem,
  UserProfile
} from '@/types/api'

export const authApi = {
  login: (username: string, password: string) =>
    request<LoginResponse>({
      url: '/auth/login',
      method: 'POST',
      data: { username, password }
    }),
  me: () =>
    request<UserProfile>({
      url: '/auth/me',
      method: 'GET'
    }),
  updatePassword: (oldPassword: string, newPassword: string) =>
    request<void>({
      url: '/auth/password',
      method: 'PUT',
      data: { oldPassword, newPassword }
    })
}

export const categoryApi = {
  list: () =>
    request<CategoryItem[]>({
      url: '/categories',
      method: 'GET'
    }),
  create: (name: string, sortOrder = 100) =>
    request<CategoryItem>({
      url: '/admin/categories',
      method: 'POST',
      data: { name, sortOrder }
    }),
  remove: (id: number) =>
    request<void>({
      url: `/admin/categories/${id}`,
      method: 'DELETE'
    })
}

export const adminBookApi = {
  list: (params: {
    page?: number
    size?: number
    visibility?: BookVisibility | ''
    categoryId?: number | ''
    keyword?: string
  }) =>
    request<PageResult<BookItem>>({
      url: '/admin/books',
      method: 'GET',
      params: {
        page: params.page ?? 1,
        size: params.size ?? 20,
        visibility: params.visibility || undefined,
        categoryId: params.categoryId || undefined,
        keyword: params.keyword || undefined
      }
    }),
  upload: (
    file: File,
    options: { visibility: BookVisibility; categoryId?: number; chapterRegex?: string },
    onProgress?: (percent: number) => void
  ) => {
    const formData = new FormData()
    formData.append('file', file)
    return request<BookUploadResponse>({
      url: '/admin/books/upload',
      method: 'POST',
      params: {
        visibility: options.visibility,
        categoryId: options.categoryId || undefined,
        chapterRegex: options.chapterRegex || undefined
      },
      data: formData,
      timeout: 300000,
      onUploadProgress: (evt) => {
        if (onProgress && evt.total) {
          onProgress(Math.round((evt.loaded * 100) / evt.total))
        }
      }
    })
  },
  update: (
    id: number,
    data: {
      title: string
      author: string
      description?: string
      categoryId?: number | null
      tags?: string
      visibility: BookVisibility
    }
  ) =>
    request<BookItem>({
      url: `/admin/books/${id}`,
      method: 'PUT',
      data
    }),
  updateCover: (id: number, file: File) => {
    const formData = new FormData()
    formData.append('file', file)
    return request<BookItem>({
      url: `/admin/books/${id}/cover`,
      method: 'POST',
      data: formData
    })
  },
  convertPdfToEpub: (id: number) =>
    request<{ taskId: number }>({
      url: `/admin/books/${id}/to-epub`,
      method: 'POST'
    }),
  deleteCheck: (id: number) =>
    request<BookDeleteCheck>({
      url: `/admin/books/${id}/delete-check`,
      method: 'GET'
    }),
  remove: (id: number, preserveHistory = true) =>
    request<void>({
      url: `/admin/books/${id}`,
      method: 'DELETE',
      params: { preserveHistory }
    })
}

export const adminConvertApi = {
  list: (params: { page?: number; size?: number }) =>
    request<PageResult<ConvertTaskItem>>({
      url: '/admin/convert-tasks',
      method: 'GET',
      params
    }),
  retry: (id: number, chapterRegex?: string) =>
    request<void>({
      url: `/admin/convert-tasks/${id}/retry`,
      method: 'POST',
      params: { chapterRegex: chapterRegex || undefined }
    })
}

export const adminUserApi = {
  list: () =>
    request<UserItem[]>({
      url: '/admin/users',
      method: 'GET'
    }),
  create: (data: { username: string; nickname: string; password: string }) =>
    request<UserItem>({
      url: '/admin/users',
      method: 'POST',
      data
    }),
  toggleEnabled: (id: number, enabled: boolean) =>
    request<void>({
      url: `/admin/users/${id}/enabled`,
      method: 'PATCH',
      params: { enabled }
    }),
  resetPassword: (id: number, newPassword: string) =>
    request<void>({
      url: `/admin/users/${id}/reset-password`,
      method: 'POST',
      data: { newPassword }
    })
}

export const adminStorageApi = {
  overview: () =>
    request<StorageOverview>({
      url: '/admin/storage/overview',
      method: 'GET'
    }),
  cleanup: () =>
    request<StorageCleanupResult>({
      url: '/admin/storage/cleanup',
      method: 'POST'
    })
}

export const appReleaseApi = {
  latest: () =>
    request<AppReleaseItem | null>({
      url: '/app/latest',
      method: 'GET'
    }),
  publish: (
    file: File,
    meta: { versionCode: number; versionName: string; releaseNotes?: string; forceUpdate: boolean },
    onProgress?: (percent: number) => void
  ) => {
    const formData = new FormData()
    formData.append('file', file)
    return request<AppReleaseItem>({
      url: '/admin/app/releases',
      method: 'POST',
      params: {
        versionCode: meta.versionCode,
        versionName: meta.versionName,
        releaseNotes: meta.releaseNotes || undefined,
        forceUpdate: meta.forceUpdate
      },
      data: formData,
      timeout: 300000,
      onUploadProgress: (evt) => {
        if (onProgress && evt.total) {
          onProgress(Math.round((evt.loaded * 100) / evt.total))
        }
      }
    })
  }
}
