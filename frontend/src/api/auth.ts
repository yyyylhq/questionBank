import { apiData, http } from './http'
import type {
    ChangePassword,
    Credentials,
    LoginResult,
    Profile,
} from './iam-types'

export function signIn(credentials: Credentials): Promise<LoginResult> {
    return apiData(
        http.post('/auth/login', credentials, { skipAuthentication: true }),
    )
}

export function getProfile(): Promise<Profile> {
    return apiData(http.get('/auth/me'))
}

export function changePassword(request: ChangePassword): Promise<null> {
    return apiData(http.post('/auth/change-password', request))
}

export interface MyPermissions {
    admin: boolean
    reviewEnabled: boolean
    excludesOwn: boolean
    grants: { role: 'UPLOADER' | 'REVIEWER'; stage: string; subject: string }[]
}

export function getMyPermissions(): Promise<MyPermissions> {
    return apiData(http.get('/auth/me/permissions'))
}
