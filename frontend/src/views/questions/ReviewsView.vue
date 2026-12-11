<script setup lang="ts">
import { onMounted, ref } from 'vue'
import {
    pendingReviews,
    questionError,
    reviewAccess,
    reviewDetail,
    reviewHistory,
    type ReviewEntry,
    reviewDraft,
    type Draft,
    type QueueItem,
} from '../../api/questions'
import QuestionEditor from '../../components/editor/QuestionEditor.vue'
import { useQuestionImages } from './useQuestionImages'

const allowed = ref(false)
const historyPage = ref(1)
const history = ref<(ReviewEntry & { questionId: string })[]>([])
async function loadHistory(next: number) {
    try {
        history.value = await reviewHistory(next)
        historyPage.value = next
    } catch (failure) {
        error.value = questionError(failure)
    }
}
const draft = ref<Draft | null>(null)
const comment = ref('')
const { images, preload } = useQuestionImages()
const page = ref(1)
const items = ref<QueueItem[]>([])
const busy = ref(false)
const error = ref('')
async function load(next: number) {
    busy.value = true
    error.value = ''
    try {
        items.value = await pendingReviews(next)
        page.value = next
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
}
onMounted(async () => {
    try {
        allowed.value = await reviewAccess()
        await Promise.all([loadHistory(1), allowed.value ? load(1) : undefined])
    } catch (failure) {
        error.value = questionError(failure)
    }
})

async function show(question: string, version: string) {
    if (busy.value) return
    busy.value = true
    error.value = ''
    try {
        const result = await reviewDetail(question, version)
        const body = result.body
        await preload([
            body.content,
            body.answer,
            body.analysis,
            ...body.options.map((o) => o.content),
        ])
        draft.value = result
        comment.value = ''
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
}

async function record(decision: string) {
    if (busy.value || !draft.value) return
    busy.value = true
    error.value = ''
    try {
        await reviewDraft(draft.value, decision, comment.value)
        draft.value = null
        await Promise.all([load(page.value), loadHistory(1)])
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
}
</script>

<template>
    <main class="workbench">
        <h1>待审核题目</h1>
        <el-alert v-if="error" :title="error" type="error" />
        <p v-if="!allowed && !error">当前账号没有已配置的审核范围。</p>
        <template v-if="allowed">
            <el-table
                v-loading="busy"
                :data="items"
                empty-text="暂无待审核题目"
            >
                <el-table-column prop="text" label="题干" />
                <el-table-column prop="uploader" label="提交人员" />
                <el-table-column prop="submittedAt" label="提交时间" />
                <el-table-column label="操作">
                    <template #default="{ row }">
                        <el-button
                            link
                            :disabled="busy"
                            @click="show(row.questionId, row.versionId)"
                            >审核详情</el-button
                        >
                    </template>
                </el-table-column>
            </el-table>
            <el-button :disabled="busy || page <= 1" @click="load(page - 1)"
                >上一页</el-button
            >
            <el-button
                :disabled="busy || items.length < 30"
                @click="load(page + 1)"
                >下一页</el-button
            >
            <section v-if="draft" :key="draft.versionId">
                <h2>审核版本 {{ draft.versionNo }}</h2>
                <h3>题干</h3>
                <QuestionEditor
                    :initial-value="draft.body.content"
                    :image-resources="images"
                    readonly
                    storage-mode
                />
                <div v-for="(option, index) in draft.body.options" :key="index">
                    <p>
                        选项 {{ index + 1
                        }}{{ option.correct ? ' · 正确' : '' }}
                    </p>
                    <QuestionEditor
                        :initial-value="option.content"
                        :image-resources="images"
                        readonly
                        storage-mode
                    />
                </div>
                <template v-if="draft.body.answer">
                    <h3>答案</h3>
                    <QuestionEditor
                        :initial-value="draft.body.answer"
                        :image-resources="images"
                        readonly
                        storage-mode
                    />
                </template>
                <template v-if="draft.body.analysis">
                    <h3>解析</h3>
                    <QuestionEditor
                        :initial-value="draft.body.analysis"
                        :image-resources="images"
                        readonly
                        storage-mode
                    />
                </template>
                <el-input
                    v-model="comment"
                    type="textarea"
                    maxlength="2000"
                    aria-label="审核意见"
                    placeholder="审核意见"
                />
                <el-button
                    type="success"
                    :disabled="busy"
                    @click="record('APPROVED')"
                    >审核通过</el-button
                >
                <el-button
                    type="danger"
                    :disabled="busy"
                    @click="record('REJECTED')"
                    >审核驳回</el-button
                >
            </section>
        </template>
        <h2>审核记录</h2>
        <el-table :data="history" empty-text="暂无审核记录">
            <el-table-column prop="questionId" label="题目" />
            <el-table-column prop="versionId" label="版本" />
            <el-table-column prop="reviewer" label="审核人" />
            <el-table-column prop="decision" label="决定" />
            <el-table-column prop="comment" label="意见" />
            <el-table-column prop="reviewedAt" label="审核时间" />
        </el-table>
        <el-button
            :disabled="historyPage === 1"
            @click="loadHistory(historyPage - 1)"
            >上一页</el-button
        >
        <el-button
            :disabled="history.length < 30"
            @click="loadHistory(historyPage + 1)"
            >下一页</el-button
        >
    </main>
</template>

<style scoped>
.workbench {
    max-width: 70rem;
    margin: auto;
    padding: 1rem;
}
</style>
