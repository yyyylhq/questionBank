<script setup lang="ts">
/* global setTimeout, clearTimeout */
import { computed, onBeforeUnmount, onMounted, ref, shallowRef } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import type { JSONContent } from '@tiptap/core'
import { ElMessageBox } from 'element-plus'
import { getClassificationTree } from '../../api/taxonomy'
import {
    copyDraft,
    reviews,
    type ReviewEntry,
    listVersions,
    submitDraft,
    getDraft,
    listDrafts,
    loadLookups,
    questionError,
    saveDraft,
    type Draft,
    type DraftVersion,
    type Lookups,
    type Summary,
} from '../../api/questions'
import QuestionEditor from '../../components/editor/QuestionEditor.vue'
import { emptyDocument } from '../../components/editor/extensions'
import { useQuestionImages } from './useQuestionImages'

type Editor = InstanceType<typeof QuestionEditor>
const history = ref<ReviewEntry[]>([])
const content = ref<Editor>()
const answer = ref<Editor>()
const analysis = ref<Editor>()
const options = ref<{ key: number; correct: boolean; content: JSONContent }[]>(
    [],
)
const optionEditors = new Map<number, Editor>()
let nextOption = 0
const records = ref<Summary[]>([])
const page = ref(1)
const statusFilter = ref('')
const statuses = {
    DRAFT: '草稿',
    PENDING: '待审',
    APPROVED: '已通过',
    REJECTED: '已驳回',
}
const lookups = ref<Lookups>({ grades: [], types: [], schools: [] })
const categories = ref<
    { id: string; name: string; stage: string; subject: string }[]
>([])
const form = ref({
    primaryCategoryId: '',
    secondaryCategoryIds: [] as string[],
    minGradeId: '',
    questionTypeId: '',
    difficulty: 0.5,
    schoolId: null as string | null,
    sourceYear: null as number | null,
})
const draft = shallowRef<Draft | null>(null)
const initial = shallowRef<Draft['body'] | null>(null)
const active = ref(false)
const busy = ref(false)
const error = ref('')
const status = ref('')
const dirty = ref(false)
const versions = ref<DraftVersion[]>([])
const compared = shallowRef<Draft | null>(null)
const editorKey = ref(0)
let changeNo = 0
let timer: ReturnType<typeof setTimeout> | undefined
const { images, preload } = useQuestionImages()
const primary = computed(() =>
    categories.value.find((item) => item.id === form.value.primaryCategoryId),
)
const grades = computed(() =>
    lookups.value.grades.filter(
        (item) => item.stageId === primary.value?.stage,
    ),
)
const secondary = computed(() =>
    categories.value.filter(
        (item) =>
            item.subject === primary.value?.subject &&
            item.id !== primary.value?.id,
    ),
)
const readOnly = computed(() => !!draft.value && draft.value.status !== 'DRAFT')
const choice = computed(() =>
    ['SINGLE_CHOICE', 'MULTIPLE_CHOICE'].includes(
        lookups.value.types.find(
            (type) => type.id === form.value.questionTypeId,
        )?.code ?? '',
    ),
)

