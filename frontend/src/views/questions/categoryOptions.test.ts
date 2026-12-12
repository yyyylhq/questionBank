import { expect, it } from 'vitest'
import type { ClassificationBranch } from '../../api/taxonomy'
import {
    knowledgePoints,
    categoryOptions,
    compatibleSelections,
} from './categoryOptions'

function branch(
    id: number,
    name: string,
    children: ClassificationBranch[] = [],
): ClassificationBranch {
    return {
        id,
        name,
        children,
        parentId: null,
        code: String(id),
        active: true,
        sortOrder: 0,
    }
}

it('尚无题型的知识点也可新增，创建后直接显示完整路径', () => {
    const points = knowledgePoints([
        branch(1, '初中', [
            branch(2, '语文', [branch(3, '阅读', [branch(4, '理解')])]),
        ]),
    ])
    expect(categoryOptions(points)).toEqual([])
    points[0].children.push(branch(5, '主旨'))
    expect(categoryOptions(points)).toEqual([
        {
            id: '5',
            name: '初中 / 语文 / 阅读 / 理解 / 主旨',
            stage: '1',
            subject: '2',
            pointId: 4,
        },
    ])
})

it('切换主题型时保留兼容年级和副题型，剔除重复主副题型和跨科目关联', () => {
    const categories = ['1', '1', '2'].map((subject, index) => ({
        id: String(index),
        name: '题型',
        subject,
        stage: subject,
        pointId: index,
    }))
    const grades = [{ id: '7', stageId: '1' }]
    expect(
        compatibleSelections('0', ['0', '1', '2'], '7', categories, grades),
    ).toEqual({ minGradeId: '7', secondaryCategoryIds: ['1'] })
    expect(compatibleSelections('2', ['1'], '7', categories, grades)).toEqual({
        minGradeId: '',
        secondaryCategoryIds: [],
    })
})
