<script setup lang="ts">
/* global HTMLElement */
import katex from 'katex'
import { computed, ref, watchPostEffect } from 'vue'
import { mathOptions, type MathSelection } from './extensions'

const props = defineProps<{ selection: MathSelection | null }>()
const emit = defineEmits<{ close: []; save: [latex: string]; remove: [] }>()
const preview = ref<HTMLElement>()
const error = ref('')
const latex = ref('')
const opened = computed(() => props.selection !== null)
watchPostEffect(() => {
    if (!props.selection) latex.value = ''
})
function open() {
    latex.value = props.selection?.latex ?? ''
}
watchPostEffect(() => {
    if (!preview.value || !props.selection) return
    preview.value.replaceChildren()
    error.value = ''
    if (!latex.value.trim()) return
    try {
        katex.render(latex.value, preview.value, {
            ...mathOptions,
            displayMode: props.selection.type === 'blockMath',
            throwOnError: true,
        })
    } catch {
        error.value = '无法渲染此公式，请检查 LaTeX 源码。'
    }
})
</script>

<template>
    <el-dialog
        :model-value="opened"
        :title="selection?.type === 'blockMath' ? '独立公式' : '行内公式'"
        width="min(92vw, 36rem)"
        @open="open"
        @close="emit('close')"
    >
        <el-form label-position="top" @submit.prevent>
            <el-form-item label="LaTeX 源码" required>
                <el-input
                    v-model="latex"
                    type="textarea"
                    :rows="4"
                    maxlength="4096"
                />
            </el-form-item>
        </el-form>
        <div ref="preview" class="math-preview" aria-label="公式预览" />
        <el-alert
            v-if="error"
            type="error"
            :title="error"
            :closable="false"
            show-icon
        />
        <template #footer>
            <el-button
                v-if="selection?.pos !== undefined"
                type="danger"
                plain
                @click="emit('remove')"
                >删除公式</el-button
            >
            <el-button @click="emit('close')">取消</el-button>
            <el-button
                type="primary"
                :disabled="!latex.trim() || !!error"
                @click="emit('save', latex)"
                >{{
                    selection?.pos === undefined ? '插入公式' : '更新公式'
                }}</el-button
            >
        </template>
    </el-dialog>
</template>

<style scoped>
.math-preview {
    padding: 0.65rem;
    min-height: 2rem;
    overflow-x: auto;
    background: #f3f6f6;
}
</style>
