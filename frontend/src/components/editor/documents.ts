import type { JSONContent } from '@tiptap/core'
import type { Schema } from '@tiptap/pm/model'
import { isLocalAsset } from './images'
import { validGrid } from './clipboard'

export interface EditorDocument {
    format: 'question-editor-prototype-v1'
    document: JSONContent
    images: Record<string, string>
}

export function prototypeDocument(
    document: JSONContent,
    images: Record<string, string> = {},
): EditorDocument {
    return { format: 'question-editor-prototype-v1', document, images }
}

const v1Marks = new Set([
    'bold',
    'italic',
    'underline',
    'subscript',
    'superscript',
])
const prototypeMarks = new Set([...v1Marks, 'strike'])
const attrsByNode: Record<string, string[]> = {
    doc: [],
    paragraph: [],
    text: [],
    hardBreak: [],
    inlineMath: ['latex'],
    blockMath: ['latex'],
    image: ['resourceId', 'alt', 'width', 'align'],
    table: [],
    tableRow: [],
    tableCell: ['rowspan', 'colspan', 'colwidth'],
    tableHeader: ['rowspan', 'colspan', 'colwidth'],
    orderedList: ['start', 'type'],
    bulletList: [],
    listItem: [],
}

function object(value: unknown): Record<string, unknown> {
    if (!value || typeof value !== 'object' || Array.isArray(value))
        throw new Error('JSON 文档结构无效。')
    return value as Record<string, unknown>
}

function bigintId(value: unknown): value is string {
    return (
        typeof value === 'string' &&
        /^[1-9]\d{0,18}$/.test(value) &&
        BigInt(value) <= 9223372036854775807n
    )
}

