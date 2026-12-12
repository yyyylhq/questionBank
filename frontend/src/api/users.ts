import { apiData, http } from './http'
import type { CreateUser, Role, UpdateUser, User, UserPage } from './iam-types'

export function listUsers(page: number, size: number): Promise<UserPage> {
    return apiData(http.get('/users', { params: { page, size } }))
}

export function getUser(id: number): Promise<User> {
    return apiData(http.get(`/users/${id}`))
}

export function createUser(request: CreateUser): Promise<User> {
    return apiData(http.post('/users', request))
}

export function updateUser(id: number, request: UpdateUser): Promise<User> {
    return apiData(http.put(`/users/${id}`, request))
}

export function updateUserStatus(id: number, active: boolean): Promise<User> {
    return apiData(http.patch(`/users/${id}/status`, { active }))
}

export function getUserRoles(id: number): Promise<Role[]> {
    return apiData(http.get(`/users/${id}/roles`))
}

export function replaceUserRoles(
    id: number,
    roleIds: number[],
): Promise<Role[]> {
    return apiData(http.put(`/users/${id}/roles`, { roleIds }))
}

export function listRoles(): Promise<Role[]> {
    return apiData(http.get('/roles'))
}

export interface SubjectScopes {
    upload: number[]
    review: number[]
}

export function getSubjectScopes(id: number): Promise<SubjectScopes> {
    return apiData(http.get(`/users/${id}/subject-scopes`))
}

export function replaceSubjectScopes(
    id: number,
    scopes: SubjectScopes,
): Promise<SubjectScopes> {
    return apiData(http.put(`/users/${id}/subject-scopes`, scopes))
}
