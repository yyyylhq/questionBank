import { computed, ref } from 'vue'
import { getClassificationTree, taxonomyError } from '../api/taxonomy'
import type { TreeFilters } from '../api/taxonomy'
import { findNode, mapTree } from './tree'
import type { TreeNode } from './tree'

export function useTaxonomyTree() {
    const nodes = ref<TreeNode[]>([])
    const selectedKey = ref<string | null>(null)
    const selected = computed(() => findNode(nodes.value, selectedKey.value))
    const loading = ref(false)
    const error = ref('')
    let revision = 0

    async function refresh(
        filters: TreeFilters,
        preferredKey = selectedKey.value,
    ) {
        const request = ++revision
        loading.value = true
        error.value = ''
        try {
            const result = await getClassificationTree(filters)
            if (request !== revision) return
            nodes.value = mapTree(result)
            selectedKey.value = findNode(nodes.value, preferredKey)
                ? preferredKey
                : null
        } catch (failure) {
            if (request !== revision) return
            nodes.value = []
            selectedKey.value = null
            error.value = taxonomyError(
                failure,
                '分类树加载失败，请重试。',
                '分类树加载冲突，请刷新后重试。',
            )
        } finally {
            if (request === revision) loading.value = false
        }
    }

    return { nodes, selectedKey, selected, loading, error, refresh }
}
