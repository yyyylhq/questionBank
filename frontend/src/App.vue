<script setup lang="ts">
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { computed, ref } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import {
    Collection,
    House,
    User,
    FolderOpened,
    Document,
    Checked,
    DataAnalysis,
    UserFilled,
    Fold,
    Expand,
    SwitchButton,
    ArrowRight,
} from '@element-plus/icons-vue'
import { useAuthStore } from './stores/auth'
const auth = useAuthStore()
const router = useRouter()
const route = useRoute()
const collapsed = ref(false)
const menu = computed(() => {
    const admin = auth.hasAnyRole(['ADMIN'])
    return [
        { name: 'home', label: '首页', icon: House },
        {
            name: 'questions',
            label: '我的题目',
            icon: Document,
            visible: auth.hasAnyRole(['ADMIN', 'UPLOADER']),
        },
        {
            name: 'reviews',
            label: '题目审核',
            icon: Checked,
            visible: auth.hasAnyRole(['ADMIN', 'REVIEWER']),
        },
        { name: 'question-bank', label: '公共题库', icon: Collection },
        {
            name: 'taxonomy',
            label: '分类管理',
            icon: FolderOpened,
            visible: auth.hasAnyRole(['ADMIN', 'UPLOADER', 'REVIEWER']),
        },
        {
            name: 'statistics',
            label: '题库统计',
            icon: DataAnalysis,
            visible: admin,
        },
        { name: 'users', label: '用户管理', icon: User, visible: admin },
        { name: 'profile', label: '个人中心', icon: UserFilled },
    ].filter((item) => item.visible !== false)
})
const current = computed(() =>
    menu.value.find((item) => item.name === route.name),
)
function logout() {
    auth.logout()
    void router.replace({ name: 'login' })
}
</script>
<template>
    <el-config-provider :locale="zhCn">
        <div
            v-if="auth.isAuthenticated"
            class="admin-shell"
            :class="{ compact: collapsed }"
        >
            <aside class="sidebar">
                <div class="brand">
                    <el-icon><Collection /></el-icon><strong>智能题库</strong>
                </div>
                <nav aria-label="主导航">
                    <RouterLink
                        v-for="item in menu"
                        :key="item.name"
                        :to="{ name: item.name }"
                        :title="item.label"
                        :aria-label="item.label"
                    >
                        <el-icon><component :is="item.icon" /></el-icon
                        ><span>{{ item.label }}</span>
                    </RouterLink>
                </nav>
            </aside>
            <div class="admin-body">
                <header class="app-header">
                    <el-button
                        class="collapse-menu"
                        :icon="collapsed ? Expand : Fold"
                        :aria-label="collapsed ? '展开导航' : '收起导航'"
                        @click="collapsed = !collapsed"
                    />
                    <span class="crumb"
                        >智能题库 <el-icon><ArrowRight /></el-icon
                    ></span>
                    <strong>{{ current?.label ?? '无访问权限' }}</strong>
                    <span class="account">{{ auth.user?.displayName }}</span>
                    <el-button :icon="SwitchButton" @click="logout"
                        >退出登录</el-button
                    >
                </header>
                <RouterView />
            </div>
        </div>
        <RouterView v-else />
    </el-config-provider>
</template>
<style>
:root {
    font-family: 'PingFang SC', 'Microsoft YaHei', system-ui, sans-serif;
    color: #24324a;
    background: #f4f6fa;
    --el-color-primary: #5265de;
    --el-color-primary-light-3: #7888ed;
    --el-color-primary-light-5: #a6b0f5;
    --el-color-primary-light-7: #cdd3fa;
    --el-color-primary-light-8: #dee3ff;
    --el-color-primary-light-9: #eef1ff;
    --el-color-primary-dark-2: #4051bd;
    --el-border-radius-base: 7px;
}
body {
    margin: 0;
}
.admin-shell {
    --rail: 208px;
    display: grid;
    grid-template-columns: var(--rail) minmax(0, 1fr);
    min-height: 100dvh;
}
.admin-shell.compact {
    --rail: 72px;
}
.sidebar {
    position: sticky;
    top: 0;
    height: 100dvh;
    overflow: auto;
    background: white;
    border-right: 1px solid #e9ecf3;
}
.brand,
.sidebar a,
.app-header,
.crumb {
    display: flex;
    align-items: center;
    gap: 12px;
}
.brand {
    height: 62px;
    font-size: 19px;
    justify-content: center;
    color: #3748b7;
}
.brand .el-icon {
    background: var(--el-color-primary);
    color: white;
    border-radius: 10px;
    padding: 7px;
    font-size: 20px;
}
.sidebar nav {
    display: grid;
    gap: 6px;
    padding: 16px 12px;
}
.sidebar a {
    height: 44px;
    padding: 0 16px;
    color: #52617a;
    border-radius: 8px;
    text-decoration: none;
    font-size: 14px;
}
.sidebar a:hover {
    background: #f5f7fb;
}
.sidebar a.router-link-exact-active {
    background: var(--el-color-primary-light-9);
    color: #4054d2;
    font-weight: 600;
    box-shadow: inset 3px 0 #5265de;
}
.sidebar a .el-icon {
    font-size: 19px;
}
.compact .sidebar a {
    padding: 0;
    justify-content: center;
}
.compact .sidebar span,
.compact .brand strong {
    display: none;
}
.app-header {
    height: 62px;
    padding: 0 24px;
    background: white;
    border-bottom: 1px solid #e9ecf3;
    font-size: 14px;
}
.crumb,
.account {
    color: #63708a;
}
.account {
    margin-left: auto;
}
.page {
    max-width: 90rem;
    margin: 1.5rem auto;
    padding: 0 1.4rem 2rem;
}
.page h1 {
    margin: 0 0 1.25rem;
    font-size: 1.4rem;
}
.notice {
    margin-bottom: 1rem;
}
.role-tags {
    display: flex;
    flex-wrap: wrap;
    gap: 0.45rem;
}
.admin-body .el-card {
    border-radius: 12px;
    border-color: #edf0f6;
}
@media (max-width: 800px) {
    .admin-shell,
    .admin-shell.compact {
        display: block;
    }
    .sidebar {
        position: static;
        height: auto;
    }
    .sidebar nav {
        display: flex;
        overflow-x: auto;
        padding: 8px;
    }
    .sidebar a,
    .compact .sidebar a {
        padding: 0 10px;
        height: 38px;
        white-space: nowrap;
        gap: 6px;
    }
    .compact .sidebar span {
        display: inline;
    }
    .brand,
    .crumb,
    .app-header .collapse-menu,
    .account {
        display: none;
    }
    .app-header {
        padding: 0 12px;
        justify-content: space-between;
        height: 50px;
    }
    .page {
        padding: 0 12px;
    }
}
</style>
