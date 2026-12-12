<script setup lang="ts">
import { computed, onMounted, ref, shallowRef } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import type { JSONContent } from '@tiptap/core'
import { Search, Refresh, Plus, View, EditPen } from '@element-plus/icons-vue'
import { useAuthStore } from '../../stores/auth'
import { ElMessageBox } from 'element-plus'
import CreateCategoryDialog from './CreateCategoryDialog.vue'
import {
    categoryOptions,
    compatibleSelections,
    knowledgePoints,
    type KnowledgePoint,
} from './categoryOptions'
import { getClassificationTree, type Classification } from '../../api/taxonomy'
import {
    copyDraft,
    reviews,
    type ReviewEntry,
    listVersions,
    submitDraft,
    getDraft,
    listDrafts,
    loadLookups,
    uploadSubjects,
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
const auth = useAuthStore()
const keyword = ref('')
const preview = ref(false)
const tab = ref('content')
const tabs = { content: '题目内容', versions: '版本管理', history: '审核记录' }
const selectedId = ref('')
const tones = {
    DRAFT: 'info',
    PENDING: 'warning',
    APPROVED: 'success',
    REJECTED: 'danger',
} as const
function tone(key: string) {
    return tones[key as keyof typeof tones] ?? 'info'
}
function label(key: string) {
    return statuses[key as keyof typeof statuses] ?? key
}
const statusFilter = ref('')
const statuses = {
    DRAFT: '草稿',
    PENDING: '待审核',
    APPROVED: '已通过',
    REJECTED: '已驳回',
}
const matches = computed(() => {
    const term = keyword.value.trim().toLowerCase()
    return term
        ? records.value.filter((item) =>
              [
                  item.text,
                  item.subject,
                  item.grade,
                  item.type,
                  item.uploader,
                  item.questionId,
              ].some((value) => value.toLowerCase().includes(term)),
          )
        : records.value
})
const filters = computed(() => [
    { key: '', name: '全部', count: matches.value.length },
    ...Object.entries(statuses).map(([key, name]) => ({
        key,
        name,
        count: matches.value.filter((item) => item.status === key).length,
    })),
])
const filtered = computed(() =>
    statusFilter.value
        ? matches.value.filter((item) => item.status === statusFilter.value)
        : matches.value,
)
const lookups = ref<Lookups>({ grades: [], types: [], schools: [] })
const points = ref<KnowledgePoint[]>([])
const uploadIds = ref(new Set<string>())
const admin = computed(() => auth.hasAnyRole(['ADMIN']))
const canCreate = computed(() => admin.value || uploadIds.value.size > 0)
function permitted(subject: string) {
    return admin.value || uploadIds.value.has(subject)
}
const categories = computed(() => categoryOptions(points.value))
const authorizedPoints = computed(() =>
    points.value.filter((point) => permitted(point.subject)),
)
const canEditVersion = computed(() => {
    if (!draft.value) return canCreate.value
    const category = categories.value.find(
        (item) => item.id === draft.value?.body.primaryCategoryId,
    )
    return admin.value || (!!category && permitted(category.subject))
})
const visibleCategories = computed(() =>
    readOnly.value
        ? categories.value
        : categories.value.filter((item) => permitted(item.subject)),
)
const categoryTarget = ref<'primary' | 'secondary' | null>(null)
const availablePoints = computed(() =>
    categoryTarget.value === 'secondary'
        ? authorizedPoints.value.filter(
              (point) => point.subject === primary.value?.subject,
          )
        : authorizedPoints.value,
)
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
const readOnly = computed(
    () =>
        !canEditVersion.value ||
        preview.value ||
        (!!draft.value && draft.value.status !== 'DRAFT'),
)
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
        points.value = knowledgePoints(tree)
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
})

onBeforeRouteLeave(confirmDiscard)

async function confirmDiscard() {
    if (busy.value) return false
    if (!dirty.value) return true
    try {
        await ElMessageBox.confirm(
            '当前修改尚未保存，确定离开当前编辑吗？',
            '未保存的修改',
            { confirmButtonText: '放弃修改', cancelButtonText: '继续编辑' },
        )
        return true
    } catch {
        return false
    }
}

async function refresh() {
    const [rows, ids] = await Promise.all([listDrafts(), uploadSubjects()])
    records.value = rows
    uploadIds.value = new Set(ids.map(String))
}

