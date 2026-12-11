/* global URL */
import { onBeforeUnmount, ref } from 'vue'
import type { JSONContent } from '@tiptap/core'
import { imageBlob, questionError, uploadImage } from '../../api/questions'
import {
    IMAGE_LIMIT,
    IMAGE_TYPES,
    type ImageResources,
} from '../../components/editor/images'

export function useQuestionImages() {
    const urls = new Map<string, string>()
    const downloadable = ref<string[]>([])
    let disposed = false
    function cache(id: string, blob: Blob) {
        if (disposed || urls.has(id)) return
        urls.set(id, URL.createObjectURL(blob))
    }
    onBeforeUnmount(() => {
        disposed = true
        for (const url of urls.values()) URL.revokeObjectURL(url)
    })
    const images: ImageResources = {
        async add(file) {
            if (file.size === 0 || file.size > IMAGE_LIMIT)
                throw new Error('图片不能为空，且单张不得超过 5 MiB。')
            if (file.type && !IMAGE_TYPES.includes(file.type))
                throw new Error('仅支持 PNG、JPEG、WEBP 或 GIF 图片。')
            try {
                const id = await uploadImage(file)
                cache(id, file)
                return id
            } catch (failure) {
                throw new Error(questionError(failure), { cause: failure })
            }
        },
        resolve: (id) => urls.get(id),
    }
    async function preload(documents: (JSONContent | null)[]) {
        const ids = new Set<string>()
        function visit(node: JSONContent | null) {
            if (
                node?.type === 'image' &&
                typeof node.attrs?.resourceId === 'string'
            )
                ids.add(node.attrs.resourceId)
            node?.content?.forEach(visit)
        }
        documents.forEach(visit)
        await Promise.all(
            [...ids]
                .filter((id) => !urls.has(id))
                .map(async (id) => cache(id, await imageBlob(id))),
        )
        downloadable.value = [...ids]
    }
    return { images, preload, downloadable }
}
