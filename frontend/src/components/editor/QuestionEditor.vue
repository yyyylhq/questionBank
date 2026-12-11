<script setup lang="ts">
/* global HTMLInputElement, File, Event */
import { EditorContent, useEditor } from '@tiptap/vue-3'
import type { JSONContent } from '@tiptap/core'
import { EditorState } from '@tiptap/pm/state'
import { onBeforeUnmount, ref, watch } from 'vue'
import 'katex/dist/katex.min.css'
import EditorToolbar from './EditorToolbar.vue'
import MathEditorDialog from './MathEditorDialog.vue'
import { sanitizeClipboard } from './clipboard'
import {
    collectImages,
    exportStorage,
    prototypeDocument,
    readDocument,
} from './documents'
import type { EditorDocument } from './documents'
import {
    emptyDocument,
    questionExtensions,
    type MathSelection,
} from './extensions'
import { clipboardImageFiles, IMAGE_TYPES, LocalImages } from './images'
import type { ImageResources } from './images'

const props = withDefaults(
    defineProps<{
        initialValue?: EditorDocument | JSONContent
        imageResources?: ImageResources
        readonly?: boolean
        storageMode?: boolean
        label?: string
    }>(),
    { label: '题目内容', initialValue: undefined, imageResources: undefined },
)
const emit = defineEmits<{ change: [value: EditorDocument] }>()
const previews = new LocalImages()
const resources: ImageResources = {
    add: (file) => (props.imageResources ?? previews).add(file),
    resolve: (id) => previews.resolve(id) ?? props.imageResources?.resolve(id),
}
const revision = ref(0)
const fileInput = ref<HTMLInputElement>()
const math = ref<MathSelection | null>(null)
const error = ref('')
let generation = 0

const editor = useEditor({
    extensions: questionExtensions(
        resources,
        (selection) => {
            if (!props.readonly) math.value = selection
        },
        props.storageMode,
    ),
    content: emptyDocument(),
    editable: !props.readonly,
    editorProps: {
        attributes: {
            'aria-label': props.label,
            role: 'textbox',
            'aria-multiline': 'true',
        },
        transformPastedHTML: sanitizeClipboard,
        handlePaste: (_view, event) => {
            const files = clipboardImageFiles(event.clipboardData)
            if (!files.length) return false
            void insertFiles(files)
            return true
        },
        handleDrop: (view, event, _slice, moved) => {
            const files = Array.from(event.dataTransfer?.files ?? [])
            if (moved || !files.length) return false
            const pos = view.posAtCoords({
                left: event.clientX,
                top: event.clientY,
            })?.pos
            void insertFiles(files, pos)
            return true
        },
    },
    onCreate: ({ editor: instance }) => {
        if (props.initialValue) {
            try {
                const value = readDocument(props.initialValue, instance.schema)
                previews.replace(value.images)
                instance.commands.setContent(value.document, {
                    emitUpdate: false,
                })
            } catch (failure) {
                error.value =
                    failure instanceof Error
                        ? failure.message
                        : '初始文档无效。'
            }
        }
        if (!props.storageMode) emit('change', exportPrototype())
    },
    onTransaction: () => {
        revision.value += 1
    },
    onUpdate: () => emit('change', exportPrototype()),
})

watch(
    () => props.readonly,
    (value) => {
        editor.value?.setEditable(!value)
        if (value) math.value = null
    },
)

onBeforeUnmount(() => {
    generation++
    previews.replace({})
    editor.value?.destroy()
})

function exportPrototype() {
    const document = editor.value?.getJSON() ?? emptyDocument()
    return prototypeDocument(
        document,
        collectImages(document, (id) => resources.resolve(id)),
    )
}

function exportV1() {
    if (!editor.value) throw new Error('编辑器仍在加载。')
    return exportStorage(exportPrototype(), editor.value.schema)
}

function validate(value: unknown) {
    if (!editor.value) throw new Error('编辑器仍在加载。')
    return readDocument(value, editor.value.schema)
}

function load(value: unknown) {
    const instance = editor.value
    if (!instance) throw new Error('编辑器仍在加载。')
    const parsed = readDocument(value, instance.schema)
    generation++
    math.value = null
    previews.replace(parsed.images)
    // Drop old node views, including previews whose resource ID survives a re-import.
    instance.view.updateState(
        EditorState.create({
            doc: instance.schema.nodeFromJSON(emptyDocument()),
            plugins: instance.state.plugins,
        }),
    )
    instance.view.updateState(
        EditorState.create({
            doc: instance.schema.nodeFromJSON(parsed.document),
            plugins: instance.state.plugins,
        }),
    )
    revision.value++
    emit('change', exportPrototype())
}

