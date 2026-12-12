<script setup lang="ts">
import type { FormInstance, FormRules } from 'element-plus'
import { computed, onMounted, reactive, ref } from 'vue'
import {
    createChild,
    createStage,
    deleteClassification,
    listStages,
    listSubjects,
    setClassificationStatus,
    taxonomyError,
    updateClassification,
} from '../api/taxonomy'
import type {
    Classification,
    ClassificationDetails,
    EditableLevel,
    ParentLevel,
} from '../api/taxonomy'
import TaxonomyDetails from '../components/TaxonomyDetails.vue'
import TaxonomyTree from '../components/TaxonomyTree.vue'
import { useAuthStore } from '../stores/auth'
import { levels, taxonomyActions } from '../taxonomy/tree'
import type { TreeNode } from '../taxonomy/tree'
import { useTaxonomyTree } from '../taxonomy/useTaxonomyTree'

const auth = useAuthStore()
const canWrite = computed(() => auth.hasAnyRole(['ADMIN']))
const tree = useTaxonomyTree()
const { nodes, selectedKey, selected, loading, error } = tree
const stages = ref<Classification[]>([])
const subjects = ref<Classification[]>([])
const stageId = ref<number>()
const subjectId = ref<number>()
const statusFilter = ref<'all' | 'enabled' | 'disabled'>('all')
const stagesLoading = ref(false)
const subjectsLoading = ref(false)
const filtersError = ref('')
const message = ref('')
const actionError = ref('')
let subjectRequest = 0

const editor = ref<
    { mode: 'create' | 'edit'; target: TreeNode } | { mode: 'stage' } | null
>(null)
const dialogOpen = ref(false)
const form = ref<FormInstance>()
const model = reactive<ClassificationDetails & { code: string }>({
    name: '',
    sortOrder: 0,
    code: '',
})
const rules: FormRules<typeof model> = {
    code: [
        {
            required: true,
            pattern: /^[A-Za-z0-9]{1,16}$/,
            message: '请输入 1 至 16 位英文字母或数字。',
        },
    ],
    name: [
        {
            required: true,
            whitespace: true,
            max: 100,
            message: '请输入分类名称，最多 100 个字符。',
        },
    ],
    sortOrder: [
        {
            type: 'integer',
            min: 0,
            max: 4294967295,
            message: '排序须为 0 至 4294967295 之间的整数。',
        },
    ],
}
const saving = ref(false)
const changingStatus = ref(false)
const busy = computed(
    () => saving.value || changingStatus.value || loading.value,
)
const creatingSubject = computed(
    () =>
        editor.value?.mode === 'create' &&
        editor.value.target.level === 'stage',
)

function refresh(preferred = selectedKey.value) {
    const active =
        !canWrite.value || statusFilter.value === 'enabled'
            ? true
            : statusFilter.value === 'disabled'
              ? false
              : undefined
    return tree.refresh(
        { stageId: stageId.value, subjectId: subjectId.value, active },
        preferred,
    )
}

async function loadStages() {
    stagesLoading.value = true
    try {
        stages.value = await listStages()
        if (
            stageId.value !== undefined &&
            !stages.value.some((item) => item.id === stageId.value)
        ) {
            stageId.value = undefined
            subjectId.value = undefined
            subjects.value = []
        }
    } catch (failure) {
        filtersError.value = taxonomyError(
            failure,
            '学段加载失败，请重试。',
            '学段加载冲突，请重试。',
        )
    } finally {
        stagesLoading.value = false
    }
}

async function loadSubjects(id: number | undefined) {
    const request = ++subjectRequest
    if (id === undefined) {
        subjects.value = []
        subjectsLoading.value = false
        return
    }
    subjectsLoading.value = true
    try {
        const result = await listSubjects(id)
        if (request === subjectRequest) {
            subjects.value = result
            if (!result.some((item) => item.id === subjectId.value))
                subjectId.value = undefined
        }
    } catch (failure) {
        if (request === subjectRequest) {
            subjects.value = []
            subjectId.value = undefined
            filtersError.value = taxonomyError(
                failure,
                '科目加载失败，请重试。',
                '科目加载冲突，请重试。',
            )
        }
    } finally {
        if (request === subjectRequest) subjectsLoading.value = false
    }
}

