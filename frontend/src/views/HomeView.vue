<script setup lang="ts">
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
</script>

<template>
    <main class="page">
        <h1>智能题库管理系统</h1>
        <el-card shadow="never">
            <template #header>{{ auth.user?.displayName }}</template>
            <div class="role-tags">
                <el-tag
                    v-for="role in auth.roles"
                    :key="role.id"
                    effect="plain"
                    >{{ role.name }}</el-tag
                >
                <span v-if="!auth.roles.length">未分配角色</span>
            </div>
        </el-card>
    </main>
</template>
