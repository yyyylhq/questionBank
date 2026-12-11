<script setup lang="ts">
import { RouterLink, RouterView, useRouter } from 'vue-router'
import { useAuthStore } from './stores/auth'

const auth = useAuthStore()
const router = useRouter()

function logout() {
    auth.logout()
    void router.replace({ name: 'login' })
}
</script>

<template>
    <div class="app-shell">
        <header v-if="auth.isAuthenticated" class="app-header">
            <RouterLink :to="{ name: 'home' }" class="brand"
                >智能题库</RouterLink
            >
            <nav aria-label="主导航">
                <RouterLink :to="{ name: 'home' }">首页</RouterLink>
                <RouterLink
                    v-if="auth.hasAnyRole(['ADMIN'])"
                    :to="{ name: 'users' }"
                >
                    用户管理
                </RouterLink>
                <RouterLink
                    v-if="auth.hasAnyRole(['ADMIN', 'UPLOADER', 'REVIEWER'])"
                    :to="{ name: 'taxonomy' }"
                    >分类管理</RouterLink
                >
                <RouterLink :to="{ name: 'editor-playground' }"
                    >编辑器原型</RouterLink
                >
                <RouterLink
                    v-if="auth.hasAnyRole(['ADMIN', 'UPLOADER'])"
                    :to="{ name: 'questions' }"
                    >我的题目</RouterLink
                >
                <RouterLink
                    v-if="auth.hasAnyRole(['ADMIN', 'REVIEWER'])"
                    :to="{ name: 'reviews' }"
                    >题目审核</RouterLink
                >
                <RouterLink :to="{ name: 'question-bank' }"
                    >公共题库</RouterLink
                >
                <RouterLink
                    v-if="auth.hasAnyRole(['ADMIN'])"
                    :to="{ name: 'statistics' }"
                    >题库统计</RouterLink
                >
                <RouterLink :to="{ name: 'profile' }">个人中心</RouterLink>
            </nav>
            <div class="header-account">
                <span>{{ auth.user?.displayName }}</span>
                <el-button plain size="small" @click="logout"
                    >退出登录</el-button
                >
            </div>
        </header>
        <RouterView />
    </div>
</template>

<style>
:root {
    font-family: 'PingFang SC', 'Microsoft YaHei', system-ui, sans-serif;
    color: #172627;
    background: #f3f6f6;
    --el-color-primary: #197565;
}

body {
    margin: 0;
}

.app-header {
    display: flex;
    align-items: center;
    gap: 2rem;
    min-height: 4rem;
    padding: 0.4rem max(1rem, calc((100% - 76rem) / 2));
    background: #102d2b;
    color: #effaf7;
    flex-wrap: wrap;
}

.app-header a {
    color: inherit;
    text-decoration: none;
}

.app-header .brand {
    font-weight: 700;
    white-space: nowrap;
}

.app-header nav,
.header-account {
    display: flex;
    align-items: center;
    gap: 1.2rem;
}

.app-header nav .router-link-exact-active {
    color: #a8e6d0;
    text-decoration: underline;
    text-underline-offset: 0.45rem;
}

.header-account {
    margin-inline-start: auto;
}

.page {
    max-width: 76rem;
    margin: 2.5rem auto;
    padding: 0 1rem 2rem;
}

.page h1 {
    margin: 0 0 1.25rem;
    font-size: 1.65rem;
}

.notice {
    margin-bottom: 1rem;
}

.role-tags {
    display: flex;
    flex-wrap: wrap;
    gap: 0.45rem;
}

@media (max-width: 640px) {
    .app-header {
        gap: 0.75rem;
    }

    .header-account {
        margin-inline-start: 0;
    }

    .page {
        margin-top: 1.5rem;
    }
}
</style>
