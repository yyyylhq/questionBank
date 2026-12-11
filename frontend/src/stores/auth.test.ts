import { AxiosError } from 'axios'
import type { AxiosAdapter, AxiosResponse } from 'axios'
import { createPinia } from 'pinia'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createMemoryHistory } from 'vue-router'
import { http, installSessionInterceptors } from '../api/http'
import type { Profile, RoleCode } from '../api/iam-types'
import { createAppRouter } from '../router'
import { useAuthStore } from './auth'

vi.mock('../views/LoginView.vue', () => ({ default: {} }))
vi.mock('../views/HomeView.vue', () => ({ default: {} }))
vi.mock('../views/UsersView.vue', () => ({ default: {} }))
vi.mock('../views/ProfileView.vue', () => ({ default: {} }))
vi.mock('../views/ForbiddenView.vue', () => ({ default: {} }))

const credentials = { username: 'fixture', password: 'fixture-password' }

function profileFor(...codes: RoleCode[]): Profile {
    return {
        user: {
            id: 12,
            username: 'fixture',
            displayName: '测试用户',
            active: true,
            createdAt: '2026-12-11T04:00:00',
            updatedAt: '2026-12-11T04:00:00',
        },
        roles: codes.map((code, index) => ({
            id: index + 1,
            code,
            name: code,
        })),
    }
}

function response(
    config: Parameters<AxiosAdapter>[0],
    status: number,
    data: unknown,
): AxiosResponse {
    return { config, status, statusText: String(status), headers: {}, data }
}

function reject(config: Parameters<AxiosAdapter>[0], status: number): never {
    throw new AxiosError(
        `HTTP ${status}`,
        undefined,
        config,
        undefined,
        response(config, status, {
            code: `HTTP_${status}`,
            message: 'Rejected',
            data: null,
        }),
    )
}

