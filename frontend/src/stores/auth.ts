import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { getProfile, signIn } from '../api/auth'
import type { Credentials, Profile, RoleCode } from '../api/iam-types'

export const useAuthStore = defineStore('auth', () => {
    const accessToken = ref<string | null>(null)
    const profile = ref<Profile | null>(null)
    const sessionRevision = ref(0)
    const user = computed(() => profile.value?.user ?? null)
    const userId = computed(() => user.value?.id ?? null)
    const username = computed(() => user.value?.username ?? null)
    const roles = computed(() => profile.value?.roles ?? [])
    const isAuthenticated = computed(() =>
        Boolean(accessToken.value && user.value),
    )

    function hasAnyRole(required: readonly RoleCode[]): boolean {
        return roles.value.some(({ code }) => required.includes(code))
    }

    function logout() {
        sessionRevision.value += 1
        accessToken.value = null
        profile.value = null
    }

    function expire(revision: number): boolean {
        if (revision !== sessionRevision.value || !accessToken.value) {
            return false
        }
        logout()
        return true
    }

    async function refreshProfile() {
        const revision = sessionRevision.value
        if (!accessToken.value) return
        const current = await getProfile()
        if (sessionRevision.value === revision) profile.value = current
    }

    async function login(credentials: Credentials): Promise<boolean> {
        logout()
        const revision = sessionRevision.value
        try {
            const result = await signIn(credentials)
            if (sessionRevision.value !== revision) return false
            accessToken.value = result.accessToken
            await refreshProfile()
            return sessionRevision.value === revision && isAuthenticated.value
        } catch (error) {
            if (sessionRevision.value === revision) logout()
            throw error
        }
    }

    return {
        accessToken,
        profile,
        sessionRevision,
        user,
        userId,
        username,
        roles,
        isAuthenticated,
        hasAnyRole,
        expire,
        refreshProfile,
        login,
        logout,
    }
})
