import { afterEach, expect, it } from 'vitest'
import { changePassword } from './auth'
import { http } from './http'
import {
    createUser,
    getUser,
    getUserRoles,
    getSubjectScopes,
    replaceSubjectScopes,
    listRoles,
    listUsers,
    replaceUserRoles,
    updateUser,
    updateUserStatus,
} from './users'

const original = http.defaults.adapter
afterEach(() => {
    http.defaults.adapter = original
})

it('IAM 管理与改密请求使用实际 Controller 路径和 DTO 字段', async () => {
    const calls: unknown[] = []
    http.defaults.adapter = async (config) => {
        calls.push([
            config.method,
            config.url,
            config.params,
            config.data ? JSON.parse(config.data) : undefined,
        ])
        return {
            config,
            status:
                config.method === 'post' && config.url === '/users' ? 201 : 200,
            statusText: 'OK',
            headers: {},
            data: {
                code: 'OK',
                message: 'Success',
                data:
                    config.url === '/auth/change-password' ? null : { id: 42 },
            },
        }
    }
    const user = { username: 'sample', displayName: '示例用户' }
    const creation = { ...user, password: 'Test-password-42', roleIds: [1, 3] }
    const passwordChange = {
        currentPassword: 'Before-password-42',
        newPassword: 'After-password-42',
    }
    await listUsers(2, 50)
    await getUser(42)
    await expect(createUser(creation)).resolves.toEqual({ id: 42 })
    await updateUser(42, user)
    await updateUserStatus(42, false)
    await getUserRoles(42)
    await replaceUserRoles(42, [])
    await getSubjectScopes(42)
    await replaceSubjectScopes(42, { upload: [1, 4], review: [2] })
    await listRoles()
    await expect(changePassword(passwordChange)).resolves.toBeNull()
    expect(calls).toEqual([
        ['get', '/users', { page: 2, size: 50 }, undefined],
        ['get', '/users/42', undefined, undefined],
        ['post', '/users', undefined, creation],
        ['put', '/users/42', undefined, user],
        ['patch', '/users/42/status', undefined, { active: false }],
        ['get', '/users/42/roles', undefined, undefined],
        ['put', '/users/42/roles', undefined, { roleIds: [] }],
        ['get', '/users/42/subject-scopes', undefined, undefined],
        [
            'put',
            '/users/42/subject-scopes',
            undefined,
            { upload: [1, 4], review: [2] },
        ],
        ['get', '/roles', undefined, undefined],
        ['post', '/auth/change-password', undefined, passwordChange],
    ])
})