describe('IAM 认证与路由', () => {
    const defaultAdapter = http.defaults.adapter
    let auth: ReturnType<typeof useAuthStore>
    let router: ReturnType<typeof createAppRouter>
    let uninstall: () => void
    let protectedStatus: number
    let loginStatus: number
    let returnedProfile: Profile
    const requests: Array<{ url?: string; authorization: unknown }> = []
    const unauthorized = vi.fn()
    const forbidden = vi.fn()

    beforeEach(() => {
        const pinia = createPinia()
        auth = useAuthStore(pinia)
        router = createAppRouter(pinia, createMemoryHistory())
        protectedStatus = 200
        loginStatus = 200
        returnedProfile = profileFor('UPLOADER', 'ADMIN')
        requests.length = 0
        unauthorized
            .mockReset()
            .mockImplementation(() => router.replace({ name: 'login' }))
        forbidden.mockReset()
        uninstall = installSessionInterceptors({
            token: () => auth.accessToken,
            revision: () => auth.sessionRevision,
            expire: auth.expire,
            unauthorized,
            forbidden,
        })
        http.defaults.adapter = async (config) => {
            requests.push({
                url: config.url,
                authorization: config.headers.get('Authorization'),
            })
            if (config.url === '/auth/login') {
                if (loginStatus !== 200) reject(config, loginStatus)
                return response(config, 200, {
                    code: 'OK',
                    message: 'Success',
                    data: {
                        accessToken: 'fixture-token',
                        tokenType: 'Bearer',
                        expiresIn: 900,
                        profile: profileFor('REVIEWER'),
                    },
                })
            }
            if (protectedStatus !== 200) reject(config, protectedStatus)
            return response(config, 200, {
                code: 'OK',
                message: 'Success',
                data: returnedProfile,
            })
        }
    })

    afterEach(() => {
        uninstall()
        http.defaults.adapter = defaultAdapter
    })

    it('登录后请求本人资料并自动附加 Bearer，使用最新的多角色集合', async () => {
        await expect(auth.login(credentials)).resolves.toBe(true)
        expect(requests).toEqual([
            { url: '/auth/login', authorization: undefined },
            { url: '/auth/me', authorization: 'Bearer fixture-token' },
        ])
        expect(auth.userId).toBe(12)
        expect(auth.isAuthenticated).toBe(true)
        expect(auth.hasAnyRole(['ADMIN'])).toBe(true)
        expect(auth.hasAnyRole(['REVIEWER', 'UPLOADER'])).toBe(true)
        expect(auth.hasAnyRole(['REVIEWER'])).toBe(false)
    })

    it('登录失败保留错误且不触发已登录会话失效逻辑', async () => {
        loginStatus = 401
        await expect(auth.login(credentials)).rejects.toHaveProperty(
            'response.status',
            401,
        )
        expect(auth.isAuthenticated).toBe(false)
        expect(auth.accessToken).toBeNull()
        expect(unauthorized).not.toHaveBeenCalled()
    })

    it('本人资料读取失败时清除待确认的令牌', async () => {
        protectedStatus = 500
        await expect(auth.login(credentials)).rejects.toHaveProperty(
            'response.status',
            500,
        )
        expect(auth.accessToken).toBeNull()
        expect(auth.profile).toBeNull()
    })

    it('并发 401 只清除一次会话并跳转登录页', async () => {
        await auth.login(credentials)
        await router.push({ name: 'home' })
        protectedStatus = 401
        await Promise.allSettled([http.get('/users'), http.get('/roles')])
        expect(unauthorized).toHaveBeenCalledTimes(1)
        await unauthorized.mock.results[0]?.value
        expect(router.currentRoute.value.name).toBe('login')
        expect(auth.accessToken).toBeNull()
        expect(auth.profile).toBeNull()
    })

    it('403 只提示无权限并保留会话', async () => {
        await auth.login(credentials)
        protectedStatus = 403
        await expect(http.get('/users')).rejects.toHaveProperty(
            'response.status',
            403,
        )
        expect(forbidden).toHaveBeenCalledTimes(1)
        expect(unauthorized).not.toHaveBeenCalled()
        expect(auth.isAuthenticated).toBe(true)
    })

    it('已失效会话的迟到 401 无法清除新会话', async () => {
        await auth.login(credentials)
        const adapter = http.defaults.adapter as AxiosAdapter
        let finish: (() => void) | undefined
        let started!: () => void
        const reachedAdapter = new Promise<void>((resolve) => {
            started = resolve
        })
        http.defaults.adapter = (config) => {
            if (config.url !== '/slow') return adapter(config)
            return new Promise((_resolve, rejectPromise) => {
                finish = () => {
                    rejectPromise(
                        new AxiosError(
                            'HTTP 401',
                            undefined,
                            config,
                            undefined,
                            response(config, 401, null),
                        ),
                    )
                }
                started()
            })
        }
        const oldRequest = http.get('/slow').catch((error: unknown) => error)
        await reachedAdapter
        await auth.login(credentials)
        finish?.()
        await oldRequest
        expect(auth.isAuthenticated).toBe(true)
        expect(unauthorized).not.toHaveBeenCalled()
    })

    it('新建 store 未登录，访问受保护页面时跳转登录', async () => {
        await router.push({ name: 'users' })
        expect(router.currentRoute.value.name).toBe('login')
    })

    it('ADMIN 可以访问用户管理，且访问登录页时返回首页', async () => {
        await auth.login(credentials)
        await router.push({ name: 'users' })
        expect(router.currentRoute.value.name).toBe('users')
        await router.push({ name: 'login' })
        expect(router.currentRoute.value.name).toBe('home')
    })

    it.each(['UPLOADER', 'REVIEWER'] as const)(
        '%s 访问用户管理时进入 403 页面',
        async (role) => {
            returnedProfile = profileFor(role)
            await auth.login(credentials)
            await router.push({ name: 'users' })
            expect(router.currentRoute.value.name).toBe('forbidden')
            expect(auth.isAuthenticated).toBe(true)
        },
    )

    it('退出清除个人资料、角色和令牌，后续请求不附加令牌', async () => {
        await auth.login(credentials)
        auth.logout()
        await http.get('/users')
        expect(auth.isAuthenticated).toBe(false)
        expect(auth.roles).toEqual([])
        expect(auth.userId).toBeNull()
        expect(auth.accessToken).toBeNull()
        expect(requests.at(-1)?.authorization).toBeUndefined()
    })
})