async function reload() {
    busy.value = true
    error.value = ''
    try {
        const [tree] = await Promise.all([
            getClassificationTree({ active: true }),
            refresh(),
        ])
        points.value = knowledgePoints(tree)
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
}

function editPreview() {
    preview.value = false
    tab.value = 'content'
}

async function closeEditor() {
    if (!(await confirmDiscard())) return
    dirty.value = false
    active.value = false
    error.value = ''
}

async function discardChanges() {
    if (!(await confirmDiscard())) return
    dirty.value = false
    await open(draft.value ?? undefined)
}

async function open(
    item?: Pick<Summary, 'questionId' | 'versionId'>,
    viewOnly = false,
) {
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
        } else {
            versions.value = []
            history.value = []
        }
        preview.value = viewOnly
        tab.value = 'content'
        selectedId.value = result?.questionId ?? ''
        compared.value = null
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
        const result = await getDraft(draft.value.questionId, version.id)
        await preload([
            result.body.content,
            result.body.answer,
            result.body.analysis,
            ...result.body.options.map((item) => item.content),
        ])
        compared.value = result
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
    const current = form.value
    Object.assign(
        current,
        compatibleSelections(
            current.primaryCategoryId,
            current.secondaryCategoryIds,
            current.minGradeId,
            categories.value,
            lookups.value.grades,
        ),
    )
    changed()
}

function selectCreatedCategory(
    point: KnowledgePoint,
    category: Classification,
) {
    point.children.push({ ...category, children: [] })
    const id = String(category.id)
    if (categoryTarget.value === 'secondary') {
        form.value.secondaryCategoryIds.push(id)
        changed()
    } else {
        form.value.primaryCategoryId = id
        changePrimary()
    }
    categoryTarget.value = null
}

function changed() {
    if (readOnly.value) return
    dirty.value = true
    changeNo++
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
        selectedId.value = draft.value.questionId
        dirty.value = editing !== changeNo
        status.value = '草稿已保存'
        versions.value = await listVersions(draft.value.questionId)
        await refresh()
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
}
</script>

