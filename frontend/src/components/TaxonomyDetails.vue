<script setup lang="ts">
import { computed } from 'vue'
import { levelNames, levels, taxonomyActions } from '../taxonomy/tree'
import type { TreeNode } from '../taxonomy/tree'

const props = defineProps<{
    node: TreeNode
    canWrite: boolean
    busy: boolean
}>()
defineEmits<{ create: []; edit: []; status: []; remove: [] }>()
const actions = computed(() => taxonomyActions(props.canWrite, props.node))
</script>

<template>
    <div>
        <el-descriptions :column="1" border>
            <el-descriptions-item label="分类名称">{{
                node.name
            }}</el-descriptions-item>
            <el-descriptions-item label="分类编码"
                ><code>{{ node.code }}</code></el-descriptions-item
            >
            <el-descriptions-item label="分类级别">{{
                levelNames[node.level]
            }}</el-descriptions-item>
            <el-descriptions-item label="父级分类">{{
                node.parent ? `${node.parent.name}（${node.parent.code}）` : '—'
            }}</el-descriptions-item>
            <el-descriptions-item label="状态">{{
                node.active ? '已启用' : '已停用'
            }}</el-descriptions-item>
            <el-descriptions-item label="显示排序">{{
                node.sortOrder
            }}</el-descriptions-item>
            <el-descriptions-item label="当前可见子分类">{{
                node.children.length
            }}</el-descriptions-item>
        </el-descriptions>
        <div v-if="actions.create || canWrite" class="actions">
            <el-button
                v-if="actions.create"
                type="primary"
                :disabled="busy"
                @click="$emit('create')"
            >
                新增{{ levelNames[levels[levels.indexOf(node.level) + 1]] }}
            </el-button>
            <el-button
                v-if="actions.edit"
                :disabled="busy"
                @click="$emit('edit')"
                >编辑</el-button
            >
            <el-button
                v-if="actions.edit"
                :type="node.active ? 'danger' : 'success'"
                plain
                :loading="busy"
                @click="$emit('status')"
            >
                {{ node.active ? '停用' : '启用' }}
            </el-button>
            <el-popconfirm
                v-if="
                    canWrite &&
                    (node.level === 'stage' ||
                        node.level === 'subject' ||
                        node.level === 'section')
                "
                :key="node.key"
                :title="`确认删除${levelNames[node.level]}“${node.name}”吗？`"
                confirm-button-text="删除"
                cancel-button-text="取消"
                @confirm="$emit('remove')"
            >
                <template #reference
                    ><el-button type="danger" plain :disabled="busy"
                        >删除{{ levelNames[node.level] }}</el-button
                    ></template
                >
            </el-popconfirm>
        </div>
    </div>
</template>

<style scoped>
.actions {
    display: flex;
    flex-wrap: wrap;
    gap: 0.5rem;
    margin-top: 1rem;
}
.actions :deep(.el-button + .el-button) {
    margin-left: 0;
}
</style>