function changeStage() {
    subjectId.value = undefined
    subjects.value = []
    filtersError.value = ''
    actionError.value = ''
    void loadSubjects(stageId.value)
    void refresh(null)
}

function changeTreeFilter() {
    actionError.value = ''
    void refresh()
}

async function retry() {
    filtersError.value = ''
    actionError.value = ''
    await loadStages()
    await loadSubjects(stageId.value)
    await refresh()
}

onMounted(retry)

function select(key: string) {
    selectedKey.value = key
    actionError.value = ''
    message.value = ''
}

function openEditor(mode: 'create' | 'edit' | 'stage') {
    if (busy.value) return
    const node = selected.value
    if (mode === 'stage') {
        if (!canWrite.value) return
        editor.value = { mode }
    } else {
        if (!node || !taxonomyActions(canWrite.value, node)[mode]) return
        editor.value = { mode, target: node }
    }
    model.name = mode === 'edit' && node ? node.name : ''
    model.sortOrder = mode === 'edit' && node ? node.sortOrder : 0
    model.code = ''
    actionError.value = ''
    message.value = ''
    dialogOpen.value = true
    form.value?.clearValidate()
}

async function save() {
    const entry = editor.value
    if (!entry || !form.value || saving.value) return
    if (
        entry.mode === 'stage'
            ? !canWrite.value
            : !taxonomyActions(canWrite.value, entry.target)[entry.mode]
    )
        return
    saving.value = true
    actionError.value = ''
    try {
        if (!(await form.value.validate().catch(() => false))) return
        const details = { name: model.name.trim(), sortOrder: model.sortOrder }
        if (entry.mode === 'stage') {
            const stage = await createStage(details)
            dialogOpen.value = false
            stageId.value = undefined
            subjectId.value = undefined
            subjects.value = []
            statusFilter.value = 'all'
            message.value = '学段已创建。'
            await loadStages()
            await refresh(`stage:${stage.id}`)
            return
        }
        const { mode, target } = entry
        const result =
            mode === 'create'
                ? await createChild(
                      target.level as ParentLevel,
                      target.id,
                      creatingSubject.value
                          ? { ...details, code: model.code }
                          : details,
                  )
                : await updateClassification(
                      target.level as EditableLevel,
                      target.id,
                      details,
                  )
        const level =
            mode === 'create'
                ? levels[levels.indexOf(target.level) + 1]
                : target.level
        dialogOpen.value = false
        message.value = mode === 'create' ? '分类已创建。' : '分类已保存。'
        if (mode === 'create' && statusFilter.value === 'disabled')
            statusFilter.value = 'all'
        if (creatingSubject.value && stageId.value === target.id) {
            subjectId.value = undefined
            await loadSubjects(target.id)
        }
        await refresh(`${level}:${result.id}`)
    } catch (failure) {
        actionError.value = taxonomyError(
            failure,
            '保存分类失败。',
            entry.mode === 'stage'
                ? '该学段名称已存在。'
                : creatingSubject.value
                  ? '请检查科目编码是否全库唯一、同一学段下是否已有同名科目，以及学段是否启用。'
                  : '分类保存冲突，请检查父级是否已停用。',
        )
    } finally {
        saving.value = false
    }
}

