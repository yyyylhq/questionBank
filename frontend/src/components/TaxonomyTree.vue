<script setup lang="ts">
import { reactive } from 'vue'
import type { TreeNode } from '../taxonomy/tree'

defineProps<{ nodes: TreeNode[]; selectedKey: string | null }>()
const emit = defineEmits<{ select: [key: string] }>()
const collapsed = reactive(new Set<string>())

function toggle(key: string) {
    if (collapsed.has(key)) collapsed.delete(key)
    else collapsed.add(key)
}
</script>

<template>
    <ul class="tree-list">
        <li v-for="node in nodes" :key="node.key">
            <div class="tree-row">
                <button
                    v-if="node.children.length"
                    type="button"
                    class="tree-toggle"
                    :aria-label="`${collapsed.has(node.key) ? '展开' : '折叠'} ${node.name}`"
                    :aria-expanded="!collapsed.has(node.key)"
                    @click="toggle(node.key)"
                >
                    {{ collapsed.has(node.key) ? '▸' : '▾' }}
                </button>
                <span v-else class="tree-spacer" aria-hidden="true"></span>
                <button
                    type="button"
                    class="tree-node"
                    :aria-pressed="node.key === selectedKey"
                    @click="emit('select', node.key)"
                >
                    <span class="node-name">{{ node.name }}</span>
                    <small class="node-code">{{ node.code }}</small>
                    <span
                        class="node-status"
                        :class="{ inactive: !node.active }"
                        >{{ node.active ? '启用' : '停用' }}</span
                    >
                </button>
            </div>
            <TaxonomyTree
                v-if="node.children.length && !collapsed.has(node.key)"
                :nodes="node.children"
                :selected-key="selectedKey"
                @select="emit('select', $event)"
            />
        </li>
    </ul>
</template>

<style scoped>
.tree-list {
    list-style: none;
    margin: 0;
    padding: 0;
}
.tree-list .tree-list {
    margin-left: 1rem;
    padding-left: 0.35rem;
    border-left: 1px solid #e2e9e7;
}
.tree-row {
    display: flex;
    align-items: center;
    margin: 0.15rem 0;
}
.tree-toggle,
.tree-spacer {
    width: 1.45rem;
    flex: 0 0 1.45rem;
}
.tree-toggle,
.tree-node {
    background: transparent;
    border: 0;
    cursor: pointer;
    color: inherit;
}
.tree-toggle {
    color: #516667;
    font-size: 1rem;
}
.tree-node {
    display: flex;
    align-items: center;
    gap: 0.5rem;
    text-align: left;
    width: 100%;
    min-width: 0;
    padding: 0.45rem;
    border-radius: 0.35rem;
    font: inherit;
}
.tree-node:hover {
    background: #f0f5f3;
}
.tree-node[aria-pressed='true'] {
    background: #e2f2ec;
    color: #145e51;
    font-weight: 600;
}
.node-name {
    min-width: 0;
    overflow-wrap: anywhere;
}
.node-code,
.node-status {
    color: #526765;
    font-size: 0.75rem;
}
.node-code {
    overflow-wrap: anywhere;
}
.node-status {
    margin-left: auto;
    flex-shrink: 0;
}
.node-status.inactive {
    color: #8b4b16;
}
</style>