<template>
    <main class="workspace">
        <div class="sheet">
            <div class="heading">
                <h1>我的题目</h1>
                <span class="scope"
                    >{{
                        auth.hasAnyRole(['ADMIN']) ? '全部上传人' : '本人上传'
                    }}
                    · {{ records.length }} 道</span
                >
                <el-button :icon="Refresh" :disabled="busy" @click="reload"
                    >刷新</el-button
                >
                <el-button
                    type="primary"
                    :icon="Plus"
                    :disabled="busy || !canCreate"
                    @click="open()"
                    >新建题目</el-button
                >
            </div>
            <el-alert
                v-if="!busy && !error && !canCreate"
                title="尚未分配上传范围。请联系管理员授权后点击刷新，已有题目仍可查看。"
                type="warning"
                :closable="false"
            />
            <div class="tools">
                <div class="buttons" role="group" aria-label="审核状态">
                    <el-button
                        v-for="item in filters"
                        :key="item.key"
                        :type="
                            statusFilter === item.key ? 'primary' : 'default'
                        "
                        :aria-pressed="statusFilter === item.key"
                        @click="statusFilter = item.key"
                        >{{ item.name
                        }}<span class="count">{{ item.count }}</span></el-button
                    >
                </div>
                <el-input
                    v-model="keyword"
                    clearable
                    :prefix-icon="Search"
                    placeholder="搜索题干、科目、编号或上传人"
                    aria-label="搜索题目"
                />
            </div>
            <el-alert
                v-if="error && !active"
                :title="error"
                type="error"
                show-icon
                @close="error = ''"
            />
            <el-table
                :data="filtered"
                row-key="questionId"
                :current-row-key="selectedId"
                highlight-current-row
                :max-height="'calc(100dvh - 255px)'"
                :empty-text="
                    busy
                        ? '正在加载题目…'
                        : records.length
                          ? '没有匹配的题目'
                          : '暂无题目'
                "
            >
                <el-table-column prop="questionId" label="编号" width="74" />
                <el-table-column
                    prop="text"
                    label="题干"
                    min-width="270"
                    show-overflow-tooltip
                >
                    <template #default="{ row }">{{
                        row.text || '（非文本题干）'
                    }}</template>
                </el-table-column>
                <el-table-column
                    prop="subject"
                    label="科目"
                    width="84"
                    show-overflow-tooltip
                />
                <el-table-column prop="grade" label="年级" width="92" />
                <el-table-column prop="type" label="作答形式" width="108" />
                <el-table-column
                    v-if="auth.hasAnyRole(['ADMIN'])"
                    prop="uploader"
                    label="上传人"
                    width="104"
                    show-overflow-tooltip
                />
                <el-table-column label="审核状态" width="104"
                    ><template #default="{ row }"
                        ><el-tag :type="tone(row.status)" round>{{
                            label(row.status)
                        }}</el-tag></template
                    ></el-table-column
                >
                <el-table-column label="操作" fixed="right" width="166"
                    ><template #default="{ row }">
                        <el-button
                            size="small"
                            type="primary"
                            plain
                            :icon="View"
                            :disabled="busy"
                            @click="open(row as Summary, true)"
                            >查看</el-button
                        >
                        <el-button
                            v-if="
                                row.status === 'DRAFT' &&
                                permitted(row.subjectId)
                            "
                            size="small"
                            :icon="EditPen"
                            type="primary"
                            :disabled="busy"
                            @click="open(row as Summary)"
                            >编辑</el-button
                        >
                    </template></el-table-column
                >
            </el-table>
        </div>
        <el-dialog
            v-model="active"
            class="question-modal"
            width="min(95vw, 1440px)"
            top="4vh"
            destroy-on-close
            :before-close="closeEditor"
            :close-on-click-modal="false"
            :show-close="false"
        >
            <template #header>
                <div class="heading">
                    <h2>
                        {{
                            !draft
                                ? '新建题目'
                                : readOnly
                                  ? '查看题目'
                                  : '编辑题目'
                        }}
                    </h2>
                    <template v-if="draft"
                        ><span
                            >#{{ draft.questionId }} · V{{
                                draft.versionNo
                            }}</span
                        ><el-tag :type="tone(draft.status)">{{
                            label(draft.status)
                        }}</el-tag></template
                    >
                    <el-button
                        class="close"
                        :disabled="busy"
                        @click="closeEditor"
                        >关闭</el-button
                    >
                </div>
                <div
                    v-if="draft"
                    class="buttons tabs"
                    role="group"
                    aria-label="题目详情"
                >
                    <el-button
                        v-for="(name, key) in tabs"
                        :key="key"
                        :type="tab === key ? 'primary' : 'default'"
                        :aria-pressed="tab === key"
                        @click="tab = key"
                        >{{ name }}</el-button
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
            <section :key="editorKey">
                <div v-show="tab === 'content'" class="columns">
                    <article>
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
                            <div
                                v-for="(option, index) in options"
                                :key="option.key"
                            >
                                <el-checkbox
                                    v-model="option.correct"
                                    :disabled="readOnly"
                                    @change="changed"
                                    >正确选项</el-checkbox
                                >
                                <el-button
                                    v-if="!readOnly"
                                    type="danger"
                                    plain
                                    @click="removeOption(index)"
                                    >移除选项</el-button
                                >
                                <QuestionEditor
                                    :ref="
                                        (instance) =>
                                            keepEditor(option.key, instance)
                                    "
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
                    </article>
                    <aside>
                        <h3>题目属性</h3>
                        <el-form
                            label-position="top"
                            :disabled="busy || readOnly"
                        >
                            <el-form-item class="category-field" required>
                                <template #label>
                                    <span>主题型</span>
                                    <el-button
                                        v-if="!readOnly"
                                        size="small"
                                        type="primary"
                                        plain
                                        :icon="Plus"
                                        @click.prevent="
                                            categoryTarget = 'primary'
                                        "
                                        >新增主题型</el-button
                                    >
                                </template>
                                <el-select
                                    v-model="form.primaryCategoryId"
                                    filterable
                                    @change="changePrimary"
                                >
                                    <el-option
                                        v-for="item in visibleCategories"
                                        :key="item.id"
                                        :label="item.name"
                                        :value="item.id"
                                    />
                                </el-select>
                            </el-form-item>
                            <el-form-item class="category-field">
                                <template #label>
                                    <span>副题型</span>
                                    <el-button
                                        v-if="!readOnly"
                                        :disabled="
                                            !primary ||
                                            form.secondaryCategoryIds.length >=
                                                100
                                        "
                                        size="small"
                                        type="primary"
                                        plain
                                        :icon="Plus"
                                        @click.prevent="
                                            categoryTarget = 'secondary'
                                        "
                                        >新增副题型</el-button
                                    >
                                </template>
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
                                <el-select
                                    v-model="form.minGradeId"
                                    @change="changed"
                                >
                                    <el-option
                                        v-for="item in grades"
                                        :key="item.id"
                                        :label="item.name"
                                        :value="item.id"
                                    />
                                </el-select>
                            </el-form-item>
                            <el-form-item label="作答形式" required>
                                <el-select
                                    v-model="form.questionTypeId"
                                    @change="changed"
                                >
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
                    </aside>
                </div>
                <div v-if="draft && tab === 'versions'">
                    <el-table :data="versions">
                        <el-table-column prop="number" label="版本" />
                        <el-table-column label="状态"
                            ><template #default="{ row }"
                                ><el-tag :type="tone(row.status)">{{
                                    label(row.status)
                                }}</el-tag></template
                            ></el-table-column
                        >
                        <el-table-column label="操作">
                            <template #default="{ row }">
                                <el-button
                                    plain
                                    type="primary"
                                    @click="
                                        open(
                                            {
                                                questionId: draft!.questionId,
                                                versionId: row.id,
                                            },
                                            true,
                                        )
                                    "
                                    >查看</el-button
                                >
                                <el-button
                                    plain
                                    type="primary"
                                    @click="compareWith(row as DraftVersion)"
                                    >对比</el-button
                                >
                            </template>
                        </el-table-column>
                    </el-table>
                    <div v-if="compared" class="comparison">
                        <div
                            v-for="(item, index) in [draft, compared]"
                            :key="index + '-' + item.versionId"
                        >
                            <h3>
                                {{ index === 0 ? '当前版本' : '对比版本' }} ·
                                V{{ item.versionNo }}
                            </h3>
                            <p>
                                {{
                                    categories.find(
                                        (c) =>
                                            c.id ===
                                            item.body.primaryCategoryId,
                                    )?.name
                                }}
                                · 难度 {{ item.body.difficulty }}
                            </p>
                            <h4>题干</h4>
                            <QuestionEditor
                                :initial-value="item.body.content"
                                :image-resources="images"
                                readonly
                                storage-mode
                            />
                            <div
                                v-for="(option, i) in item.body.options"
                                :key="i"
                            >
                                <h4>
                                    选项 {{ i + 1 }}
                                    {{ option.correct ? '（正确）' : '' }}
                                </h4>
                                <QuestionEditor
                                    :initial-value="option.content"
                                    :image-resources="images"
                                    readonly
                                    storage-mode
                                />
                            </div>
                            <template v-if="item.body.answer"
                                ><h4>参考答案</h4>
                                <QuestionEditor
                                    :initial-value="item.body.answer"
                                    :image-resources="images"
                                    readonly
                                    storage-mode
                            /></template>
                            <template v-if="item.body.analysis"
                                ><h4>解析</h4>
                                <QuestionEditor
                                    :initial-value="item.body.analysis"
                                    :image-resources="images"
                                    readonly
                                    storage-mode
                            /></template>
                        </div>
                    </div>
                </div>
                <div v-if="draft && tab === 'history'">
                    <el-table :data="history">
                        <el-table-column prop="reviewer" label="审核人" />
                        <el-table-column label="决定"
                            ><template #default="{ row }">{{
                                label(row.decision)
                            }}</template></el-table-column
                        >
                        <el-table-column prop="comment" label="意见" />
                        <el-table-column prop="reviewedAt" label="审核时间" />
                    </el-table>
                </div>
            </section>
            <template #footer>
                <div class="buttons footer">
                    <span role="status">{{
                        dirty ? '有未保存的修改' : status
                    }}</span>
                    <span v-if="draft && !canEditVersion"
                        >当前学段和科目未获上传授权，仅可查看。</span
                    >
                    <template v-if="draft && canEditVersion">
                        <el-button :disabled="busy" @click="copy(true)"
                            >复制为新题</el-button
                        >
                        <el-button
                            :disabled="busy"
                            :type="
                                draft.status !== 'DRAFT' ? 'primary' : 'default'
                            "
                            @click="copy(false)"
                            >复制为新版本</el-button
                        >
                        <el-button
                            v-if="preview && draft.status === 'DRAFT'"
                            type="primary"
                            :disabled="busy"
                            @click="editPreview"
                            >编辑草稿</el-button
                        >
                    </template>
                    <template v-if="!readOnly">
                        <el-button
                            :disabled="busy || !dirty"
                            @click="discardChanges"
                            >放弃修改</el-button
                        >
                        <el-button type="primary" :loading="busy" @click="save"
                            >保存草稿</el-button
                        >
                        <el-button
                            v-if="
                                draft &&
                                versions.some(
                                    (v) =>
                                        v.latest && v.id === draft?.versionId,
                                )
                            "
                            type="success"
                            :disabled="busy || dirty"
                            @click="submit"
                            >提交审核</el-button
                        >
                    </template>
                </div>
            </template>
        </el-dialog>
        <CreateCategoryDialog
            v-if="categoryTarget && active"
            :points="availablePoints"
            :initial-point="primary?.pointId"
            :secondary="categoryTarget === 'secondary'"
            @cancel="categoryTarget = null"
            @created="selectCreatedCategory"
        />
    </main>
