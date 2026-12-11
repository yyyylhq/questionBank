// @vitest-environment happy-dom
import { Editor, getSchema, type JSONContent } from '@tiptap/core'
import { CellSelection } from '@tiptap/pm/tables'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { sanitizeClipboard } from './clipboard'
import {
    collectImages,
    exportStorage,
    prototypeDocument,
    readDocument,
} from './documents'
import { emptyDocument, questionExtensions } from './extensions'
import { clipboardImageFiles, LocalImages } from './images'
import { samples } from '../../views/editor/fixtures'
import { excelHtml, wordHtml } from './officeFixtures'

const extensions = () => questionExtensions(new LocalImages(), () => {})
const schema = getSchema(extensions())
const instances: Editor[] = []
function make(
    content: JSONContent = emptyDocument(),
    options: { editable?: boolean; onUpdate?: () => void } = {},
) {
    const editor = new Editor({
        element: document.createElement('div'),
        extensions: extensions(),
        content,
        ...options,
    })
    instances.push(editor)
    return editor
}
afterEach(() => {
    instances.splice(0).forEach((editor) => editor.destroy())
})

const text = (value = '函数', marks?: JSONContent['marks']): JSONContent => ({
    type: 'doc',
    content: [
        {
            type: 'paragraph',
            content: [
                { type: 'text', text: value, ...(marks ? { marks } : {}) },
            ],
        },
    ],
})
const latex = '\\frac{-b \\pm \\sqrt{b^2-4ac}}{2a}'
function tableFrom(html: string): JSONContent | undefined {
    const editor = make()
    editor.commands.setContent(sanitizeClipboard(html))
    return editor.getJSON().content?.find((node) => node.type === 'table')
}

describe('文档与编辑命令', () => {
    it('1 初始化空段落', () =>
        expect(make().getJSON()).toEqual(emptyDocument()))
    it('2 普通文本序列化', () =>
        expect(
            exportStorage(prototypeDocument(make(text()).getJSON()), schema),
        ).toEqual(text()))
    it('3 行内公式保留 LaTeX', () => {
        const editor = make()
        editor.commands.insertInlineMath({ latex })
        expect(editor.getJSON().content?.[0].content?.[0]).toEqual({
            type: 'inlineMath',
            attrs: { latex },
        })
    })
    it('4 块公式保留 LaTeX', () => {
        const editor = make()
        editor.commands.insertBlockMath({ latex })
        expect(
            editor.getJSON().content?.find((node) => node.type === 'blockMath')
                ?.attrs?.latex,
        ).toBe(latex)
    })
    it('5 图片通过资源 ID 与原型资产表保存，V1 拒绝本地图片', () => {
        const original = samples.content
        const result = readDocument(original, schema)
        expect(
            result.document.content?.find((node) => node.type === 'image')
                ?.attrs?.resourceId,
        ).toBe('local-sample-graph')
        expect(
            collectImages(result.document, (id) => original.images[id]),
        ).toEqual(original.images)
        expect(() => exportStorage(result, schema)).toThrow('本地图片')
        const remote = readDocument(
            {
                type: 'doc',
                content: [
                    { type: 'image', attrs: { resourceId: '5', alt: '图' } },
                ],
            },
            schema,
        )
        expect(exportStorage(remote, schema).content?.[0].attrs).toEqual({
            resourceId: '5',
            alt: '图',
        })
    })
    it('6 表格序列化为结构节点', () => {
        const table = tableFrom(
            '<table><tr><th>列</th></tr><tr><td>值</td></tr></table>',
        )
        expect(table?.content?.map((row) => row.content?.[0].type)).toEqual([
            'tableHeader',
            'tableCell',
        ])
    })
    it('7 合并单元格序列化', () => {
        const table = readDocument(
            samples.content,
            schema,
        ).document.content?.find((node) => node.type === 'table')
        expect(table?.content?.[0].content?.[0].attrs?.colspan).toBe(3)
    })
    it('8 原型 JSON 导入导出一致并拒绝未知节点和 blob 地址', () => {
        const canonical = make(
            readDocument(samples.content, schema).document,
        ).getJSON()
        const reimport = readDocument(
            JSON.parse(
                JSON.stringify(
                    prototypeDocument(canonical, samples.content.images),
                ),
            ),
            schema,
        )
        expect(make(reimport.document).getJSON()).toEqual(canonical)
        const list = make(text())
        list.commands.toggleBulletList()
        expect(
            readDocument(prototypeDocument(list.getJSON()), schema).document
                .content?.[0].type,
        ).toBe('bulletList')
        expect(() =>
            exportStorage(prototypeDocument(list.getJSON()), schema),
        ).toThrow('暂不支持列表')
        expect(() =>
            exportStorage(
                prototypeDocument(text('删除线', [{ type: 'strike' }])),
                schema,
            ),
        ).toThrow('不支持的文本标记')
        expect(() =>
            readDocument(
                { type: 'doc', content: [{ type: 'heading' }] },
                schema,
            ),
        ).toThrow()
        expect(() =>
            readDocument(
                prototypeDocument(samples.content.document, {
                    'local-sample-graph': 'blob:ignored',
                }),
                schema,
            ),
        ).toThrow()
    })
    it('9 设置粗体与斜体', () => {
        const editor = make(text())
        editor.commands.selectAll()
        editor.chain().toggleBold().toggleItalic().run()
        expect(
            editor
                .getJSON()
                .content?.[0].content?.[0].marks?.map((mark) => mark.type),
        ).toEqual(expect.arrayContaining(['bold', 'italic']))
    })
    it('10 交替使用上标和下标', () => {
        const editor = make(text())
        editor.commands.selectAll()
        editor.commands.toggleSuperscript()
        expect(editor.isActive('superscript')).toBe(true)
        editor.chain().unsetSuperscript().toggleSubscript().run()
        expect(editor.isActive('subscript')).toBe(true)
        expect(editor.isActive('superscript')).toBe(false)
    })
    it('11 在正文中间插入公式', () => {
        const editor = make(text('AB'))
        editor.commands.setTextSelection(2)
        editor.commands.insertInlineMath({ latex: 'x^2' })
        expect(
            (editor.getJSON() as JSONContent).content?.[0].content?.map(
                (node) => node.type,
            ),
        ).toEqual(['text', 'inlineMath', 'text'])
    })
    it('12 通过节点位置更新并删除公式', () => {
        const editor = make()
        editor.commands.insertInlineMath({ latex: 'x' })
        editor.commands.updateInlineMath({ pos: 1, latex })
        expect(editor.state.doc.nodeAt(1)?.attrs.latex).toBe(latex)
        editor.commands.deleteInlineMath({ pos: 1 })
        expect(editor.getJSON()).toEqual(emptyDocument())
    })
    it('13 提取剪贴板图片、保存临时资源并拒绝非法类型', async () => {
        const file = new File([new Uint8Array([1, 2, 3])], 'demo.png', {
            type: 'image/png',
        })
        const transfer = new DataTransfer()
        transfer.items.add(file)
        expect(clipboardImageFiles(transfer).map((item) => item.name)).toEqual([
            'demo.png',
        ])
        transfer.setData(
            'text/html',
            '<table><tr><td>优先粘贴表格</td></tr></table>',
        )
        expect(clipboardImageFiles(transfer)).toEqual([])
        const images = new LocalImages()
        const id = await images.add(file)
        expect(images.resolve(id)).toBe('data:image/png;base64,AQID')
        await expect(
            images.add(new File(['x'], 'file.svg', { type: 'image/svg+xml' })),
        ).rejects.toThrow('仅支持')
    })
    it('14 插入表格、添加行并编辑单元格', () => {
        const editor = make()
        editor.commands.insertTable({ rows: 2, cols: 2 })
        editor.commands.insertContent('甲')
        editor.commands.addRowAfter()
        const table = editor
            .getJSON()
            .content?.find((node) => node.type === 'table')
        expect(table?.content?.length).toBe(3)
        expect(editor.getText()).toContain('甲')
        const positions: number[] = []
        editor.state.doc.descendants((node, position) => {
            if (
                node.type.name === 'tableCell' ||
                node.type.name === 'tableHeader'
            )
                positions.push(position)
        })
        editor.view.dispatch(
            editor.state.tr.setSelection(
                CellSelection.create(
                    editor.state.doc,
                    positions[0],
                    positions[1],
                ),
            ),
        )
        expect(editor.commands.mergeCells()).toBe(true)
        expect(editor.state.doc.nodeAt(positions[0])?.attrs.colspan).toBe(2)
        expect(editor.commands.splitCell()).toBe(true)
        expect(editor.state.doc.nodeAt(positions[0])?.attrs.colspan).toBe(1)
    })
    it('15 只读禁用内容编辑属性', () => {
        const editor = make(text(), { editable: false })
        expect(editor.isEditable).toBe(false)
        expect(editor.view.dom.getAttribute('contenteditable')).toBe('false')
        expect(editor.getJSON()).toEqual(text())
    })
    it('16 修改触发内容变化，静默加载不通知', () => {
        const change = vi.fn()
        const editor = make(emptyDocument(), { onUpdate: change })
        editor.commands.insertContent('甲')
        expect(change).toHaveBeenCalledTimes(1)
        editor.commands.setContent(text('乙'), { emitUpdate: false })
        expect(change).toHaveBeenCalledTimes(1)
    })
})

