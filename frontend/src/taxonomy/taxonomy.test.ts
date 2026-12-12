import { AxiosError } from 'axios'
import { createSSRApp } from 'vue'
import { renderToString } from 'vue/server-renderer'
import { afterEach, expect, it, vi } from 'vitest'
import { http } from '../api/http'
import {
    createChild,
    listStages,
    listSubjects,
    setClassificationStatus,
    taxonomyError,
    updateClassification,
} from '../api/taxonomy'
import type { ClassificationBranch } from '../api/taxonomy'
import TaxonomyDetails from '../components/TaxonomyDetails.vue'
import TaxonomyTree from '../components/TaxonomyTree.vue'
import { mapTree, taxonomyActions } from './tree'
import { useTaxonomyTree } from './useTaxonomyTree'

vi.mock('element-plus/es/components/popconfirm/style/css', () => ({}))
vi.mock('element-plus/es/components/base/style/css', () => ({}))
vi.mock('element-plus/es/components/button/style/css', () => ({}))
vi.mock('element-plus/es/components/descriptions/style/css', () => ({}))
vi.mock('element-plus/es/components/descriptions-item/style/css', () => ({}))

const original = http.defaults.adapter
afterEach(() => {
    http.defaults.adapter = original
})

const branch = (
    code: string,
    name: string,
    children: ClassificationBranch[] = [],
): ClassificationBranch => ({
    id: 1,
    parentId: code === 'SENIOR' ? null : 1,
    code,
    name,
    active: true,
    sortOrder: 0,
    children,
})
const roots = () => [
    branch('SENIOR', '高中', [
        branch('A', '语文', [
            branch('A-0', '阅读', [
                branch('A-0-0', '理解', [branch('A-0-0-0', '主旨')]),
            ]),
        ]),
    ]),
]

it('按后端契约请求学段、科目和树，仅新增科目时提交手填编码', async () => {
    const calls: unknown[] = []
    http.defaults.adapter = async (config) => {
        calls.push([
            config.method,
            config.url,
            config.params,
            config.data && JSON.parse(config.data),
        ])
        return {
            config,
            status: 200,
            statusText: 'OK',
            headers: {},
            data: { code: 'OK', data: roots() },
        }
    }
    await listStages()
    await listSubjects(2)
    await useTaxonomyTree().refresh({ stageId: 2, subjectId: 4, active: false })
    for (const parent of ['stage', 'subject', 'section', 'point'] as const) {
        await createChild(parent, 1, {
            name: '分类',
            sortOrder: 2,
            code: 'Math1',
        })
    }
    expect(calls).toEqual([
        ['get', '/taxonomy/stages', undefined, undefined],
        ['get', '/taxonomy/stages/2/subjects', undefined, undefined],
        [
            'get',
            '/taxonomy/tree',
            { stageId: 2, subjectId: 4, active: false },
            undefined,
        ],
        ...[
            'stages/1/subjects',
            'subjects/1/sections',
            'sections/1/points',
            'points/1/categories',
        ].map((url) => [
            'post',
            '/taxonomy/' + url,
            undefined,
            {
                name: '分类',
                sortOrder: 2,
                ...(url.startsWith('stages/') ? { code: 'Math1' } : {}),
            },
        ]),
    ])
})

it('渲染五级树，使用层级和 ID 区分不同表的相同 ID', async () => {
    const nodes = mapTree(roots())
    const html = await renderToString(
        createSSRApp(TaxonomyTree, { nodes, selectedKey: 'category:1' }),
    )
    for (const label of ['高中', '语文', '阅读', '理解', '主旨', 'A-0-0-0'])
        expect(html).toContain(label)
    expect(html.match(/aria-pressed="true"/g)).toHaveLength(1)
})

it.each(['ADMIN', 'UPLOADER', 'REVIEWER'] as const)(
    '根据 %s 权限展示详情操作，编码保持只读',
    async (role) => {
        const node = mapTree(roots())[0].children[0].children[0]
        const canWrite = role === 'ADMIN'
        expect(taxonomyActions(canWrite, node)).toEqual({
            create: true,
            edit: canWrite,
        })
        const html = await renderToString(
            createSSRApp(TaxonomyDetails, { node, canWrite, busy: false }),
        )
        expect(html).toMatch(/<code(?: [^>]*)?>A-0<\/code>/)
        expect(html).not.toContain('<input')
        expect(html).toContain('新增知识点')
        const stage = mapTree(roots())[0]
        expect(taxonomyActions(canWrite, stage).create).toBe(canWrite)
        expect(taxonomyActions(canWrite, stage.children[0]).create).toBe(true)
        for (const action of ['编辑', '停用', '删除板块'])
            expect(html.includes(action)).toBe(canWrite)
    },
)

it('停用 409 使用分类业务提示', async () => {
    http.defaults.adapter = async (config) => {
        throw new AxiosError('Conflict', undefined, config, undefined, {
            config,
            status: 409,
            statusText: 'Conflict',
            headers: {},
            data: { code: 'HTTP_409' },
        })
    }
    const result = await setClassificationStatus('section', 1, false).catch(
        (error: unknown) =>
            taxonomyError(error, '失败', '请先停用启用的子分类。'),
    )
    expect(result).toBe('请先停用启用的子分类。')
})

it('修改后刷新保留选中项，并展示新名称', async () => {
    let name = '阅读'
    http.defaults.adapter = async (config) => {
        if (config.method === 'put') {
            expect(config.url).toBe('/taxonomy/sections/1')
            name = JSON.parse(config.data).name
        }
        const data = roots()
        data[0].children[0].children[0].name = name
        return {
            config,
            status: 200,
            statusText: 'OK',
            headers: {},
            data: { code: 'OK', data },
        }
    }
    const tree = useTaxonomyTree()
    await tree.refresh({}, 'section:1')
    expect(tree.selected.value?.name).toBe('阅读')
    await updateClassification('section', 1, { name: '阅读理解' })
    await tree.refresh({})
    expect(tree.selected.value?.name).toBe('阅读理解')
})
