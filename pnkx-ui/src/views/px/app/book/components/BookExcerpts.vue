<template>
    <el-dialog
        v-model="visible"
        :title="book ? `读书摘录 · ${book.title}` : '读书摘录'"
        width="780px"
        append-to-body
        destroy-on-close
    >
        <!-- 记一句摘录（或编辑选中的那条） -->
        <div class="excerpt-quick">
            <el-form ref="excerptForm" :model="form" label-position="top">
                <el-form-item prop="content">
                    <el-input
                        v-model="form.content"
                        type="textarea"
                        :rows="3"
                        maxlength="2000"
                        show-word-limit
                        placeholder="摘录原文，最多 2000 字"
                    />
                </el-form-item>
                <div class="excerpt-quick__row">
                    <el-form-item label="章节 / 页码" class="excerpt-quick__ref">
                        <el-input v-model="form.chapterRef" maxlength="100" placeholder="选填，如：第三章 / P.128" />
                    </el-form-item>
                    <el-form-item label="感想" class="excerpt-quick__note">
                        <el-input v-model="form.note" maxlength="500" placeholder="选填" />
                    </el-form-item>
                    <div class="excerpt-quick__action">
                        <el-button v-if="form.id" @click="resetForm">取消</el-button>
                        <el-button type="primary" :loading="saving" @click="submit">
                            {{ form.id ? '保存修改' : '添加摘录' }}
                        </el-button>
                    </div>
                </div>
            </el-form>
        </div>

        <el-table v-loading="loading" :data="excerpts" size="small" max-height="380">
            <el-table-column label="摘录" min-width="240">
                <template #default="scope">
                    <div class="excerpt-content">{{ scope.row.content }}</div>
                </template>
            </el-table-column>
            <el-table-column label="章节 / 页码" width="130" show-overflow-tooltip>
                <template #default="scope">{{ scope.row.chapterRef || '-' }}</template>
            </el-table-column>
            <el-table-column label="感想" min-width="150" show-overflow-tooltip>
                <template #default="scope">{{ scope.row.note || '-' }}</template>
            </el-table-column>
            <el-table-column label="记录时间" width="150">
                <template #default="scope">{{ scope.row.createTime ? parseTime(scope.row.createTime) : '-' }}</template>
            </el-table-column>
            <el-table-column label="操作" width="110" align="center">
                <template #default="scope">
                    <el-button link type="primary" @click="handleEdit(scope.row)">编辑</el-button>
                    <el-button link type="danger" @click="handleDelete(scope.row)">删除</el-button>
                </template>
            </el-table-column>
        </el-table>
        <div v-if="!loading && excerpts.length === 0" class="excerpt-empty">这本书还没有摘录，在上面记一句吧</div>
    </el-dialog>
</template>

<script setup>
import { getCurrentInstance, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { parseTime } from '@/utils/time'
import { addExcerpt, deleteExcerpts, listExcerpts, updateExcerpt } from '@/api/px/app/book'

const { proxy } = getCurrentInstance()
const visible = ref(false)
const loading = ref(false)
const saving = ref(false)
const book = ref(null)
const excerpts = ref([])
const excerptForm = ref()
const emptyForm = () => ({ id: undefined, content: '', chapterRef: '', note: '' })
const form = reactive(emptyForm())

function open(row) {
    book.value = row
    resetForm()
    visible.value = true
    getList()
}

function getList() {
    if (!book.value) return
    loading.value = true
    listExcerpts({ bookId: book.value.id }).then(res => {
        excerpts.value = res.data || []
    }).finally(() => { loading.value = false })
}

function resetForm() {
    Object.assign(form, emptyForm())
    excerptForm.value?.clearValidate()
}

function submit() {
    const content = form.content.trim()
    if (!content) {
        ElMessage.warning('请填写摘录内容')
        return
    }
    saving.value = true
    const payload = {
        bookId: book.value.id,
        content,
        chapterRef: form.chapterRef.trim(),
        note: form.note.trim()
    }
    const action = form.id ? updateExcerpt({ id: form.id, ...payload }) : addExcerpt(payload)
    action.then(() => {
        ElMessage.success(form.id ? '摘录已更新' : '摘录已添加')
        resetForm()
        getList()
    }).finally(() => { saving.value = false })
}

function handleEdit(row) {
    Object.assign(form, {
        id: row.id,
        content: row.content || '',
        chapterRef: row.chapterRef || '',
        note: row.note || ''
    })
}

function handleDelete(row) {
    proxy.$confirm('确认删除这条摘录吗？', '删除提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
    }).then(() => deleteExcerpts(row.id)).then(() => {
        if (form.id === row.id) resetForm()
        getList()
        ElMessage.success('删除成功')
    }).catch(() => {})
}

defineExpose({ open })
</script>

<style lang="scss" scoped>
.excerpt-quick {
    padding: 12px 14px 2px;
    margin-bottom: 12px;
    background: var(--el-fill-color-light);
    border-radius: 8px;

    :deep(.el-form-item) { margin-bottom: 12px; }

    &__row {
        display: flex;
        align-items: flex-start;
        gap: 12px;
    }

    &__ref { width: 240px; flex-shrink: 0; }
    &__note { flex: 1; }

    &__action {
        // 与输入框底对齐（标签一行的高度）
        margin-top: 25px;
        flex-shrink: 0;
    }
}

.excerpt-content {
    white-space: pre-wrap;
    word-break: break-all;
    line-height: 1.6;
}

.excerpt-empty {
    padding: 20px 0;
    text-align: center;
    color: var(--el-text-color-secondary);
    font-size: 13px;
}
</style>
