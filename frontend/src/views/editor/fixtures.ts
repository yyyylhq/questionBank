import { prototypeDocument } from '../../components/editor/documents'
import type { JSONContent } from '@tiptap/core'

const paragraph = (text: string): JSONContent => ({
    type: 'paragraph',
    content: [{ type: 'text', text }],
})
const cell = (text: string, colspan = 1): JSONContent => ({
    type: 'tableCell',
    attrs: { colspan, rowspan: 1 },
    content: [paragraph(text)],
})

export const samples = {
    content: prototypeDocument(
        {
            type: 'doc',
            content: [
                {
                    type: 'paragraph',
                    content: [
                        { type: 'text', text: '已知二次函数 ' },
                        {
                            type: 'inlineMath',
                            attrs: { latex: 'f(x)=x^2-4x+3' },
                        },
                        {
                            type: 'text',
                            text: '，求零点，并结合图示写出对称轴。',
                        },
                    ],
                },
                {
                    type: 'image',
                    attrs: {
                        resourceId: 'local-sample-graph',
                        alt: '抛物线原型示意图',
                    },
                },
                {
                    type: 'table',
                    content: [
                        { type: 'tableRow', content: [cell('函数取值', 3)] },
                        {
                            type: 'tableRow',
                            content: [cell('x'), cell('1'), cell('3')],
                        },
                        {
                            type: 'tableRow',
                            content: [cell('f(x)'), cell('0'), cell('0')],
                        },
                    ],
                },
            ],
        },
        {
            'local-sample-graph':
                'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAGQAAABACAIAAABjvUUjAAABsElEQVR4nO3bwW3CUBAEULdBgSkhlaSHKCUilEO4BQG2/9+d2VnDSHvEZubZAuxvlvPvpeF8/XzLMzzOIk9gLGMZK7DN6fPjBbACLYxlrD5YBV5srFh+YxmrFRbbi4oVTm6sKiyeFw8rEzv1C/6gWOFts1gkLxJWMnD22vBwWJnNjVWIRfJiYOVzGqscC+4Fx4KExNz8OwRWficwLKwXFgsVD3ZbuTkWZD9ILKAXEAsYDLlg0RYLtSswFioZCgt7voOXwhpiAdvhsSD5IFjw72j8ImsrLGw1ClY+ZR6LcV1BWb7PB01ikW60GUuNlY+bweLdvyU+RSPEIjXiYoVzh7Goa07c57PC0WNYVKkirECBAFb4vbpgnaNHO4xF7VLxmGSgxixWgVQRVqDMFFaNVDXWeKVxrIKPqmqs2VaDWJVSpVhT3UawiqWqscYb7mLVSwmwBntuY0mkNFi3bdcKr2HtbviCWLu1n2JppZRYd+XvCG6xNl72RlhrFhujjbpcj6F8BqXkOfVn1u5ZJk/1f2bJEzwd9j8sjGWsTmMsYxlLPsYylrHkYyxjGUs+xpqYPxEGGJOiwbSoAAAAAElFTkSuQmCC',
        },
    ),
    answer: prototypeDocument({
        type: 'doc',
        content: [paragraph('零点为 1 和 3，对称轴为 x = 2。')],
    }),
    analysis: prototypeDocument({
        type: 'doc',
        content: [
            paragraph('将二次函数配方：'),
            { type: 'blockMath', attrs: { latex: 'f(x)=(x-2)^2-1' } },
            paragraph('据此求出零点，并由顶点确定对称轴。'),
        ],
    }),
}
