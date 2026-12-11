<script setup lang="ts">
import type { FormInstance, FormRules } from 'element-plus'
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { changePassword } from '../api/auth'
import { requestError } from '../api/http'
import { passwordRequirements, validateNewPassword } from '../password'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const router = useRouter()
const form = ref<FormInstance>()
const model = reactive({
    currentPassword: '',
    newPassword: '',
    confirmation: '',
})
const pending = ref(false)
const message = ref('')
const succeeded = ref(false)
const rules: FormRules<typeof model> = {
    currentPassword: [
        { required: true, whitespace: true, message: '请输入当前密码。' },
    ],
    newPassword: [{ required: true, validator: validateNewPassword }],
    confirmation: [
        {
            required: true,
            validator: (_rule, value: string, done) => {
                done(
                    value && value === model.newPassword
                        ? undefined
                        : new Error('两次输入的新密码不一致。'),
                )
            },
        },
    ],
}

async function save() {
    if (pending.value || !form.value) return
    pending.value = true
    message.value = ''
    succeeded.value = false
    try {
        if (!(await form.value.validate().catch(() => false))) return
        await changePassword({
            currentPassword: model.currentPassword,
            newPassword: model.newPassword,
        })
        form.value?.resetFields()
        succeeded.value = true
        message.value = '密码已修改，当前会话继续有效。'
    } catch (error) {
        message.value = requestError(error, '密码修改失败，请重试。')
    } finally {
        pending.value = false
    }
}

function logout() {
    auth.logout()
    void router.replace({ name: 'login' })
}
</script>

<template>
    <main class="page">
        <h1>个人中心</h1>
        <div v-if="auth.user" class="profile-grid">
            <el-card shadow="never">
                <template #header>账号信息</template>
                <el-descriptions :column="1">
                    <el-descriptions-item label="用户名">{{
                        auth.username
                    }}</el-descriptions-item>
                    <el-descriptions-item label="显示名称">{{
                        auth.user.displayName
                    }}</el-descriptions-item>
                    <el-descriptions-item label="用户 ID">{{
                        auth.userId
                    }}</el-descriptions-item>
                    <el-descriptions-item label="角色">
                        <span v-if="!auth.roles.length">未分配角色</span>
                        <span v-else class="role-tags">
                            <el-tag
                                v-for="role in auth.roles"
                                :key="role.id"
                                effect="plain"
                                >{{ role.name }}</el-tag
                            >
                        </span>
                    </el-descriptions-item>
                </el-descriptions>
                <el-button plain @click="logout">退出登录</el-button>
            </el-card>
            <el-card shadow="never">
                <template #header>修改密码</template>
                <el-alert
                    v-if="message"
                    class="notice"
                    :title="message"
                    :type="succeeded ? 'success' : 'error'"
                    :closable="false"
                    show-icon
                />
                <el-form
                    ref="form"
                    :model="model"
                    :rules="rules"
                    label-position="top"
                    :disabled="pending"
                    @submit.prevent="save"
                >
                    <el-form-item label="当前密码" prop="currentPassword">
                        <el-input
                            v-model="model.currentPassword"
                            type="password"
                            autocomplete="current-password"
                            maxlength="72"
                            show-password
                        />
                    </el-form-item>
                    <el-form-item label="新密码" prop="newPassword">
                        <el-input
                            v-model="model.newPassword"
                            type="password"
                            autocomplete="new-password"
                            maxlength="72"
                            show-password
                        />
                        <small>{{ passwordRequirements }}</small>
                    </el-form-item>
                    <el-form-item label="确认新密码" prop="confirmation">
                        <el-input
                            v-model="model.confirmation"
                            type="password"
                            autocomplete="new-password"
                            maxlength="72"
                            show-password
                        />
                    </el-form-item>
                    <el-button
                        type="primary"
                        native-type="submit"
                        :loading="pending"
                        >保存密码</el-button
                    >
                </el-form>
            </el-card>
        </div>
    </main>
</template>

<style scoped>
.profile-grid {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1.25fr);
    gap: 1rem;
    align-items: start;
}

@media (max-width: 740px) {
    .profile-grid {
        grid-template-columns: 1fr;
    }
}
</style>
