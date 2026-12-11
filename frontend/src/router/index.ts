import type { Pinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import type { RouterHistory } from 'vue-router'
import type { RoleCode } from '../api/iam-types'
import { useAuthStore } from '../stores/auth'

declare module 'vue-router' {
    interface RouteMeta {
        requiresAuth?: boolean
        roles?: readonly RoleCode[]
    }
}

export function createAppRouter(
    pinia: Pinia,
    history: RouterHistory = createWebHistory(import.meta.env.BASE_URL),
) {
    const router = createRouter({
        history,
        routes: [
            {
                path: '/login',
                name: 'login',
                component: () => import('../views/LoginView.vue'),
            },
            {
                path: '/',
                name: 'home',
                meta: { requiresAuth: true },
                component: () => import('../views/HomeView.vue'),
            },
            {
                path: '/users',
                name: 'users',
                meta: { requiresAuth: true, roles: ['ADMIN'] },
                component: () => import('../views/UsersView.vue'),
            },
            {
                path: '/taxonomy',
                name: 'taxonomy',
                meta: {
                    requiresAuth: true,
                    roles: ['ADMIN', 'UPLOADER', 'REVIEWER'],
                },
                component: () => import('../views/TaxonomyView.vue'),
            },
            {
                path: '/questions',
                name: 'questions',
                meta: { requiresAuth: true, roles: ['ADMIN', 'UPLOADER'] },
                component: () => import('../views/questions/QuestionsView.vue'),
            },
            {
                path: '/reviews',
                name: 'reviews',
                meta: { requiresAuth: true, roles: ['ADMIN', 'REVIEWER'] },
                component: () => import('../views/questions/ReviewsView.vue'),
            },
            {
                path: '/question-bank',
                name: 'question-bank',
                meta: { requiresAuth: true },
                component: () =>
                    import('../views/questions/QuestionBankView.vue'),
            },
            {
                path: '/statistics',
                name: 'statistics',
                meta: { requiresAuth: true, roles: ['ADMIN'] },
                component: () =>
                    import('../views/questions/StatisticsView.vue'),
            },
            {
                path: '/profile',
                name: 'profile',
                meta: { requiresAuth: true },
                component: () => import('../views/ProfileView.vue'),
            },
            {
                path: '/403',
                name: 'forbidden',
                meta: { requiresAuth: true },
                component: () => import('../views/ForbiddenView.vue'),
            },
            {
                path: '/editor-playground',
                name: 'editor-playground',
                component: () =>
                    import('../views/editor/EditorPlaygroundView.vue'),
            },
            { path: '/:pathMatch(.*)*', redirect: { name: 'home' } },
        ],
    })

    router.beforeEach((to) => {
        const auth = useAuthStore(pinia)
        if (to.name === 'login' && auth.isAuthenticated) return { name: 'home' }
        if (to.meta.requiresAuth && !auth.isAuthenticated)
            return { name: 'login' }
        if (to.meta.roles?.length && !auth.hasAnyRole(to.meta.roles))
            return { name: 'forbidden' }
    })
    return router
}