async function removeSelected() {
    const node = selected.value
    if (
        !node ||
        busy.value ||
        !canWrite.value ||
        (node.level !== 'stage' &&
            node.level !== 'subject' &&
            node.level !== 'section')
    )
        return
    saving.value = true
    actionError.value = ''
    message.value = ''
    try {
        await deleteClassification(node.level, node.id)
        if (node.level === 'stage') {
            if (stageId.value === node.id) {
                stageId.value = undefined
                subjectId.value = undefined
                subjects.value = []
            }
            await loadStages()
        } else if (node.level === 'subject') {
            if (subjectId.value === node.id) subjectId.value = undefined
            await loadSubjects(stageId.value)
        }
        await refresh(node.parent?.key ?? null)
        message.value = '已删除“' + node.name + '”。'
    } catch (failure) {
        actionError.value = taxonomyError(
            failure,
            '删除失败。',
            node.level === 'stage'
                ? '该学段下仍有年级或科目，无法删除。'
                : node.level === 'subject'
                  ? '该科目仍有关联板块或题目，无法删除。'
                  : '该板块下仍有知识点（含已停用），无法删除。',
        )
    } finally {
        saving.value = false
    }
}

async function toggleStatus() {
    const target = selected.value
    if (!target || busy.value || !taxonomyActions(canWrite.value, target).edit)
        return
    changingStatus.value = true
    actionError.value = ''
    message.value = ''
    try {
        await setClassificationStatus(
            target.level as EditableLevel,
            target.id,
            !target.active,
        )
        message.value = target.active ? '分类已停用。' : '分类已启用。'
        await refresh(target.key)
    } catch (failure) {
        actionError.value = taxonomyError(
            failure,
            '更新分类状态失败。',
            target.active
                ? '无法停用该分类（409）。请先停用启用的子分类，再重试。'
                : '无法启用该分类（409）。请先启用其父级分类，再重试。',
        )
    } finally {
        changingStatus.value = false
    }
}
</script>