function checkNode(
    value: unknown,
    images: Record<string, string>,
    storage: boolean,
    depth = 0,
): JSONContent {
    if (depth > 80) throw new Error('文档嵌套过深。')
    const node = object(value)
    const { type, text } = node
    if (
        typeof type !== 'string' ||
        !Object.hasOwn(attrsByNode, type) ||
        Object.keys(node).some(
            (key) =>
                !['type', 'attrs', 'content', 'text', 'marks'].includes(key),
        )
    ) {
        throw new Error('文档包含不支持的节点或字段。')
    }
    if ((depth === 0) !== (type === 'doc'))
        throw new Error('文档必须有且只有一个 doc 根节点。')
    if (storage && ['orderedList', 'bulletList', 'listItem'].includes(type))
        throw new Error('V1 暂不支持列表，请使用原型 JSON。')
    const attrs = node.attrs === undefined ? {} : { ...object(node.attrs) }
    if (Object.keys(attrs).some((key) => !attrsByNode[type].includes(key)))
        throw new Error(`节点 ${type} 包含不支持的属性。`)
    if (type === 'inlineMath' || type === 'blockMath') {
        if (
            typeof attrs.latex !== 'string' ||
            !attrs.latex.trim() ||
            attrs.latex.length > 4096
        )
            throw new Error('公式源码不能为空，且最多 4096 个字符。')
    }
    if (type === 'image') {
        const { resourceId, width, align, alt } = attrs
        const local =
            typeof resourceId === 'string' &&
            Object.hasOwn(images, resourceId) &&
            isLocalAsset(resourceId, images[resourceId])
        if (!bigintId(resourceId) && !local)
            throw new Error('图片资源 ID 无效或缺少原型图片数据。')
        if (alt !== undefined && typeof alt !== 'string')
            throw new Error('图片说明必须为文本。')
        if (
            width !== undefined &&
            (typeof width !== 'number' ||
                !Number.isInteger(width) ||
                width < 10 ||
                width > 100)
        )
            throw new Error('图片宽度必须为 10 至 100 的整数百分比。')
        if (
            align !== undefined &&
            !['left', 'center', 'right'].includes(align as string)
        )
            throw new Error('图片对齐方式无效。')
        if (storage) {
            if (
                local ||
                (width !== undefined && width !== 65) ||
                (align !== undefined && align !== 'center')
            ) {
                throw new Error(
                    'V1 暂不支持本地图片和自定义图片排版，请使用原型 JSON。',
                )
            }
            delete attrs.width
            delete attrs.align
        }
    }
    if (
        type === 'orderedList' &&
        ((attrs.start !== undefined &&
            (!Number.isSafeInteger(attrs.start) || Number(attrs.start) < 1)) ||
            (attrs.type != null &&
                !['1', 'a', 'A', 'i', 'I'].includes(attrs.type as string)))
    ) {
        throw new Error('列表编号无效。')
    }
    if (
        type === 'text'
            ? typeof text !== 'string' || !text.length
            : text !== undefined
    )
        throw new Error('文本节点无效。')
    if (node.content !== undefined && !Array.isArray(node.content))
        throw new Error('节点内容必须为数组。')
    // ProseMirror's JSON reader ignores children on text nodes, so reject such input before reading.
    if (type === 'text' && node.content !== undefined)
        throw new Error('文本节点不能包含子节点。')
    const content = Array.isArray(node.content)
        ? node.content.map((child) =>
              checkNode(child, images, storage, depth + 1),
          )
        : undefined
    let marks: JSONContent['marks']
    if (node.marks !== undefined) {
        if (type !== 'text' || !Array.isArray(node.marks))
            throw new Error('仅文本节点可包含格式标记。')
        const seen = new Set<string>()
        marks = node.marks.map((value) => {
            const mark = object(value)
            if (
                typeof mark.type !== 'string' ||
                Object.keys(mark).length !== 1 ||
                !(storage ? v1Marks : prototypeMarks).has(mark.type) ||
                seen.has(mark.type)
            )
                throw new Error('文档包含当前格式不支持的文本标记。')
            seen.add(mark.type)
            return { type: mark.type }
        })
    }
    if (type === 'tableCell' || type === 'tableHeader') {
        const { colspan = 1, rowspan = 1, colwidth } = attrs
        if (
            typeof colspan !== 'number' ||
            !Number.isInteger(colspan) ||
            colspan < 1 ||
            typeof rowspan !== 'number' ||
            !Number.isInteger(rowspan) ||
            rowspan < 1 ||
            (colwidth != null &&
                (!Array.isArray(colwidth) ||
                    colwidth.length !== colspan ||
                    colwidth.some(
                        (width) => !Number.isSafeInteger(width) || width < 0,
                    ) ||
                    (storage && colwidth.some((width) => width === 0))))
        )
            throw new Error('表格单元格跨度或列宽无效。')
        if (storage && colwidth == null) delete attrs.colwidth
    }
    if (storage && type === 'tableRow' && !content?.length)
        throw new Error('V1 表格每行至少需要一个单元格。')
    if (
        type === 'table' &&
        !validGrid(
            (content ?? []).map((row) =>
                (row.content ?? []).map((cell) => ({
                    colspan: Number(cell.attrs?.colspan ?? 1),
                    rowspan: Number(cell.attrs?.rowspan ?? 1),
                })),
            ),
        )
    )
        throw new Error('表格网格不完整，或合并单元格超出边界。')
    return {
        type,
        ...(typeof text === 'string' ? { text } : {}),
        ...(Object.keys(attrs).length ? { attrs } : {}),
        ...(content ? { content } : {}),
        ...(marks?.length ? { marks } : {}),
    }
}

export function readDocument(value: unknown, schema: Schema): EditorDocument {
    const candidate = object(value)
    if (!Object.hasOwn(candidate, 'format')) {
        const document = checkNode(candidate, {}, true)
        schema.nodeFromJSON(document).check()
        return prototypeDocument(document)
    }
    if (
        candidate.format !== 'question-editor-prototype-v1' ||
        Object.keys(candidate).some(
            (key) => !['format', 'document', 'images'].includes(key),
        )
    )
        throw new Error('不支持此原型 JSON 格式。')
    const images = Object.fromEntries(
        Object.entries(object(candidate.images)).map(([id, source]) => {
            if (!isLocalAsset(id, source)) throw new Error('原型图片数据无效。')
            return [id, source]
        }),
    )
    const document = checkNode(candidate.document, images, false)
    schema.nodeFromJSON(document).check()
    return prototypeDocument(document, images)
}

export function exportStorage(
    value: EditorDocument,
    schema: Schema,
): JSONContent {
    const document = checkNode(value.document, value.images, true)
    schema.nodeFromJSON(document).check()
    return document
}

export function collectImages(
    document: JSONContent,
    resolve: (id: string) => string | undefined,
): Record<string, string> {
    const images: Record<string, string> = {}
    function visit(node: JSONContent) {
        if (
            node.type === 'image' &&
            typeof node.attrs?.resourceId === 'string'
        ) {
            const id = node.attrs.resourceId
            const source = resolve(id)
            if (isLocalAsset(id, source)) images[id] = source
        }
        node.content?.forEach(visit)
    }
    visit(document)
    return images
}
