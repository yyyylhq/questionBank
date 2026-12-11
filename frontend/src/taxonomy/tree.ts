import type { ClassificationBranch } from '../api/taxonomy'

export const levels = [
    'stage',
    'subject',
    'section',
    'point',
    'category',
] as const
export type Level = (typeof levels)[number]
export const levelNames: Record<Level, string> = {
    stage: '学段',
    subject: '科目',
    section: '板块',
    point: '知识点',
    category: '题型',
}

export interface TreeNode extends Omit<ClassificationBranch, 'children'> {
    key: string
    level: Level
    parent: { key: string; name: string; code: string } | null
    children: TreeNode[]
}

export function mapTree(
    branches: ClassificationBranch[],
    depth = 0,
    parent: TreeNode['parent'] = null,
): TreeNode[] {
    const level = levels[depth]
    if (!level) return []
    return branches.map((branch) => {
        const key = `${level}:${branch.id}`
        return {
            ...branch,
            key,
            level,
            parent,
            children: mapTree(branch.children, depth + 1, {
                key,
                name: branch.name,
                code: branch.code,
            }),
        }
    })
}

export function findNode(
    nodes: TreeNode[],
    key: string | null,
): TreeNode | null {
    if (key === null) return null
    for (const node of nodes) {
        if (node.key === key) return node
        const child = findNode(node.children, key)
        if (child) return child
    }
    return null
}

export function taxonomyActions(canWrite: boolean, node: TreeNode) {
    const editable =
        node.level === 'section' ||
        node.level === 'point' ||
        node.level === 'category'
    const canCreate =
        node.level !== 'category' &&
        node.active &&
        (node.level !== 'stage' ||
            node.code === 'JUNIOR' ||
            node.code === 'SENIOR')
    return { create: canWrite && canCreate, edit: canWrite && editable }
}
