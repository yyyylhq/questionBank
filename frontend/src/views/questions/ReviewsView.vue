<script setup lang="ts">
import { ElMessage, ElMessageBox } from 'element-plus'
import { Checked, Refresh, Search } from '@element-plus/icons-vue'
import { computed, onMounted, ref } from 'vue'
import {
    pendingReviews,
    questionError,
    reviewAccess,
    reviewDetail,
    reviewHistory,
    type ReviewEntry,
    reviewDraft,
    type ReviewDetail,
    type QueueItem,
} from '../../api/questions'
import QuestionEditor from '../../components/editor/QuestionEditor.vue'
import { useQuestionImages } from './useQuestionImages'

type HistoryItem = ReviewEntry & { questionId: string }
const allowed = ref<boolean>()
const historyPage = ref(1)
const history = ref<HistoryItem[]>([])
const past = ref<HistoryItem>()
const tab = ref<'pending' | 'history'>('pending')
const items = ref<QueueItem[]>([])
const keyword = ref('')
const busy = ref(false)
const error = ref('')
const current = ref<QueueItem>()
const draft = ref<ReviewDetail>()
function reviewTime(value: string) {
    const utc = value.slice(0, 19).replace(' ', 'T') + 'Z'
    return new Date(utc).toLocaleString('sv-SE', { timeZone: 'Asia/Shanghai' })
}
const paths = computed(() => {
    const item = draft.value
    if (!item) return []
    return [item.body.primaryCategoryId, ...item.body.secondaryCategoryIds].map(
        (id) => {
            const path = item.categories.find((entry) => entry.id === id)
            return {
                id,
                label: path
                    ? [path.section, path.point, path.category].join(' / ')
                    : '#' + id,
                code: path?.code,
            }
        },
    )
})
const comment = ref('')
const { images, preload } = useQuestionImages()
const filtered = computed(() => {
    const term = keyword.value.trim().toLowerCase()
    return term
        ? items.value.filter((item) =>
              [item.questionId, item.text, item.uploader, item.submitter].some(
                  (value) => value?.toLowerCase().includes(term),
              ),
          )
        : items.value
})