describe('剪贴板 HTML 样本（模拟）', () => {
    it('17 Excel HTML 保留行列及可见文本', () => {
        const table = tableFrom(excelHtml)
        expect(table?.content?.map((row) => row.content?.length)).toEqual([
            2, 2,
        ])
        expect(JSON.stringify(table)).not.toContain('x:fmla')
        expect(JSON.stringify(table)).toContain('"text":"2"')
    })
    it('18 Word HTML 保留段落和可识别格式', () => {
        const table = tableFrom(wordHtml)
        const parts = table?.content?.[0].content?.[0].content
        expect(parts).toHaveLength(2)
        expect(parts?.[0].content?.[0].marks).toEqual([{ type: 'bold' }])
    })
    it('19 保留 rowspan 和 colspan', () => {
        const table = tableFrom(
            '<table><tr><td rowspan=2 colspan=2>合并</td><td>甲</td></tr><tr><td>乙</td></tr></table>',
        )
        expect(table?.content?.[0].content?.[0].attrs).toMatchObject({
            rowspan: 2,
            colspan: 2,
        })
    })
    it('20 去除外部资源、属性和危险 HTML', () => {
        expect(
            sanitizeClipboard(
                '<div style="color:red"><script>bad()</script><a href="javascript:bad()">文本</a><img src="x" onerror="bad()"><iframe src="x"></iframe></div>',
            ),
        ).toBe('<p>文本</p>')
    })
    it('21 嵌套表格降为文本，畸形跨度降为段落', () => {
        const clean = sanitizeClipboard(
            '<table><tr><td>外<table><tr><td>内</td></tr></table></td></tr></table>',
        )
        expect(clean.match(/<table>/g)).toHaveLength(1)
        expect(clean).toContain('外内')
        expect(
            sanitizeClipboard(
                '<table><tr><td rowspan=9>畸形</td></tr></table>',
            ),
        ).toBe('<p>畸形</p>')
    })
})
