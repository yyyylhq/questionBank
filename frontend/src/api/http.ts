import axios from 'axios'
import type { AxiosResponse } from 'axios'

declare module 'axios' {
    interface AxiosRequestConfig {
        skipAuthentication?: boolean
        sessionRevision?: number
    }
}

interface ApiResponse<T> {
    code: string
    message: string
    data: T
}

export const http = axios.create({
    baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
    timeout: 10_000,
})

export async function apiData<T>(
    request: Promise<AxiosResponse<ApiResponse<T>>>,
): Promise<T> {
    const { data } = await request
    if (data.code !== 'OK') {
        throw new Error(data.message)
    }
    return data.data
}

export function requestError(error: unknown, fallback: string): string {
    if (!axios.isAxiosError<ApiResponse<unknown>>(error)) {
        return fallback
    }
    switch (error.response?.status) {
        case 400:
            return '输入有误，请检查表单后重试。'
        case 401:
            return fallback
        case 403:
            return '当前账号没有执行此操作的权限。'
        case 404:
            return '目标记录不存在，或已无法访问。'
        case 409:
            return '用户名已存在，请更换后重试。'
        case 503:
            return '认证服务暂不可用，请联系管理员。'
        default:
            return error.response
                ? fallback
                : '无法连接服务器，请检查网络后重试。'
    }
}

interface SessionHooks {
    token: () => string | null
    revision: () => number
    expire: (revision: number) => boolean
    unauthorized: (passwordRequest: boolean) => void
    forbidden: () => void
}

export function installSessionInterceptors(hooks: SessionHooks): () => void {
    const request = http.interceptors.request.use((config) => {
        const token = hooks.token()
        if (token && !config.skipAuthentication) {
            config.headers.set('Authorization', `Bearer ${token}`)
            config.sessionRevision = hooks.revision()
        }
        return config
    })
    const response = http.interceptors.response.use(
        undefined,
        (error: unknown) => {
            if (axios.isAxiosError(error)) {
                const revision = error.config?.sessionRevision
                if (revision !== undefined && revision === hooks.revision()) {
                    if (
                        error.response?.status === 401 &&
                        hooks.expire(revision)
                    ) {
                        hooks.unauthorized(
                            error.config?.url === '/auth/change-password',
                        )
                    } else if (error.response?.status === 403) {
                        hooks.forbidden()
                    }
                }
            }
            return Promise.reject(error)
        },
    )
    return () => {
        http.interceptors.request.eject(request)
        http.interceptors.response.eject(response)
    }
}