async function loadHistory(next: number) {
    if (busy.value) return
    busy.value = true
    error.value = ''
    try {
        const rows = await reviewHistory(next)
        if (!rows.length && next > 1) {
            ElMessage.info('已是最后一页')
            return
        }
        history.value = rows
        historyPage.value = next
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
}

async function reload() {
    if (busy.value) return
    busy.value = true
    error.value = ''
    try {
        allowed.value = await reviewAccess()
        items.value = allowed.value ? await pendingReviews() : []
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
}
onMounted(reload)

function changeTab(next: 'pending' | 'history') {
    tab.value = next
    if (next === 'history') void loadHistory(1)
    else void reload()
}

async function show(row: QueueItem) {
    if (busy.value) return
    busy.value = true
    error.value = ''
    try {
        const result = await reviewDetail(row.questionId, row.versionId)
        const body = result.body
        await preload([
            body.content,
            body.answer,
            body.analysis,
            ...body.options.map((o) => o.content),
        ])
        current.value = row
        comment.value = ''
        draft.value = result
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
}

async function close() {
    if (busy.value) return
    if (comment.value.trim()) {
        try {
            await ElMessageBox.confirm(
                '关闭后将丢弃本次审核意见。',
                '关闭审核',
                { confirmButtonText: '放弃意见', cancelButtonText: '继续审核' },
            )
        } catch {
            return
        }
    }
    draft.value = undefined
    error.value = ''
}

async function record(decision: 'APPROVED' | 'REJECTED') {
    if (busy.value || !draft.value) return
    busy.value = true
    error.value = ''
    try {
        await reviewDraft(draft.value, decision, comment.value)
        const id = draft.value.versionId
        items.value = items.value.filter((item) => item.versionId !== id)
        draft.value = undefined
        ElMessage.success(
            decision === 'APPROVED' ? '审核通过，题目已发布。' : '题目已驳回。',
        )
        items.value = await pendingReviews()
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
}
</script>
<template>
    <main class="page workbench">
        <div class="bar">
            <h1>题目审核</h1>
            <el-button :icon="Refresh" :disabled="busy" @click="changeTab(tab)"
                >刷新</el-button
            >
        </div>
        <div class="bar">
            <el-button
                :type="tab === 'pending' ? 'primary' : 'default'"
                :aria-pressed="tab === 'pending'"
                :disabled="busy"
                @click="changeTab('pending')"
                >待审核（{{ items.length }}）</el-button
            >
            <el-button
                :type="tab === 'history' ? 'primary' : 'default'"
                :aria-pressed="tab === 'history'"
                :disabled="busy"
                @click="changeTab('history')"
                >审核记录</el-button
            >
            <el-input
                v-if="tab === 'pending'"
                v-model="keyword"
                clearable
                :prefix-icon="Search"
                placeholder="搜索编号、题干、创建人或提交人"
                aria-label="搜索待审核题目"
            />
        </div>
        <el-alert
            v-if="error && !draft"
            :title="error"
            type="error"
            show-icon
            @close="error = ''"
        />
        <template v-if="tab === 'pending'">
            <el-alert
                v-if="allowed === false"
                title="当前账号暂无可审核的学段和科目，请联系管理员授权后点击刷新。"
                type="warning"
                :closable="false"
            />
            <el-table
                v-else
                v-loading="busy"
                :data="filtered"
                row-key="versionId"
                :current-row-key="current?.versionId"
                highlight-current-row
                max-height="calc(100dvh - 255px)"
                :empty-text="keyword ? '没有匹配的题目' : '暂无待审核题目'"
            >
                <el-table-column prop="questionId" label="编号" width="78" />
                <el-table-column
                    prop="text"
                    label="题干"
                    min-width="260"
                    show-overflow-tooltip
                    ><template #default="{ row }">{{
                        row.text || '（非文本题干）'
                    }}</template></el-table-column
                >
                <el-table-column
                    prop="uploader"
                    label="版本创建人"
                    width="128"
                    show-overflow-tooltip
                />
                <el-table-column
                    label="提交人"
                    width="120"
                    show-overflow-tooltip
                    ><template #default="{ row }">{{
                        row.submitter || '未记录'
                    }}</template></el-table-column
                >
                <el-table-column label="提交时间" width="188"
                    ><template #default="{ row }">{{
                        reviewTime(row.submittedAt)
                    }}</template></el-table-column
                >
                <el-table-column fixed="right" label="操作" width="128">
                    <template #default="{ row }"
                        ><el-button
                            type="primary"
                            size="small"
                            :icon="Checked"
                            :disabled="busy"
                            @click="show(row as QueueItem)"
                            >审核题目</el-button
                        ></template
                    >
                </el-table-column>
            </el-table>
        </template>
        <template v-else>
            <el-table
                v-loading="busy"
                :data="history"
                empty-text="暂无审核记录"
            >
                <el-table-column
                    prop="questionId"
                    label="题目编号"
                    width="100"
                />
                <el-table-column
                    prop="reviewer"
                    label="审核人"
                    min-width="120"
                />
                <el-table-column label="决定" width="112"
                    ><template #default="{ row }"
                        ><el-tag
                            :type="
                                row.decision === 'APPROVED'
                                    ? 'success'
                                    : 'danger'
                            "
                            >{{
                                row.decision === 'APPROVED'
                                    ? '已通过'
                                    : '已驳回'
                            }}</el-tag
                        ></template
                    ></el-table-column
                >
                <el-table-column
                    prop="comment"
                    label="意见"
                    min-width="180"
                    show-overflow-tooltip
                />
                <el-table-column label="审核时间" width="188"
                    ><template #default="{ row }">{{
                        reviewTime(row.reviewedAt)
                    }}</template></el-table-column
                >
                <el-table-column fixed="right" label="操作" width="110"
                    ><template #default="{ row }"
                        ><el-button
                            type="primary"
                            plain
                            size="small"
                            @click="past = row as HistoryItem"
                            >查看记录</el-button
                        ></template
                    ></el-table-column
                >
            </el-table>
            <div class="pager">
                <el-button
                    :disabled="busy || historyPage === 1"
                    @click="loadHistory(historyPage - 1)"
                    >上一页</el-button
                >
                第 {{ historyPage }} 页
                <el-button
                    :disabled="busy || history.length < 30"
                    @click="loadHistory(historyPage + 1)"
                    >下一页</el-button
                >
            </div>
        </template>
        <el-dialog
            v-if="past"
            :model-value="true"
            title="审核记录"
            width="min(92vw,560px)"
            @close="past = undefined"
        >
            <el-descriptions :column="1" border>
                <el-descriptions-item label="题目编号">{{
                    past.questionId
                }}</el-descriptions-item>
                <el-descriptions-item label="版本编号">{{
                    past.versionId
                }}</el-descriptions-item>
                <el-descriptions-item label="审核人">{{
                    past.reviewer
                }}</el-descriptions-item>
                <el-descriptions-item label="审核时间">{{
                    reviewTime(past.reviewedAt)
                }}</el-descriptions-item>
                <el-descriptions-item label="结果">{{
                    past.decision === 'APPROVED' ? '已通过' : '已驳回'
                }}</el-descriptions-item>
                <el-descriptions-item label="意见"
                    ><span class="opinion">{{
                        past.comment || '未填写'
                    }}</span></el-descriptions-item
                >
            </el-descriptions>
            <template #footer
                ><el-button @click="past = undefined">关闭</el-button></template
            >
        </el-dialog>
        <el-dialog
            v-if="draft && current"
            :key="draft.versionId"
            :model-value="true"
            class="review-modal"
            width="min(95vw,1440px)"
            top="4vh"
            :before-close="close"
            :close-on-click-modal="false"
            :show-close="false"
        >
            <template #header
                ><div class="bar">
                    <h2>
                        审核题目 #{{ draft.questionId }} · V{{
                            draft.versionNo
                        }}
                    </h2>
                    <el-tag type="warning">待审核</el-tag>
                    <el-button class="close" :disabled="busy" @click="close"
                        >关闭</el-button
                    >
                </div>
                <el-alert
                    v-if="error"
                    :title="error"
                    type="error"
                    show-icon
                    @close="error = ''"
                />
            </template>
            <div class="columns">
                <article>
                    <h3>题干</h3>
                    <QuestionEditor
                        :initial-value="draft.body.content"
                        :image-resources="images"
                        readonly
                        storage-mode
                    />
                    <div
                        v-for="(option, index) in draft.body.options"
                        :key="index"
                    >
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
                    <p v-if="!draft.body.analysis" class="muted">解析未填写</p>
                    <h3>分类信息</h3>
                    <el-descriptions :column="1" border>
                        <el-descriptions-item
                            v-for="(path, index) in paths"
                            :key="path.id"
                            :label="index === 0 ? '主题型' : '副题型 ' + index"
                        >
                            {{ path.label }}
                            <el-tag v-if="path.code" size="small" type="info">{{
                                path.code
                            }}</el-tag>
                        </el-descriptions-item>
                        <el-descriptions-item
                            v-if="!draft.body.secondaryCategoryIds.length"
                            label="副题型"
                            >无</el-descriptions-item
                        >
                    </el-descriptions>
                    <h3>版本与提交信息</h3>
                    <el-descriptions :column="1" border>
                        <el-descriptions-item label="题目创建人"
                            >{{ draft.metadata.owner }} ·
                            {{
                                reviewTime(draft.metadata.createdAt)
                            }}</el-descriptions-item
                        >
                        <el-descriptions-item label="版本创建人"
                            >{{ draft.metadata.author }} ·
                            {{
                                reviewTime(draft.metadata.versionCreatedAt)
                            }}</el-descriptions-item
                        >
                        <el-descriptions-item label="版本编号"
                            >V{{ draft.versionNo }}（ID
                            {{ draft.versionId }}）</el-descriptions-item
                        >
                        <el-descriptions-item label="最后更新">{{
                            reviewTime(draft.metadata.updatedAt)
                        }}</el-descriptions-item>
                        <el-descriptions-item label="提交人"
                            >{{ draft.metadata.submitter || '未记录' }} ·
                            {{
                                reviewTime(draft.metadata.submittedAt)
                            }}</el-descriptions-item
                        >
                    </el-descriptions>
                    <h3>历史审核记录</h3>
                    <p v-if="!draft.history.length" class="muted">
                        暂无可查看的历史审核记录
                    </p>
                    <div
                        v-for="entry in draft.history"
                        :key="entry.versionNo"
                        class="previous"
                    >
                        <el-tag
                            :type="
                                entry.decision === 'APPROVED'
                                    ? 'success'
                                    : 'danger'
                            "
                            >V{{ entry.versionNo }} ·
                            {{
                                entry.decision === 'APPROVED'
                                    ? '已通过'
                                    : '已驳回'
                            }}</el-tag
                        >
                        {{ entry.reviewer }} ·
                        {{ reviewTime(entry.reviewedAt) }}
                        <p class="opinion">
                            {{ entry.comment || '未填写审核意见' }}
                        </p>
                    </div>
                </article>
                <aside>
                    <h3>题目属性</h3>
                    <el-descriptions :column="1" border>
                        <el-descriptions-item label="学段">{{
                            draft.metadata.stage
                        }}</el-descriptions-item>
                        <el-descriptions-item label="科目">{{
                            draft.metadata.subject
                        }}</el-descriptions-item>
                        <el-descriptions-item label="最低适用年级">{{
                            draft.metadata.grade
                        }}</el-descriptions-item>
                        <el-descriptions-item label="作答形式">{{
                            draft.metadata.questionType
                        }}</el-descriptions-item>
                        <el-descriptions-item label="难度系数"
                            >{{ draft.body.difficulty }}
                            <span class="muted"
                                >（越大越简单）</span
                            ></el-descriptions-item
                        >
                        <el-descriptions-item label="来源学校">{{
                            draft.metadata.school || '未填写'
                        }}</el-descriptions-item>
                        <el-descriptions-item label="来源年份">{{
                            draft.body.sourceYear ?? '未填写'
                        }}</el-descriptions-item>
                    </el-descriptions>
                    <h3>审核意见</h3>
                    <el-input
                        v-model="comment"
                        type="textarea"
                        :rows="5"
                        maxlength="2000"
                        show-word-limit
                        :disabled="busy"
                        aria-label="审核意见"
                        placeholder="填写审核意见或修改建议（选填）"
                    />
                </aside>
            </div>
            <template #footer>
                <div class="decisions">
                    <el-button :disabled="busy" @click="close">取消</el-button>
                    <el-popconfirm
                        v-for="action in ['REJECTED', 'APPROVED'] as const"
                        :key="action"
                        :title="
                            action === 'APPROVED'
                                ? '确认通过并发布这道题？'
                                : '确认驳回这道题？'
                        "
                        confirm-button-text="确认"
                        cancel-button-text="取消"
                        @confirm="record(action)"
                    >
                        <template #reference>
                            <el-button
                                :type="
                                    action === 'APPROVED' ? 'success' : 'danger'
                                "
                                :plain="action === 'REJECTED'"
                                :disabled="busy"
                                >{{
                                    action === 'APPROVED'
                                        ? '审核通过'
                                        : '审核驳回'
                                }}</el-button
                            >
                        </template>
                    </el-popconfirm>
                </div>
            </template>
        </el-dialog>
    </main>
