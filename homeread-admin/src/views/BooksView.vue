<template>
  <div>
    <div class="page-header">
      <div>
        <h2 class="page-title">书库与批量上传</h2>
        <p class="page-subtitle">支持 PDF / EPUB / MOBI / AZW3 / TXT，非 PDF 自动串行转为标准 EPUB 3 并回收原文件</p>
      </div>
      <div style="display: flex; gap: 10px">
        <el-button @click="categoryDrawerVisible = true">分类管理</el-button>
        <el-button type="primary" @click="openUploadDialog">上传电子书</el-button>
      </div>
    </div>

    <el-card shadow="never">
      <div style="display: flex; flex-wrap: wrap; gap: 12px; margin-bottom: 16px">
        <el-input
          v-model="query.keyword"
          placeholder="搜索书名或作者"
          clearable
          style="width: 240px"
          @keyup.enter="handleSearch"
        />
        <el-select v-model="query.categoryId" placeholder="全部分类" clearable style="width: 150px">
          <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
        </el-select>
        <el-select v-model="query.visibility" placeholder="全部可见范围" clearable style="width: 150px">
          <el-option label="全家可见" value="FAMILY" />
          <el-option label="仅管理员可见" value="ADMIN_ONLY" />
        </el-select>
        <el-button type="primary" @click="handleSearch">查询</el-button>
        <el-button @click="loadBooks">刷新</el-button>
      </div>

      <el-table :data="books" v-loading="loading" stripe>
        <el-table-column prop="title" label="书名" min-width="200" show-overflow-tooltip />
        <el-table-column prop="author" label="作者" width="130" show-overflow-tooltip />
        <el-table-column label="格式" width="145">
          <template #default="{ row }">
            <el-tag size="small">{{ row.originalFormat }}</el-tag>
            <span v-if="row.originalFormat !== row.targetFormat"> → </span>
            <el-tag v-if="row.originalFormat !== row.targetFormat" size="small" type="success">
              {{ row.targetFormat }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="体积" width="105">
          <template #default="{ row }">{{ formatBytes(row.fileSize) }}</template>
        </el-table-column>
        <el-table-column label="可见范围" width="115">
          <template #default="{ row }">
            <el-tag :type="row.visibility === 'FAMILY' ? 'success' : 'info'" size="small">
              {{ row.visibility === 'FAMILY' ? '全家可见' : '仅自己可见' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="105">
          <template #default="{ row }">
            <el-tag :type="statusTagType(row.status)" size="small">{{ statusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="上传时间" width="168" />
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEditDialog(row)">编辑</el-button>
            <el-button
              v-if="row.targetFormat === 'PDF' && row.status === 'READY'"
              link
              type="warning"
              size="small"
              @click="handlePdfToEpub(row)"
            >
              转 EPUB
            </el-button>
            <el-button link type="danger" size="small" @click="openDeleteDialog(row)">删除回收</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div style="display: flex; justify-content: flex-end; margin-top: 16px">
        <el-pagination
          v-model:current-page="query.page"
          v-model:page-size="query.size"
          :total="total"
          layout="total, prev, pager, next"
          @current-change="loadBooks"
        />
      </div>
    </el-card>

    <!-- 批量上传对话框 -->
    <el-dialog v-model="uploadVisible" title="批量上传电子书" width="560px" :close-on-click-modal="false">
      <el-form label-width="100px" style="margin-bottom: 12px">
        <el-form-item label="可见范围">
          <el-radio-group v-model="uploadOptions.visibility">
            <el-radio value="FAMILY">全家可见</el-radio>
            <el-radio value="ADMIN_ONLY">仅管理员可见</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="默认分类">
          <el-select v-model="uploadOptions.categoryId" placeholder="可选分类" clearable style="width: 100%">
            <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="TXT 分章正则">
          <el-input
            v-model="uploadOptions.chapterRegex"
            placeholder="留空则使用内置中英文智能分章规则"
            clearable
          />
        </el-form-item>
      </el-form>

      <el-upload
        drag
        multiple
        :auto-upload="false"
        :file-list="pendingFiles"
        accept=".pdf,.epub,.mobi,.azw3,.prc,.txt"
        :on-change="handleFileChange"
        :on-remove="handleFileRemove"
      >
        <el-icon class="el-icon--upload"><UploadFilled /></el-icon>
        <div class="el-upload__text">拖拽电子书到此处，或 <em>点击选择多个文件</em></div>
        <template #tip>
          <div class="el-upload__tip">支持 PDF / EPUB / MOBI / AZW3 / TXT，单文件最大 200MB</div>
        </template>
      </el-upload>

      <div v-if="uploadProgressText" style="margin-top: 12px">
        <div style="font-size: 13px; margin-bottom: 4px">{{ uploadProgressText }}</div>
        <el-progress :percentage="uploadPercent" />
      </div>

      <template #footer>
        <el-button @click="uploadVisible = false" :disabled="uploading">关闭</el-button>
        <el-button type="primary" :loading="uploading" :disabled="pendingFiles.length === 0" @click="startBatchUpload">
          开始上传 ({{ pendingFiles.length }})
        </el-button>
      </template>
    </el-dialog>

    <!-- 编辑元数据与封面 -->
    <el-dialog v-model="editVisible" title="编辑书籍信息与封面" width="520px">
      <el-form :model="editForm" label-width="84px">
        <el-form-item label="书名">
          <el-input v-model="editForm.title" />
        </el-form-item>
        <el-form-item label="作者">
          <el-input v-model="editForm.author" />
        </el-form-item>
        <el-form-item label="分类">
          <el-select v-model="editForm.categoryId" clearable placeholder="未分类" style="width: 100%">
            <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="标签">
          <el-input v-model="editForm.tags" placeholder="多个标签用英文逗号分隔" />
        </el-form-item>
        <el-form-item label="可见范围">
          <el-radio-group v-model="editForm.visibility">
            <el-radio value="FAMILY">全家可见</el-radio>
            <el-radio value="ADMIN_ONLY">仅管理员可见</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="简介">
          <el-input v-model="editForm.description" type="textarea" :rows="3" />
        </el-form-item>
        <el-form-item label="更换封面">
          <input type="file" accept="image/jpeg,image/png,image/webp" @change="handleCoverSelected" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingEdit" @click="submitEdit">保存修改</el-button>
      </template>
    </el-dialog>

    <!-- 删书防误删与物理空间回收确认弹窗 -->
    <el-dialog v-model="deleteVisible" title="删除书籍并回收 ECS 空间" width="480px">
      <div v-if="deleteCheckInfo">
        <p style="margin-top: 0">
          确认彻底删除 <strong>《{{ deleteCheckInfo.title }}》</strong>？
          将立即从 ECS 磁盘物理释放 <strong>{{ formatBytes(deleteCheckInfo.fileSize) }}</strong>。
        </p>

        <el-alert
          v-if="deleteCheckInfo.activeReaders.length > 0"
          type="warning"
          show-icon
          :closable="false"
          style="margin-bottom: 14px"
          title="检测到以下家庭成员当前正在阅读本书，请确认是否继续删除："
        >
          <ul style="margin: 6px 0 0; padding-left: 18px">
            <li v-for="r in deleteCheckInfo.activeReaders" :key="r.userId">
              {{ r.nickname }}（当前阅读进度 {{ r.progressPercent }}%）
            </li>
          </ul>
        </el-alert>

        <el-checkbox v-model="preserveHistory">
          保留已读完家人的轻量「已读足迹」（仅几十字节数据库记录，不占磁盘文件）
        </el-checkbox>
      </div>
      <template #footer>
        <el-button @click="deleteVisible = false">取消</el-button>
        <el-button type="danger" :loading="deleting" @click="confirmDelete">确认彻底删除</el-button>
      </template>
    </el-dialog>

    <!-- 分类管理抽屉 -->
    <el-drawer v-model="categoryDrawerVisible" title="家庭书库分类管理" size="360px">
      <div style="display: flex; gap: 8px; margin-bottom: 16px">
        <el-input v-model="newCategoryName" placeholder="输入新分类名称" @keyup.enter="handleAddCategory" />
        <el-button type="primary" @click="handleAddCategory">新增</el-button>
      </div>
      <el-table :data="categories" size="small" stripe>
        <el-table-column prop="name" label="分类名" />
        <el-table-column label="操作" width="80">
          <template #default="{ row }">
            <el-button link type="danger" size="small" @click="handleDeleteCategory(row.id)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type UploadFile, type UploadFiles } from 'element-plus'
import { adminBookApi, categoryApi } from '@/api'
import { formatBytes } from '@/utils/request'
import type { BookDeleteCheck, BookItem, BookStatus, BookVisibility, CategoryItem } from '@/types/api'

const loading = ref(false)
const books = ref<BookItem[]>([])
const categories = ref<CategoryItem[]>([])
const total = ref(0)

const query = reactive<{
  page: number
  size: number
  keyword: string
  categoryId: number | ''
  visibility: BookVisibility | ''
}>({
  page: 1,
  size: 20,
  keyword: '',
  categoryId: '',
  visibility: ''
})

// 上传状态
const uploadVisible = ref(false)
const uploading = ref(false)
const uploadPercent = ref(0)
const uploadProgressText = ref('')
const pendingFiles = ref<UploadFile[]>([])
const uploadOptions = reactive<{
  visibility: BookVisibility
  categoryId?: number
  chapterRegex: string
}>({
  visibility: 'FAMILY',
  categoryId: undefined,
  chapterRegex: ''
})

// 编辑状态
const editVisible = ref(false)
const savingEdit = ref(false)
const editingBookId = ref<number | null>(null)
const pendingCoverFile = ref<File | null>(null)
const editForm = reactive<{
  title: string
  author: string
  description: string
  categoryId?: number | null
  tags: string
  visibility: BookVisibility
}>({
  title: '',
  author: '',
  description: '',
  categoryId: null,
  tags: '',
  visibility: 'FAMILY'
})

// 删书防误删状态
const deleteVisible = ref(false)
const deleting = ref(false)
const preserveHistory = ref(true)
const deleteCheckInfo = ref<BookDeleteCheck | null>(null)

// 分类抽屉状态
const categoryDrawerVisible = ref(false)
const newCategoryName = ref('')

function statusLabel(status: BookStatus) {
  if (status === 'READY') return '已上架'
  if (status === 'PROCESSING') return '转换中'
  return '失败'
}

function statusTagType(status: BookStatus): 'success' | 'warning' | 'danger' {
  if (status === 'READY') return 'success'
  if (status === 'PROCESSING') return 'warning'
  return 'danger'
}

async function loadCategories() {
  categories.value = await categoryApi.list()
}

async function loadBooks() {
  loading.value = true
  try {
    const res = await adminBookApi.list(query)
    books.value = res.records
    total.value = res.total
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  query.page = 1
  loadBooks()
}

function openUploadDialog() {
  pendingFiles.value = []
  uploadPercent.value = 0
  uploadProgressText.value = ''
  uploadVisible.value = true
}

function handleFileChange(_file: UploadFile, fileList: UploadFiles) {
  void _file
  pendingFiles.value = fileList
}

function handleFileRemove(_file: UploadFile, fileList: UploadFiles) {
  void _file
  pendingFiles.value = fileList
}

async function startBatchUpload() {
  if (pendingFiles.value.length === 0) return
  uploading.value = true
  let successCount = 0
  try {
    for (let i = 0; i < pendingFiles.value.length; i++) {
      const item = pendingFiles.value[i]
      if (!item.raw) continue
      uploadProgressText.value = `正在上传 (${i + 1}/${pendingFiles.value.length}): ${item.name}`
      uploadPercent.value = 0
      try {
        await adminBookApi.upload(
          item.raw,
          {
            visibility: uploadOptions.visibility,
            categoryId: uploadOptions.categoryId,
            chapterRegex: uploadOptions.chapterRegex
          },
          (p) => {
            uploadPercent.value = p
          }
        )
        successCount++
      } catch {
        // 单个文件失败（如重复或格式不支持）已由拦截器提示，继续上传剩余文件
      }
    }
    if (successCount > 0) {
      ElMessage.success(`成功上传 ${successCount} 本书并进入串行转码队列`)
      uploadVisible.value = false
      await loadBooks()
    }
  } finally {
    uploading.value = false
    uploadProgressText.value = ''
  }
}

function openEditDialog(row: BookItem) {
  editingBookId.value = row.id
  editForm.title = row.title
  editForm.author = row.author || ''
  editForm.description = row.description || ''
  editForm.categoryId = row.categoryId ?? null
  editForm.tags = row.tags || ''
  editForm.visibility = row.visibility
  pendingCoverFile.value = null
  editVisible.value = true
}

function handleCoverSelected(event: Event) {
  const input = event.target as HTMLInputElement
  pendingCoverFile.value = input.files?.[0] ?? null
}

async function submitEdit() {
  if (!editingBookId.value) return
  savingEdit.value = true
  try {
    await adminBookApi.update(editingBookId.value, { ...editForm })
    if (pendingCoverFile.value) {
      await adminBookApi.updateCover(editingBookId.value, pendingCoverFile.value)
    }
    ElMessage.success('书籍信息已更新')
    editVisible.value = false
    await loadBooks()
  } finally {
    savingEdit.value = false
  }
}

async function handlePdfToEpub(row: BookItem) {
  await ElMessageBox.confirm(
    `确定将《${row.title}》尝试重排转为标准 EPUB 吗？纯文字 PDF 转换成功后将自动回收原 PDF 空间；如为扫描版会保留原 PDF 不受影响。`,
    'PDF 转标准 EPUB',
    { type: 'warning' }
  )
  await adminBookApi.convertPdfToEpub(row.id)
  ElMessage.success('已加入串行转码队列，可在「串行转码队列」页查看进度')
}

async function openDeleteDialog(row: BookItem) {
  preserveHistory.value = true
  deleteCheckInfo.value = await adminBookApi.deleteCheck(row.id)
  deleteVisible.value = true
}

async function confirmDelete() {
  if (!deleteCheckInfo.value) return
  deleting.value = true
  try {
    await adminBookApi.remove(deleteCheckInfo.value.bookId, preserveHistory.value)
    ElMessage.success('已删除书籍并释放 ECS 磁盘空间')
    deleteVisible.value = false
    await loadBooks()
  } finally {
    deleting.value = false
  }
}

async function handleAddCategory() {
  const name = newCategoryName.value.trim()
  if (!name) return
  await categoryApi.create(name)
  newCategoryName.value = ''
  ElMessage.success('分类已新增')
  await loadCategories()
}

async function handleDeleteCategory(id: number) {
  await categoryApi.remove(id)
  ElMessage.success('分类已删除')
  await loadCategories()
}

onMounted(() => {
  loadCategories()
  loadBooks()
})
</script>
