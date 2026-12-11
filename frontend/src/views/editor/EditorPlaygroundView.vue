<script setup lang="ts">
import { reactive, ref } from 'vue'
import QuestionEditor from '../../components/editor/QuestionEditor.vue'
import { prototypeDocument } from '../../components/editor/documents'
import { emptyDocument } from '../../components/editor/extensions'
import { samples } from './fixtures'

const content = ref<InstanceType<typeof QuestionEditor>>()
const answer = ref<InstanceType<typeof QuestionEditor>>()
const analysis = ref<InstanceType<typeof QuestionEditor>>()
const readonly = reactive({ content: false, answer: false, analysis: false })
const text = ref('')
const error = ref('')
const notice = ref('')
const jsonVisible = ref(false)
const keys = ['content', 'answer', 'analysis'] as const

function editors() {
    if (!content.value || !answer.value || !analysis.value)
        throw new Error('编辑器仍在加载。')
    return {
        content: content.value,
        answer: answer.value,
        analysis: analysis.value,
    }
}
function perform(action: () => void) {
    error.value = ''
    notice.value = ''
    try {
        action()
    } catch (failure) {
        error.value =
            failure instanceof Error ? failure.message : '文档处理失败。'
    }
}
function showJson(storage: boolean) {
    jsonVisible.value = true
    perform(() => {
        const current = editors()
        const payload = Object.fromEntries(
            keys.map((key) => [
                key,
                storage
                    ? current[key].exportV1()
                    : current[key].exportPrototype(),
            ]),
        )
        text.value = JSON.stringify(payload, null, 4)
        notice.value = storage
            ? '已生成 V1 兼容文档。'
            : '已生成原型 JSON，可复制到本地文件。'
    })
}
function loadJson() {
    perform(() => {
        if (keys.some((key) => readonly[key]))
            throw new Error('请先关闭只读模式。')
        const value: unknown = JSON.parse(text.value)
        if (!value || typeof value !== 'object' || Array.isArray(value))
            throw new Error('请输入包含题干、答案和解析的 JSON。')
        const candidate = value as Record<string, unknown>
        const current = editors()
        const validated = keys.map((key) =>
            current[key].validate(candidate[key]),
        )
        keys.forEach((key, index) => current[key].load(validated[index]))
        notice.value = '已导入三个文档。'
    })
}
function clearAll() {
    perform(() => {
        const current = editors()
        keys.forEach((key) =>
            current[key].load(prototypeDocument(emptyDocument())),
        )
        text.value = ''
        notice.value = '已清空三个文档。'
    })
}
</script>

<template>
    <main class="page">
        <h1>题目内容编辑器原型</h1>
        <p class="help">
            内容仅在当前页面保留。刷新后恢复示例，继续编辑前可复制原型 JSON
            到本地。
        </p>
        <div class="editor-actions">
            <el-button type="primary" @click="showJson(false)"
                >导出原型 JSON</el-button
            >
            <el-button @click="showJson(true)">导出 V1 JSON</el-button>
            <el-button @click="jsonVisible = !jsonVisible">{{
                jsonVisible ? '隐藏 JSON' : '查看或导入 JSON'
            }}</el-button>
            <el-button
                type="danger"
                plain
                :disabled="
                    readonly.content || readonly.answer || readonly.analysis
                "
                @click="clearAll"
                >清空内容</el-button
            >
        </div>
        <el-alert
            v-if="error || notice"
            class="notice"
            :type="error ? 'error' : 'success'"
            :title="error || notice"
            :closable="false"
            show-icon
        />
        <section v-if="jsonVisible" class="json-panel">
            <el-input
                v-model="text"
                type="textarea"
                :rows="10"
                aria-label="原始 JSON"
            />
            <el-button
                :disabled="
                    readonly.content || readonly.answer || readonly.analysis
                "
                @click="loadJson"
                >导入 JSON</el-button
            >
        </section>
        <section class="editor-panel">
            <div class="section-head">
                <h2>题干</h2>
                <el-switch
                    v-model="readonly.content"
                    active-text="只读"
                    aria-label="题干只读"
                />
            </div>
            <QuestionEditor
                ref="content"
                label="题干"
                :initial-value="samples.content"
                :readonly="readonly.content"
            />
        </section>
        <section class="editor-panel">
            <div class="section-head">
                <h2>答案</h2>
                <el-switch
                    v-model="readonly.answer"
                    active-text="只读"
                    aria-label="答案只读"
                />
            </div>
            <QuestionEditor
                ref="answer"
                label="答案"
                :initial-value="samples.answer"
                :readonly="readonly.answer"
            />
        </section>
        <section class="editor-panel">
            <div class="section-head">
                <h2>解析</h2>
                <el-switch
                    v-model="readonly.analysis"
                    active-text="只读"
                    aria-label="解析只读"
                />
            </div>
            <QuestionEditor
                ref="analysis"
                label="解析"
                :initial-value="samples.analysis"
                :readonly="readonly.analysis"
            />
        </section>
    </main>
</template>

<style scoped>
.help {
    color: #526765;
}
.editor-actions {
    margin-bottom: 1rem;
    display: flex;
    flex-wrap: wrap;
    gap: 0.5rem;
}
.editor-actions :deep(.el-button + .el-button) {
    margin-left: 0;
}
.editor-panel,
.json-panel {
    background: white;
    margin-bottom: 1rem;
    padding: 1rem;
    border: 1px solid #e0e8e5;
    border-radius: 0.5rem;
}
.section-head {
    display: flex;
    justify-content: space-between;
    align-items: center;
    margin-bottom: 0.5rem;
}
.section-head h2 {
    font-size: 1.15rem;
    margin: 0;
}
.json-panel :deep(textarea) {
    font-family: ui-monospace, monospace;
}
.json-panel .el-button {
    margin-top: 0.5rem;
}
</style>