async function insertFiles(files: File[], position?: number) {
    const instance = editor.value
    if (!instance?.isEditable) return
    const version = generation
    const inserted = []
    error.value = ''
    for (const file of files) {
        try {
            const resourceId = await resources.add(file)
            if (
                version !== generation ||
                instance.isDestroyed ||
                !instance.isEditable
            )
                return
            inserted.push({
                type: 'image',
                attrs: { resourceId, alt: file.name },
            })
        } catch (failure) {
            if (version !== generation || instance.isDestroyed) return
            error.value =
                failure instanceof Error ? failure.message : '图片读取失败。'
        }
    }
    if (
        !inserted.length ||
        version !== generation ||
        instance.isDestroyed ||
        !instance.isEditable
    )
        return
    const chain = instance.chain().focus()
    if (position !== undefined)
        chain
            .insertContentAt(
                Math.min(position, instance.state.doc.content.size),
                inserted,
            )
            .run()
    else chain.insertContent(inserted).run()
}

function choose(event: Event) {
    const target = event.target as HTMLInputElement
    void insertFiles(Array.from(target.files ?? []))
    target.value = ''
}

function writeMath(latex: string | null) {
    const instance = editor.value
    const selection = math.value
    if (!instance?.isEditable || !selection) return
    const { type, pos } = selection
    if (pos !== undefined && instance.state.doc.nodeAt(pos)?.type.name !== type)
        return
    if (type === 'inlineMath') {
        if (latex === null)
            instance.chain().focus().deleteInlineMath({ pos }).run()
        else if (pos === undefined)
            instance.chain().focus().insertInlineMath({ latex }).run()
        else instance.chain().focus().updateInlineMath({ latex, pos }).run()
    } else {
        if (latex === null)
            instance.chain().focus().deleteBlockMath({ pos }).run()
        else if (pos === undefined)
            instance.chain().focus().insertBlockMath({ latex }).run()
        else instance.chain().focus().updateBlockMath({ latex, pos }).run()
    }
    math.value = null
}

defineExpose({ exportPrototype, exportV1, validate, load })
</script>

<template>
    <div class="question-editor">
        <EditorToolbar
            v-if="editor && !readonly"
            :editor="editor"
            :revision="revision"
            :storage-mode="storageMode"
            @math="math = { type: $event, latex: '' }"
            @image="fileInput?.click()"
        />
        <input
            ref="fileInput"
            type="file"
            hidden
            multiple
            :accept="IMAGE_TYPES.join(',')"
            @change="choose"
        />
        <el-alert
            v-if="error"
            type="error"
            :title="error"
            show-icon
            @close="error = ''"
        />
        <EditorContent :editor="editor" />
        <MathEditorDialog
            :selection="math"
            @close="math = null"
            @save="writeMath"
            @remove="writeMath(null)"
        />
    </div>
</template>

<style scoped>
.question-editor {
    border: 1px solid #dce7e3;
    border-radius: 0.5rem;
    overflow: hidden;
}
.question-editor:focus-within {
    border-color: #197565;
}
.question-editor :deep(.tiptap) {
    min-height: 11rem;
    padding: 0.75rem 1rem;
    outline: none;
    overflow-wrap: anywhere;
}
.question-editor :deep(.tiptap p) {
    margin: 0.5rem 0;
}
.question-editor
    :deep(.tiptap .tiptap-mathematics-render[data-type='block-math']) {
    overflow-x: auto;
    padding: 0.25rem 0;
}
.question-editor
    :deep(.tiptap[contenteditable='true'] .tiptap-mathematics-render) {
    cursor: pointer;
}
.question-editor :deep(.tiptap .editor-image) {
    margin: 0.65rem 0;
}
.question-editor :deep(.editor-image img) {
    max-width: 100%;
    height: auto;
}
.question-editor :deep(.ProseMirror-selectednode) {
    outline: 2px solid #197565;
}
.question-editor :deep(.tableWrapper) {
    overflow-x: auto;
    margin: 0.65rem 0;
}
.question-editor :deep(table) {
    border-collapse: collapse;
    table-layout: fixed;
    width: 100%;
}
.question-editor :deep(td),
.question-editor :deep(th) {
    border: 1px solid #bdccc7;
    padding: 0.35rem;
    position: relative;
    vertical-align: top;
}
.question-editor :deep(th) {
    background: #edf4f2;
    text-align: left;
}
.question-editor :deep(.selectedCell) {
    background: #d5eee6;
}
.question-editor :deep(.column-resize-handle) {
    position: absolute;
    inset: 0 -2px 0 auto;
    width: 4px;
    background: #197565;
    pointer-events: none;
}
.question-editor :deep(.resize-cursor) {
    cursor: col-resize;
}
</style>