onMounted(async () => {
    busy.value = true
    try {
        const [metadata, tree] = await Promise.all([
            loadLookups(),
            getClassificationTree({ active: true }),
            refresh(),
        ])
        lookups.value = metadata
        categories.value = tree.flatMap((stage) =>
            stage.children.flatMap((subject) =>
                subject.children.flatMap((section) =>
                    section.children.flatMap((point) =>
                        point.children.map((item) => ({
                            id: String(item.id),
                            name: [
                                stage.name,
                                subject.name,
                                section.name,
                                point.name,
                                item.name,
                            ].join(' / '),
                            stage: String(stage.id),
                            subject: String(subject.id),
                        })),
                    ),
                ),
            ),
        )
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
})

onBeforeRouteLeave(confirmDiscard)
onBeforeUnmount(() => {
    clearTimeout(timer)
})

async function confirmDiscard() {
    if (busy.value) return false
    if (!dirty.value) return true
    try {
        await ElMessageBox.confirm(
            '当前修改尚未保存，确定离开当前编辑吗？',
            '未保存的修改',
        )
        return true
    } catch {
        return false
    }
}

async function refresh() {
    records.value = await listDrafts(page.value, statusFilter.value)
}

async function changeStatus() {
    page.value = 1
    try {
        await refresh()
    } catch (failure) {
        error.value = questionError(failure)
    }
}

async function discardChanges() {
    if (!(await confirmDiscard())) return
    dirty.value = false
    await open(draft.value ?? undefined)
}

async function changePage(delta: number) {
    const previous = page.value
    page.value += delta
    try {
        await refresh()
    } catch (failure) {
        page.value = previous
        error.value = questionError(failure)
    }
}

function openRecord(questionId: string, versionId: string) {
    const item = records.value.find(
        (record) =>
            record.questionId === questionId && record.versionId === versionId,
    )
    if (item) void open(item)
}

async function open(item?: Pick<Summary, 'questionId' | 'versionId'>) {
    if (!(await confirmDiscard())) return
    busy.value = true
    error.value = ''
    try {
        const result = item
            ? await getDraft(item.questionId, item.versionId)
            : null
        if (result) {
            await preload([
                result.body.content,
                result.body.answer,
                result.body.analysis,
                ...result.body.options.map((option) => option.content),
            ])
            versions.value = await listVersions(result.questionId)
            history.value = await reviews(result.questionId)
        } else versions.value = []
        compared.value = null
        clearTimeout(timer)
        draft.value = result
        initial.value = result?.body ?? null
        form.value = result
            ? {
                  primaryCategoryId: result.body.primaryCategoryId,
                  secondaryCategoryIds: result.body.secondaryCategoryIds,
                  minGradeId: result.body.minGradeId,
                  questionTypeId: result.body.questionTypeId,
                  difficulty: result.body.difficulty,
                  schoolId: result.body.schoolId,
                  sourceYear: result.body.sourceYear,
              }
            : {
                  primaryCategoryId: '',
                  secondaryCategoryIds: [],
                  minGradeId: '',
                  questionTypeId: '',
                  difficulty: 0.5,
                  schoolId: null,
                  sourceYear: null,
              }
        optionEditors.clear()
        options.value =
            result?.body.options.map((option) => ({
                ...option,
                key: nextOption++,
            })) ?? []
        editorKey.value++
        dirty.value = false
        status.value = ''
        active.value = true
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
}

async function compareWith(version: DraftVersion) {
    if (!draft.value) return
    try {
        compared.value = await getDraft(draft.value.questionId, version.id)
    } catch (failure) {
        error.value = questionError(failure)
    }
}

async function copy(newQuestion: boolean) {
    if (!draft.value || !(await confirmDiscard())) return
    try {
        const result = await copyDraft(draft.value, newQuestion)
        dirty.value = false
        await open(result)
        await refresh()
    } catch (failure) {
        error.value = questionError(failure)
    }
}

async function submit() {
    if (busy.value || dirty.value || !draft.value) return
    try {
        const result = await submitDraft(draft.value)
        await open(result)
        await refresh()
    } catch (failure) {
        error.value = questionError(failure)
    }
}

function changePrimary() {
    form.value.minGradeId = ''
    form.value.secondaryCategoryIds = []
    changed()
}

function changed() {
    if (readOnly.value) return
    dirty.value = true
    changeNo++
    clearTimeout(timer)
    if (draft.value) timer = setTimeout(() => void save(), 1500)
}

function keepEditor(key: number, instance: unknown) {
    if (instance) optionEditors.set(key, instance as Editor)
    else optionEditors.delete(key)
}

function removeOption(index: number) {
    options.value.splice(index, 1)
    changed()
}

function addOption() {
    options.value.push({
        key: nextOption++,
        correct: false,
        content: emptyDocument(),
    })
    changed()
}

async function save() {
    if (
        busy.value ||
        readOnly.value ||
        !content.value ||
        !analysis.value ||
        (!dirty.value && draft.value)
    )
        return
    if (
        !form.value.primaryCategoryId ||
        !form.value.minGradeId ||
        !form.value.questionTypeId
    ) {
        error.value = '请选择主题型、最低年级和作答形式。'
        return
    }
    clearTimeout(timer)
    busy.value = true
    error.value = ''
    const editing = changeNo
    try {
        draft.value = await saveDraft(
            {
                ...form.value,
                sourceYear: form.value.sourceYear ?? null,
                schoolId: form.value.schoolId || null,
                revision: draft.value?.body.revision ?? null,
                content: content.value.exportV1(),
                answer: choice.value
                    ? null
                    : (answer.value?.exportV1() ?? null),
                analysis: analysis.value.exportV1(),
                options: choice.value
                    ? options.value.map((option) => ({
                          correct: option.correct,
                          content:
                              optionEditors.get(option.key)?.exportV1() ??
                              option.content,
                      }))
                    : [],
            },
            draft.value,
        )
        dirty.value = editing !== changeNo
        status.value = '草稿已保存'
        versions.value = await listVersions(draft.value.questionId)
        await refresh()
        if (dirty.value) timer = setTimeout(() => void save(), 1500)
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
}
</script>

<template>
    <main class="workspace">
        <h1>我的题目</h1>
        <el-alert
            v-if="error"
            :title="error"
            type="error"
            show-icon
            @close="error = ''"
        />
        <el-button type="primary" :disabled="busy" @click="open()"
            >新建题目</el-button
        >
        <el-select
            v-model="statusFilter"
            clearable
            placeholder="最新版本状态"
            aria-label="最新版本状态"
            @change="changeStatus"
        >
            <el-option
                v-for="(label, key) in statuses"
                :key="key"
                :value="key"
                :label="label"
            />
        </el-select>
        <el-table :data="records" empty-text="暂无题目">
            <el-table-column prop="text" label="题干" />
            <el-table-column prop="status" label="最新版本状态" width="150" />
            <el-table-column label="操作" width="100">
                <template #default="{ row }">
                    <el-button
                        link
                        @click.stop="openRecord(row.questionId, row.versionId)"
                        >查看</el-button
                    >
                </template>
            </el-table-column>
        </el-table>
        <el-button :disabled="page === 1 || busy" @click="changePage(-1)"
            >上一页</el-button
        >
        <el-button
            :disabled="records.length < 30 || busy"
            @click="changePage(1)"
            >下一页</el-button
        >
        <section v-if="active" :key="editorKey">
            <h2>{{ draft ? '题目草稿' : '新建题目' }}</h2>
            <div v-if="draft">
                <p>版本 {{ draft.versionNo }} · {{ draft.status }}</p>
                <el-button :disabled="busy" @click="copy(false)"
                    >复制为新版本</el-button
                >
                <el-button :disabled="busy" @click="copy(true)"
                    >复制为新题</el-button
                >
                <el-button
                    v-if="
                        !readOnly &&
                        versions.some(
                            (version) =>
                                version.latest &&
                                version.id === draft?.versionId,
                        )
                    "
                    :disabled="busy || dirty"
                    @click="submit"
                    >提交审核</el-button
                >
                <el-table :data="versions">
                    <el-table-column prop="number" label="版本" />
                    <el-table-column prop="status" label="状态" />
                    <el-table-column label="操作">
                        <template #default="{ row }">
                            <el-button
                                link
                                @click="
                                    open({
                                        questionId: draft!.questionId,
                                        versionId: row.id,
                                    })
                                "
                                >查看</el-button
                            >
                            <el-button
                                link
                                @click="compareWith(row as DraftVersion)"
                                >对比</el-button
                            >
                        </template>
                    </el-table-column>
                </el-table>
                <div v-if="compared" class="comparison">
                    <div>
                        <h3>版本 {{ draft.versionNo }}</h3>
                        <pre>{{ draft.body }}</pre>
                    </div>
                    <div>
                        <h3>版本 {{ compared.versionNo }}</h3>
                        <pre>{{ compared.body }}</pre>
                    </div>
                </div>
            </div>
            <div v-if="draft && history.length">
                <h3>审核历史</h3>
                <el-table :data="history">
                    <el-table-column prop="reviewer" label="审核人" />
                    <el-table-column prop="decision" label="决定" />
                    <el-table-column prop="comment" label="意见" />
                    <el-table-column prop="reviewedAt" label="审核时间" />
                </el-table>
            </div>
            <el-form label-position="top" :disabled="busy || readOnly">
                <el-form-item label="主题型" required>
                    <el-select
                        v-model="form.primaryCategoryId"
                        filterable
                        @change="changePrimary"
                    >
                        <el-option
                            v-for="item in categories"
                            :key="item.id"
                            :label="item.name"
                            :value="item.id"
                        />
                    </el-select>
                </el-form-item>
                <el-form-item label="副题型">
                    <el-select
                        v-model="form.secondaryCategoryIds"
                        multiple
                        filterable
                        @change="changed"
                    >
                        <el-option
                            v-for="item in secondary"
                            :key="item.id"
                            :label="item.name"
                            :value="item.id"
                        />
                    </el-select>
                </el-form-item>
                <el-form-item label="最低适用年级" required>
                    <el-select v-model="form.minGradeId" @change="changed">
                        <el-option
                            v-for="item in grades"
                            :key="item.id"
                            :label="item.name"
                            :value="item.id"
                        />
                    </el-select>
                </el-form-item>
                <el-form-item label="作答形式" required>
                    <el-select v-model="form.questionTypeId" @change="changed">
                        <el-option
                            v-for="item in lookups.types"
                            :key="item.id"
                            :label="item.name"
                            :value="item.id"
                        />
                    </el-select>
                </el-form-item>
                <el-form-item label="难度系数（越大越简单）">
                    <el-input-number
                        v-model="form.difficulty"
                        :min="0"
                        :max="1"
                        :step="0.001"
                        :precision="3"
                        @change="changed"
                    />
                </el-form-item>
                <el-form-item label="来源年份">
                    <el-input-number
                        v-model="form.sourceYear"
                        :min="1000"
                        :max="9999"
                        :precision="0"
                        @change="changed"
                    />
                </el-form-item>
                <el-form-item label="来源学校">
                    <el-select
                        v-model="form.schoolId"
                        clearable
                        filterable
                        @change="changed"
                    >
                        <el-option
                            v-for="item in lookups.schools"
                            :key="item.id"
                            :label="item.name"
                            :value="item.id"
                        />
                    </el-select>
                </el-form-item>
            </el-form>
            <h3>题干</h3>
            <QuestionEditor
                ref="content"
                label="题干"
                :initial-value="initial?.content"
                :image-resources="images"
                storage-mode
                :readonly="readOnly"
                @change="changed"
            />
            <template v-if="choice">
                <h3>选项</h3>
                <div v-for="(option, index) in options" :key="option.key">
                    <el-checkbox
                        v-model="option.correct"
                        :disabled="readOnly"
                        @change="changed"
                        >正确选项</el-checkbox
                    >
                    <el-button
                        v-if="!readOnly"
                        link
                        @click="removeOption(index)"
                        >移除选项</el-button
                    >
                    <QuestionEditor
                        :ref="(instance) => keepEditor(option.key, instance)"
                        :label="`选项 ${index + 1}`"
                        :initial-value="option.content"
                        :image-resources="images"
                        storage-mode
                        :readonly="readOnly"
                        @change="changed"
                    />
                </div>
                <el-button v-if="!readOnly" @click="addOption"
                    >添加选项</el-button
                >
            </template>
            <template v-else>
                <h3>参考答案</h3>
                <QuestionEditor
                    ref="answer"
                    label="参考答案"
                    :initial-value="initial?.answer ?? undefined"
                    :image-resources="images"
                    storage-mode
                    :readonly="readOnly"
                    @change="changed"
                />
            </template>
            <h3>解析</h3>
            <QuestionEditor
                ref="analysis"
                label="解析"
                :initial-value="initial?.analysis ?? undefined"
                :image-resources="images"
                storage-mode
                :readonly="readOnly"
                @change="changed"
            />
            <div v-if="!readOnly" class="actions">
                <el-button type="primary" :loading="busy" @click="save"
                    >保存草稿</el-button
                >
                <el-button :disabled="busy || !dirty" @click="discardChanges"
                    >放弃当前修改</el-button
                >
                <span role="status">{{
                    dirty ? '有未保存的修改' : status
                }}</span>
            </div>
        </section>
    </main>
</template>

<style scoped>
.workspace {
    max-width: 70rem;
    margin: auto;
    padding: 1rem;
}

.comparison {
    display: grid;
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 1rem;
}

.comparison pre {
    white-space: pre-wrap;
    overflow-wrap: anywhere;
}

.actions {
    display: flex;
    align-items: center;
    gap: 1rem;
    margin: 1rem 0;
}
</style>