</template>
<style scoped>
.category-field :deep(.el-form-item__label) {
    display: flex;
    align-items: center;
    width: 100%;
}
.category-field .el-button {
    margin-left: auto;
}

.workspace {
    padding: 20px;
    min-width: 0;
}
.sheet {
    background: white;
    border-radius: 14px;
    padding: 22px;
    box-shadow: 0 3px 14px #20325508;
}
.heading,
.tools,
.buttons {
    display: flex;
    align-items: center;
    gap: 10px;
    flex-wrap: wrap;
}
.heading h1,
.heading h2 {
    font-size: 20px;
    margin: 0;
    color: #24324a;
}
.scope,
.footer span {
    margin-right: auto;
    color: #71809b;
    font-size: 14px;
}
.close {
    margin-left: auto;
}
.tools {
    justify-content: space-between;
    margin: 20px 0;
}
.tools .el-input {
    width: min(100%, 300px);
}
.buttons .el-button + .el-button,
.heading .el-button + .el-button {
    margin-left: 0;
}
.count {
    font-size: 12px;
    margin-left: 7px;
    opacity: 0.85;
}
.sheet :deep(.el-table) {
    --el-table-header-bg-color: #f5f7fc;
    --el-table-header-text-color: #485671;
    --el-table-current-row-bg-color: #ecf0ff;
    --el-table-row-hover-bg-color: #f5f7ff;
    --el-table-border-color: #eef1f6;
}
.sheet :deep(.el-table__cell) {
    padding: 12px 0;
}
.workspace :deep(.question-modal) {
    display: flex;
    flex-direction: column;
    height: 92dvh;
    margin-bottom: 0;
    border-radius: 14px;
    padding: 0;
    overflow: hidden;
}
.workspace :deep(.question-modal > .el-dialog__header),
.workspace :deep(.question-modal > .el-dialog__footer) {
    padding: 16px 22px;
    box-shadow: 0 0 8px #3038590d;
}
.workspace :deep(.question-modal > .el-dialog__body) {
    padding: 20px;
    overflow: auto;
    background: #f5f7fb;
    flex: 1;
}
.tabs {
    margin-top: 15px;
}
.columns,
.comparison {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(320px, 32%);
    gap: 18px;
    align-items: start;
}
.columns article,
.columns aside,
.comparison > div {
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
.columns :deep(.tiptap[contenteditable='false']) {
    min-height: 2rem;
    color: #28354f;
    line-height: 1.8;
}
.columns :deep(.question-editor:focus-within) {
    border-color: var(--el-color-primary);
}
.columns :deep(.el-input-number) {
    width: 100%;
}
.columns :deep(.el-select__wrapper.is-disabled .el-select__selected-item),
.columns :deep(.el-input.is-disabled input) {
    color: #47536a;
    -webkit-text-fill-color: #47536a;
}
.comparison {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    margin-top: 16px;
}
.comparison :deep(.tiptap) {
    min-height: 2rem;
}
@media (max-width: 960px) {
    .columns,
    .comparison {
        grid-template-columns: minmax(0, 1fr);
    }
    .workspace,
    .sheet {
        padding: 10px;
    }
    .buttons {
        gap: 6px;
    }
    .buttons .el-button {
        padding: 7px 10px;
    }
}
</style>
