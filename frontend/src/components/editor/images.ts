export const IMAGE_LIMIT = 5 * 1024 * 1024
export const IMAGE_TYPES = [
    'image/png',
    'image/jpeg',
    'image/webp',
    'image/gif',
]
const localId = /^local-[a-z0-9-]{1,64}$/
const dataPattern =
    /^data:image\/(?:png|jpeg|webp|gif);base64,([a-zA-Z0-9+/]+={0,2})$/

export interface ImageResources {
    add(file: File): Promise<string>
    resolve(id: string): string | undefined
}

export function isLocalAsset(id: string, source: unknown): source is string {
    if (
        !localId.test(id) ||
        typeof source !== 'string' ||
        source.length > Math.ceil(IMAGE_LIMIT / 3) * 4 + 32
    )
        return false
    const payload = dataPattern.exec(source)?.[1]
    if (!payload || payload.length % 4 !== 0) return false
    const padding = payload.endsWith('==') ? 2 : payload.endsWith('=') ? 1 : 0
    return (payload.length / 4) * 3 - padding <= IMAGE_LIMIT
}

export class LocalImages implements ImageResources {
    private sources = new Map<string, string>()

    async add(file: File): Promise<string> {
        if (!IMAGE_TYPES.includes(file.type))
            throw new Error('仅支持 PNG、JPEG、WEBP 和 GIF 图片。')
        if (file.size === 0 || file.size > IMAGE_LIMIT)
            throw new Error('图片不能为空，且单张不得超过 5 MiB。')
        const source = await new Promise<string>((resolve, reject) => {
            const reader = new FileReader()
            reader.onload = () =>
                typeof reader.result === 'string'
                    ? resolve(reader.result)
                    : reject(new Error('无法读取图片。'))
            reader.onerror = () => reject(new Error('无法读取图片。'))
            reader.readAsDataURL(file)
        })
        const id = `local-${crypto.randomUUID()}`
        if (!isLocalAsset(id, source)) throw new Error('图片格式无效。')
        this.sources.set(id, source)
        return id
    }

    resolve(id: string) {
        return this.sources.get(id)
    }

    replace(sources: Record<string, string>) {
        this.sources = new Map(Object.entries(sources))
    }
}

export function clipboardImageFiles(clipboard: DataTransfer | null): File[] {
    if (!clipboard) return []
    // Office may place a rendered image and the table HTML on the clipboard together.
    if (/<table(?:\s|>)/i.test(clipboard.getData('text/html'))) return []
    const files = Array.from(clipboard.files).filter((file) =>
        file.type.startsWith('image/'),
    )
    if (files.length) return files
    return Array.from(clipboard.items ?? []).flatMap((item) => {
        const file =
            item.kind === 'file' && item.type.startsWith('image/')
                ? item.getAsFile()
                : null
        return file ? [file] : []
    })
}
