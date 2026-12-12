<script setup lang="ts">
import { computed, ref } from 'vue'
import {
    createChild,
    taxonomyError,
    type Classification,
} from '../../api/taxonomy'
import type { KnowledgePoint } from './categoryOptions'

const props = defineProps<{
    points: KnowledgePoint[]
    initialPoint?: number
    secondary: boolean
}>()
const emit = defineEmits<{
    cancel: []
    created: [point: KnowledgePoint, category: Classification]
}>()
const pointId = ref(props.initialPoint)
const point = computed(() =>
    props.points.find((item) => item.id === pointId.value),
)
const name = ref('')
const saving = ref(false)
const error = ref('')
async function create() {
    const parent = point.value
    const value = name.value.trim()
    if (!parent || !value || saving.value) return
    saving.value = true
    error.value = ''
    try {
        const result = await createChild('point', parent.id, { name: value })
        emit('created', parent, result)
    } catch (failure) {
        error.value = taxonomyError(
            failure,
            '题型创建失败，请重试。',
            '分类已发生变化，请检查知识点是否仍启用。',
        )
    } finally {
        saving.value = false
    }
}
</script>

<template>
    <el-dialog
        :model-value="true"
        append-to-body
        width="min(92vw, 540px)"
        :title="secondary ? '新增副题型' : '新增主题型'"
        :close-on-click-modal="false"
        :close-on-press-escape="!saving"
        :show-close="!saving"
        @close="emit('cancel')"
    >
        <el-alert
            v-if="error"
            type="error"
            :title="error"
            show-icon
            @close="error = ''"
        />
        <el-form
            label-position="top"
            :disabled="saving"
            @submit.prevent="create"
        >
            <el-form-item label="所属知识点" required>
                <el-select
                    v-model="pointId"
                    filterable
                    placeholder="搜索学段、科目、板块或知识点"
                    no-data-text="请先在分类管理中添加知识点"
                >
                    <el-option
                        v-for="item in points"
                        :key="item.id"
                        :value="item.id"
                        :label="item.name"
                    />
                </el-select>
            </el-form-item>
            <el-form-item label="题型名称" required>
                <el-input
                    v-model="name"
                    maxlength="100"
                    show-word-limit
                    placeholder="请输入题型名称"
                />
            </el-form-item>
            <p>
                创建后自动选中。即使放弃本次题目编辑，公共分类中也会保留该题型。
            </p>
        </el-form>
        <template #footer>
            <el-button :disabled="saving" @click="emit('cancel')"
                >取消</el-button
            >
            <el-button
                type="primary"
                :disabled="!point || !name.trim()"
                :loading="saving"
                @click="create"
                >创建并选中</el-button
            >
        </template>
    </el-dialog>
</template>
<style scoped>
p {
    font-size: 13px;
    color: #63708a;
    line-height: 1.6;
}
</style>
