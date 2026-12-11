<template>
    <main class="page">
        <el-result
            icon="warning"
            title="403 无访问权限"
            sub-title="当前账号没有权限访问此页面。"
        >
            <template #extra>
                <RouterLink :to="{ name: 'home' }">返回首页</RouterLink>
            </template>
        </el-result>
    </main>
</template>
