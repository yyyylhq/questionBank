import { afterEach, describe, expect, it, vi } from 'vitest'

describe('HTTP 请求实例', () => {
    afterEach(() => {
        vi.unstubAllEnvs()
        vi.resetModules()
    })

    it('默认使用 /api 作为请求前缀', async () => {
        vi.stubEnv('VITE_API_BASE_URL', '')
        const { http } = await import('./http')

        expect(http.getUri({ url: '/questions' })).toBe('/api/questions')
    })

    it('使用环境变量配置的请求前缀', async () => {
        vi.stubEnv('VITE_API_BASE_URL', 'https://example.com/api')
        const { http } = await import('./http')

        expect(http.getUri({ url: '/questions' })).toBe(
            'https://example.com/api/questions',
        )
    })
})