</template>
<style scoped>
.workbench {
    margin: 20px auto;
    padding: 22px;
    width: calc(100% - 40px);
    box-sizing: border-box;
    background: white;
    border-radius: 14px;
}
.bar,
.pager,
.decisions {
    display: flex;
    align-items: center;
    flex-wrap: wrap;
    gap: 10px;
}
.workbench > .bar {
    margin-bottom: 20px;
}
.bar h1,
.bar h2 {
    margin: 0;
    font-size: 20px;
    color: #24324a;
}
.bar h1 {
    margin-right: auto;
}
.bar .el-input {
    width: min(100%, 320px);
    margin-left: auto;
}
.bar .el-button + .el-button,
.decisions .el-button + .el-button {
    margin-left: 0;
}
.pager,
.decisions {
    justify-content: flex-end;
}
.pager {
    margin-top: 16px;
}
.close {
    margin-left: auto;
}
.workbench :deep(.el-table) {
    --el-table-header-bg-color: #f5f7fc;
    --el-table-header-text-color: #485671;
    --el-table-current-row-bg-color: #ecf0ff;
    --el-table-border-color: #eef1f6;
}
.workbench :deep(.el-table__cell) {
    padding: 12px 0;
}
.workbench :deep(.review-modal) {
    display: flex;
    flex-direction: column;
    height: 92dvh;
    margin-bottom: 0;
    border-radius: 14px;
    padding: 0;
    overflow: hidden;
}
.workbench :deep(.review-modal > .el-dialog__header),
.workbench :deep(.review-modal > .el-dialog__footer) {
    padding: 16px 22px;
}
.workbench :deep(.review-modal > .el-dialog__body) {
    padding: 20px;
    overflow: auto;
    background: #f5f7fb;
    flex: 1;
}
.columns {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(320px, 32%);
    gap: 18px;
    align-items: start;
}
.columns article,
.columns aside {
    background: white;
    border-radius: 12px;
    padding: 18px;
    min-width: 0;
}
.columns h3 {
    font-size: 15px;
    color: #26334d;
    border-left: 3px solid var(--el-color-primary);
    padding-left: 9px;
    margin: 22px 0 14px;
}
.columns h3:first-child {
    margin-top: 0;
}
.columns :deep(.tiptap) {
    min-height: 2rem;
    color: #28354f;
    line-height: 1.8;
}
.muted {
    color: #65738a;
    font-size: 13px;
}
.previous {
    padding: 10px 0;
    border-bottom: 1px solid #edf0f6;
}
.columns :deep(.el-descriptions__label) {
    width: 126px;
    white-space: nowrap;
}
.columns :deep(.el-descriptions__content) {
    overflow-wrap: anywhere;
}
.opinion {
    white-space: pre-wrap;
    overflow-wrap: anywhere;
}
@media (max-width: 960px) {
    .columns {
        grid-template-columns: minmax(0, 1fr);
    }
    .workbench {
        width: calc(100% - 20px);
        padding: 10px;
    }
}
</style>
