export interface ApiResponse<T> {
  code: number
  message: string
  data: T
  timestamp: number
}

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}

export type UserRole = 'ADMIN' | 'MEMBER'
export type BookVisibility = 'FAMILY' | 'ADMIN_ONLY'
export type BookFormat = 'EPUB' | 'PDF' | 'MOBI' | 'AZW3' | 'TXT'
export type BookStatus = 'PROCESSING' | 'READY' | 'FAILED'
export type ConvertTaskStatus = 'PENDING' | 'RUNNING' | 'SUCCESS' | 'FAILED'

export interface UserProfile {
  id: number
  username: string
  nickname: string
  role: UserRole
}

export interface LoginResponse {
  accessToken: string
  refreshToken: string
  expiresIn: number
  user: UserProfile
}

export interface UserItem {
  id: number
  username: string
  nickname: string
  role: UserRole
  enabled: boolean
  lastActiveAt?: string
  createdAt: string
}

export interface CategoryItem {
  id: number
  name: string
  sortOrder: number
}

export interface BookItem {
  id: number
  bookUuid: string
  title: string
  author: string
  description?: string
  categoryId?: number
  tags?: string
  originalFormat: BookFormat
  targetFormat: BookFormat
  fileSize: number
  coverPath?: string
  pageCount: number
  wordCount: number
  visibility: BookVisibility
  status: BookStatus
  errorMessage?: string
  createdAt: string
}

export interface BookUploadResponse {
  bookId: number
  taskId: number
  title: string
  originalFormat: BookFormat
  targetFormat: BookFormat
  status: BookStatus
}

export interface ActiveReaderInfo {
  userId: number
  nickname: string
  progressPercent: number
  lastReadAt?: string
}

export interface BookDeleteCheck {
  bookId: number
  title: string
  fileSize: number
  activeReaders: ActiveReaderInfo[]
}

export interface ConvertTaskItem {
  id: number
  bookId: number
  taskType: string
  sourceFormat: BookFormat
  targetFormat: BookFormat
  chapterRegex?: string
  status: ConvertTaskStatus
  retryCount: number
  errorMessage?: string
  startedAt?: string
  finishedAt?: string
  createdAt: string
}

export interface StorageOverview {
  diskTotalBytes: number
  diskUsableBytes: number
  diskUsedBytes: number
  diskUsagePercent: number
  warning: boolean
  booksDirBytes: number
  coversDirBytes: number
  apksDirBytes: number
  tmpDirBytes: number
}

export interface StorageCleanupResult {
  deletedTmpDirs: number
  deletedOrphanFiles: number
  reclaimedBytes: number
}

export interface AppReleaseItem {
  id: number
  versionCode: number
  versionName: string
  apkSize: number
  apkSha256: string
  releaseNotes?: string
  forceUpdate: boolean
  createdAt: string
}
