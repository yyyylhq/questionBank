export type RoleCode = 'ADMIN' | 'UPLOADER' | 'REVIEWER'

export interface Role {
    id: number
    code: RoleCode
    name: string
}

export interface User {
    id: number
    username: string
    displayName: string
    active: boolean
    createdAt: string
    updatedAt: string
}

export interface Profile {
    user: User
    roles: Role[]
}

export interface Credentials {
    username: string
    password: string
}

export interface LoginResult {
    accessToken: string
    tokenType: string
    expiresIn: number
    profile: Profile
}

export interface UserPage {
    records: User[]
    page: number
    size: number
    total: number
}

export interface UpdateUser {
    username: string
    displayName: string
}

export interface CreateUser extends UpdateUser {
    password: string
    roleIds: number[]
}

export interface ChangePassword {
    currentPassword: string
    newPassword: string
}
