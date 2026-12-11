<script setup lang="ts">
import type { Editor } from '@tiptap/vue-3'
import { computed } from 'vue'
import type { MathSelection } from './extensions'

const props = defineProps<{
    editor: Editor
    revision: number
    storageMode?: boolean
}>()
const emit = defineEmits<{ math: [type: MathSelection['type']]; image: [] }>()
const formatting = [
    ['加粗', 'bold', () => props.editor.chain().focus().toggleBold().run()],
    ['斜体', 'italic', () => props.editor.chain().focus().toggleItalic().run()],
    [
        '下划线',
        'underline',
        () => props.editor.chain().focus().toggleUnderline().run(),
    ],
    [
        '删除线',
        'strike',
        () => props.editor.chain().focus().toggleStrike().run(),
    ],
    [
        '上标',
        'superscript',
        () =>
            props.editor
                .chain()
                .focus()
                .unsetSubscript()
                .toggleSuperscript()
                .run(),
    ],
    [
        '下标',
        'subscript',
        () =>
            props.editor
                .chain()
                .focus()
                .unsetSuperscript()
                .toggleSubscript()
                .run(),
    ],
    [
        '有序列表',
        'orderedList',
        () => props.editor.chain().focus().toggleOrderedList().run(),
    ],
    [
        '无序列表',
        'bulletList',
        () => props.editor.chain().focus().toggleBulletList().run(),
    ],
] as const
const allowedFormatting = computed(() =>
    formatting.filter(
        ([, name]) =>
            !props.storageMode ||
            !['strike', 'orderedList', 'bulletList'].includes(name),
    ),
)
const tables = [
    ['添加行', () => props.editor.chain().focus().addRowAfter().run()],
    ['删除行', () => props.editor.chain().focus().deleteRow().run()],
    ['添加列', () => props.editor.chain().focus().addColumnAfter().run()],
    ['删除列', () => props.editor.chain().focus().deleteColumn().run()],
    ['合并单元格', () => props.editor.chain().focus().mergeCells().run()],
    ['拆分单元格', () => props.editor.chain().focus().splitCell().run()],
    ['删除表格', () => props.editor.chain().focus().deleteTable().run()],
] as const
const state = computed(() => {
    void props.revision
    const image = props.editor.isActive('image')
    return {
        undo: props.editor.can().undo(),
        redo: props.editor.can().redo(),
        table: props.editor.isActive('table'),
        marks: formatting
            .filter(([, kind]) => props.editor.isActive(kind))
            .map(([, kind]) => kind),
        image,
        width: image ? Number(props.editor.getAttributes('image').width) : 65,
    }
})
function align(align: string) {
    props.editor.chain().focus().updateAttributes('image', { align }).run()
}
function width(value: number | undefined) {
    if (typeof value === 'number')
        props.editor.commands.updateAttributes('image', { width: value })
}
</script>

<template>
    <div class="editor-tools" aria-label="编辑工具">
        <div class="tool-row">
            <el-button
                size="small"
                :disabled="!state.undo"
                @click="editor.chain().focus().undo().run()"
                >撤销</el-button
            >
            <el-button
                size="small"
                :disabled="!state.redo"
                @click="editor.chain().focus().redo().run()"
                >重做</el-button
            >
            <el-button
                v-for="[label, name, run] in allowedFormatting"
                :key="name"
                size="small"
                :type="state.marks.includes(name) ? 'primary' : 'default'"
                :aria-pressed="state.marks.includes(name)"
                @click="run()"
                >{{ label }}</el-button
            >
        </div>
        <div class="tool-row">
            <el-button
                size="small"
                type="primary"
                plain
                @click="emit('math', 'inlineMath')"
                >行内公式</el-button
            >
            <el-button
                size="small"
                type="primary"
                plain
                @click="emit('math', 'blockMath')"
                >独立公式</el-button
            >
            <el-button size="small" @click="emit('image')">插入图片</el-button>
            <el-button
                size="small"
                :disabled="state.table"
                @click="
                    editor
                        .chain()
                        .focus()
                        .insertTable({ rows: 3, cols: 3, withHeaderRow: true })
                        .run()
                "
                >插入表格</el-button
            >
        </div>
        <div v-if="state.table" class="tool-row">
            <el-button
                v-for="[label, run] in tables"
                :key="label"
                size="small"
                @click="run()"
                >{{ label }}</el-button
            >
        </div>
        <div v-if="state.image && !storageMode" class="tool-row">
            <span>宽度 %</span>
            <el-input-number
                :model-value="state.width"
                size="small"
                aria-label="图片宽度百分比"
                :min="10"
                :max="100"
                :step="5"
                :precision="0"
                @change="width"
            />
            <el-button size="small" @click="align('left')">左对齐</el-button>
            <el-button size="small" @click="align('center')">居中</el-button>
            <el-button size="small" @click="align('right')">右对齐</el-button>
            <el-button
                size="small"
                type="danger"
                plain
                @click="editor.chain().focus().deleteSelection().run()"
                >删除图片</el-button
            >
        </div>
    </div>
</template>

<style scoped>
.editor-tools {
    background: #f7faf9;
    border-bottom: 1px solid #dce7e3;
    padding: 0.55rem;
    display: grid;
    gap: 0.4rem;
}
.tool-row {
    display: flex;
    flex-wrap: wrap;
    align-items: center;
    gap: 0.3rem;
    font-size: 0.85rem;
}
.tool-row :deep(.el-button + .el-button) {
    margin-left: 0;
}
</style>
