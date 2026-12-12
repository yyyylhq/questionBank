<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessageBox } from 'element-plus'
import { apiData, http } from '../../api/http'
import { questionError } from '../../api/questions'

interface Count {
    label: string
    total: number
}
interface Statistics {
    total: number
    published: number
    stages: Count[]
    subjects: Count[]
    grades: Count[]
    categories: Count[]
    statuses: Count[]
    uploaders: Count[]
    reviewers: Count[]
    recent: {
        questionId: string
        versionId: string
        actor: string
        operation: string
        at: string
    }[]
}
interface Candidate {
    id: string
    name: string
    status: string
    updatedAt: string
}
const candidates = ref<Candidate[]>([])
const cleanupId = ref('')
async function loadCandidates() {
    candidates.value = await apiData(http.get('/files/cleanup-candidates'))
}
async function reclaim(id: string) {
    if (cleanupId.value) return
    try {
        await ElMessageBox.confirm(
            '回收前会再次检查所有版本的引用。确定回收这张图片吗？',
            '回收未引用图片',
        )
    } catch {
        return
    }
    cleanupId.value = id
    try {
        const deleted = await apiData<boolean>(http.delete(`/files/${id}`))
        if (!deleted) error.value = '图片已不满足回收条件。'
        await loadCandidates()
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        cleanupId.value = ''
    }
}
const data = ref<Statistics>()
const error = ref('')
const busy = ref(true)
const groups = [
    ['stages', '已发布题目的学段分布'],
    ['subjects', '已发布题目的科目分布'],
    ['grades', '已发布题目的最低年级分布'],
    ['categories', '已发布题目的主题型分布'],
    ['statuses', '版本审核状态'],
    ['uploaders', '上传数量'],
    ['reviewers', '审核工作量'],
] as const
onMounted(async () => {
    try {
        const [statistics] = await Promise.all([
            apiData<Statistics>(http.get('/statistics')),
            loadCandidates(),
        ])
        data.value = statistics
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
})
</script>

<template>
    <main v-loading="busy" class="statistics">
        <h1>题库统计</h1>
        <el-alert v-if="error" :title="error" type="error" />
        <template v-if="data">
            <p>题目总数 {{ data.total }} · 已发布 {{ data.published }}</p>
            <div class="groups">
                <section v-for="[key, label] in groups" :key="key">
                    <h2>{{ label }}</h2>
                    <el-table :data="data[key]" empty-text="暂无数据">
                        <el-table-column prop="label" label="名称" />
                        <el-table-column
                            prop="total"
                            label="数量"
                            width="100"
                        />
                    </el-table>
                </section>
            </div>
            <h2>近期题目与审核操作</h2>
            <el-table :data="data.recent" empty-text="暂无操作">
                <el-table-column prop="questionId" label="题目" />
                <el-table-column prop="versionId" label="版本" />
                <el-table-column prop="actor" label="操作人" />
                <el-table-column prop="operation" label="操作" />
                <el-table-column prop="at" label="时间" />
            </el-table>
            <h2>未引用图片回收</h2>
            <el-table :data="candidates" empty-text="暂无可回收图片">
                <el-table-column prop="name" label="文件名" />
                <el-table-column prop="status" label="存储状态" />
                <el-table-column prop="updatedAt" label="更新时间" />
                <el-table-column label="操作">
                    <template #default="{ row }">
                        <el-button
                            plain
                            type="danger"
                            :disabled="!!cleanupId"
                            @click="reclaim(row.id)"
                            >回收</el-button
                        >
                    </template>
                </el-table-column>
            </el-table>
        </template>
    </main>
</template>

<style scoped>
.statistics {
    max-width: 76rem;
    margin: auto;
    padding: 1rem;
}
.groups {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(17rem, 1fr));
    gap: 1rem;
}
</style>
