import { Node, type JSONContent } from '@tiptap/core'
import { BlockMath, InlineMath } from '@tiptap/extension-mathematics'
import { Subscript } from '@tiptap/extension-subscript'
import { Superscript } from '@tiptap/extension-superscript'
import {
    Table,
    TableCell,
    TableHeader,
    TableRow,
} from '@tiptap/extension-table'
import StarterKit from '@tiptap/starter-kit'
import type { ImageResources } from './images'

export type MathSelection = {
    type: 'inlineMath' | 'blockMath'
    latex: string
    pos?: number
}

export const emptyDocument = (): JSONContent => ({
    type: 'doc',
    content: [{ type: 'paragraph' }],
})
export const mathOptions = { trust: false, maxExpand: 200, maxSize: 12 }

const LocalImage = Node.create<{ resolve: ImageResources['resolve'] }>({
    name: 'image',
    group: 'block',
    atom: true,
    draggable: true,
    addOptions: () => ({ resolve: () => undefined }),
    addAttributes() {
        return {
            resourceId: { default: null },
            alt: { default: '' },
            width: { default: 65 },
            align: { default: 'center' },
        }
    },
    // No HTML import rule: pasted URLs and data attributes cannot create a trusted resource.
    renderHTML({ node }) {
        return ['figure', { 'data-resource-id': node.attrs.resourceId }]
    },
    addNodeView() {
        return ({ node }) => {
            const dom = document.createElement('figure')
            dom.className = 'editor-image'
            const img = document.createElement('img')
            const fallback = document.createElement('span')
            fallback.textContent = '图片资源未加载'
            dom.append(img, fallback)
            const draw = (value: typeof node) => {
                const { resourceId, alt, width, align } = value.attrs
                const source = this.options.resolve(resourceId)
                if (source) img.src = source
                else img.removeAttribute('src')
                img.hidden = !source
                fallback.hidden = Boolean(source)
                img.alt = alt
                img.style.width = `${width}%`
                dom.style.textAlign = align
            }
            draw(node)
            return {
                dom,
                update(next) {
                    if (next.type !== node.type) return false
                    draw(next)
                    return true
                },
            }
        }
    },
})

export function questionExtensions(
    resources: ImageResources,
    editMath: (selection: MathSelection) => void,
    storageMode = false,
) {
    return [
        StarterKit.configure({
            heading: false,
            strike: storageMode ? false : {},
            bulletList: storageMode ? false : {},
            orderedList: storageMode ? false : {},
            listItem: storageMode ? false : {},
            blockquote: false,
            code: false,
            codeBlock: false,
            horizontalRule: false,
            link: false,
            trailingNode: false,
        }),
        Subscript,
        Superscript,
        InlineMath.configure({
            katexOptions: {
                ...mathOptions,
                throwOnError: false,
                displayMode: false,
            },
            onClick: (node, pos) =>
                editMath({ type: 'inlineMath', latex: node.attrs.latex, pos }),
        }),
        BlockMath.configure({
            katexOptions: {
                ...mathOptions,
                throwOnError: false,
                displayMode: true,
            },
            onClick: (node, pos) =>
                editMath({ type: 'blockMath', latex: node.attrs.latex, pos }),
        }),
        LocalImage.configure({ resolve: (id) => resources.resolve(id) }),
        Table.configure({ resizable: !storageMode, cellMinWidth: 48 }),
        TableRow,
        TableCell.extend({
            content: '(paragraph|blockMath|image)+',
            addAttributes() {
                const attrs = { ...this.parent?.() }
                delete attrs.align
                return attrs
            },
        }),
        TableHeader.extend({
            content: '(paragraph|blockMath|image)+',
            addAttributes() {
                const attrs = { ...this.parent?.() }
                delete attrs.align
                return attrs
            },
        }),
    ]
}