<template>
    <main class="page">
        <h1>分类管理</h1>
        <el-alert
            v-if="message"
            class="notice"
            type="success"
            :title="message"
            :closable="false"
            show-icon
        />
        <el-alert
            v-if="error || filtersError"
            class="notice"
            type="error"
            :title="error || filtersError"
            :closable="false"
            show-icon
        />
        <el-alert
            v-if="actionError && !dialogOpen"
            class="notice"
            type="error"
            :title="actionError"
            :closable="false"
            show-icon
        />
        <div class="taxonomy-layout">
            <el-card shadow="never">
                <template #header>
                    <div class="tree-heading">
                        <strong>分类树</strong>
                        <el-button
                            v-if="canWrite"
                            type="primary"
                            :disabled="busy"
                            @click="openEditor('stage')"
                            >新增学段</el-button
                        ><el-button
                            plain
                            type="primary"
                            :loading="
                                loading || stagesLoading || subjectsLoading
                            "
                            :disabled="saving || changingStatus"
                            @click="retry"
                            >刷新</el-button
                        >
                    </div>
                </template>
                <el-form
                    label-position="top"
                    class="filters"
                    :disabled="saving || changingStatus"
                >
                    <el-form-item label="学段">
                        <el-select
                            v-model="stageId"
                            clearable
                            placeholder="全部学段"
                            :loading="stagesLoading"
                            @change="changeStage"
                        >
                            <el-option
                                v-for="stage in stages"
                                :key="stage.id"
                                :label="stage.name"
                                :value="stage.id"
                            />
                        </el-select>
                    </el-form-item>
                    <el-form-item label="科目">
                        <el-select
                            v-model="subjectId"
                            clearable
                            :placeholder="
                                stageId === undefined
                                    ? '请先选择学段'
                                    : '全部科目'
                            "
                            :disabled="stageId === undefined"
                            :loading="subjectsLoading"
                            @change="changeTreeFilter"
                        >
                            <el-option
                                v-for="subject in subjects"
                                :key="subject.id"
                                :label="`${subject.name}（${subject.code}）`"
                                :value="subject.id"
                            />
                        </el-select>
                    </el-form-item>
                    <el-form-item v-if="canWrite" label="启用状态">
                        <el-select
                            v-model="statusFilter"
                            @change="changeTreeFilter"
                        >
                            <el-option label="全部状态" value="all" />
                            <el-option label="已启用" value="enabled" />
                            <el-option label="已停用" value="disabled" />
                        </el-select>
                    </el-form-item>
                </el-form>
                <p v-if="loading" role="status">加载分类树…</p>
                <TaxonomyTree
                    v-else-if="nodes.length"
                    :nodes="nodes"
                    :selected-key="selectedKey"
                    @select="select"
                />
                <el-alert
                    v-else-if="
                        !canWrite &&
                        !stagesLoading &&
                        !stages.length &&
                        !error &&
                        !filtersError
                    "
                    type="info"
                    :closable="false"
                    title="暂无可管理的分类。请联系管理员分配上传或审核范围后点击刷新。"
                />
                <p v-else-if="!error && !stagesLoading">
                    当前筛选条件下没有分类。
                </p>
            </el-card>
            <el-card shadow="never">
                <template #header><strong>分类详情</strong></template>
                <TaxonomyDetails
                    v-if="selected"
                    :node="selected"
                    :can-write="canWrite"
                    :busy="busy"
                    @create="openEditor('create')"
                    @edit="openEditor('edit')"
                    @status="toggleStatus"
                    @remove="removeSelected"
                />
                <p v-else>选择左侧分类查看详情。</p>
            </el-card>
        </div>
        <el-dialog
            v-if="editor"
            v-model="dialogOpen"
            :title="
                editor.mode === 'stage'
                    ? '新增学段'
                    : creatingSubject
                      ? '新增科目'
                      : editor.mode === 'edit'
                        ? '编辑分类'
                        : '新增分类'
            "
            width="min(92vw, 32rem)"
            :close-on-click-modal="!saving"
            :close-on-press-escape="!saving"
            :show-close="!saving"
        >
            <el-alert
                v-if="actionError"
                class="notice"
                type="error"
                :title="actionError"
                :closable="false"
                show-icon
            />
            <p v-if="editor.mode === 'create'">
                父级分类：{{ editor.target.name }}（{{ editor.target.code }}）
            </p>
            <el-form
                ref="form"
                :model="model"
                :rules="rules"
                label-position="top"
                :disabled="saving"
                @submit.prevent="save"
            >
                <el-form-item
                    :label="
                        creatingSubject
                            ? '科目名称'
                            : editor.mode === 'stage'
                              ? '学段名称'
                              : '分类名称'
                    "
                    prop="name"
                >
                    <el-input
                        v-model="model.name"
                        maxlength="100"
                        :placeholder="
                            creatingSubject
                                ? '请输入科目名称，如数学、英语'
                                : '请输入分类名称'
                        "
                    />
                </el-form-item>
                <el-form-item
                    v-if="creatingSubject"
                    label="科目编码"
                    prop="code"
                >
                    <el-input
                        v-model.trim="model.code"
                        maxlength="16"
                        placeholder="如 GZMath，全库唯一，区分大小写"
                    />
                </el-form-item>
                <el-form-item label="显示排序" prop="sortOrder">
                    <el-input-number
                        v-model="model.sortOrder"
                        :min="0"
                        :max="4294967295"
                        :precision="0"
                    />
                </el-form-item>
                <el-button type="primary" native-type="submit" :loading="saving"
                    >保存</el-button
                >
            </el-form>
        </el-dialog>
    </main>
</template>

<style scoped>
.taxonomy-layout {
    display: grid;
    grid-template-columns: minmax(20rem, 1fr) minmax(0, 1.3fr);
    align-items: start;
    gap: 1rem;
}
.tree-heading {
    display: flex;
    align-items: center;
    justify-content: space-between;
}
.filters :deep(.el-select) {
    width: 100%;
}
@media (max-width: 700px) {
    .taxonomy-layout {
        grid-template-columns: 1fr;
    }
}
</style>
