<script setup lang="ts">
import type { FormInstance, FormRules } from 'element-plus'
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { requestError } from '../api/http'
import type { Credentials } from '../api/iam-types'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const router = useRouter()
const form = ref<FormInstance>()
const credentials = reactive<Credentials>({ username: '', password: '' })
const pending = ref(false)
const errorMessage = ref('')
const rules: FormRules<Credentials> = {
    username: [
        {
            required: true,
            whitespace: true,
            max: 64,
            message: '请输入用户名（最多 64 个字符）。',
        },
    ],
    password: [
        { required: true, whitespace: true, max: 72, message: '请输入密码。' },
    ],
}

async function submit() {
    if (pending.value || !form.value) return
    errorMessage.value = ''
    pending.value = true
    try {
        if (!(await form.value.validate().catch(() => false))) return
        if (await auth.login({ ...credentials }))
            await router.replace({ name: 'home' })
    } catch (error) {
        errorMessage.value = requestError(
            error,
            '登录失败，请检查用户名、密码或账号状态。',
        )
    } finally {
        pending.value = false
    }
}
</script>

<template>
    <main class="login">
        <section class="login-panel" aria-labelledby="login-title">
            <p class="login-brand">智能题库管理系统</p>
            <h1 id="login-title">账号登录</h1>
            <el-alert
                v-if="errorMessage"
                class="notice"
                type="error"
                :title="errorMessage"
                :closable="false"
                show-icon
            />
            <el-form
                ref="form"
                :model="credentials"
                :rules="rules"
                label-position="top"
                :disabled="pending"
                @submit.prevent="submit"
            >
                <el-form-item label="用户名" prop="username">
                    <el-input
                        v-model="credentials.username"
                        autocomplete="username"
                        maxlength="64"
                    />
                </el-form-item>
                <el-form-item label="密码" prop="password">
                    <el-input
                        v-model="credentials.password"
                        type="password"
                        autocomplete="current-password"
                        maxlength="72"
                        show-password
                    />
                </el-form-item>
                <el-button
                    class="submit"
                    type="primary"
                    native-type="submit"
                    :loading="pending"
                    >登录</el-button
                >
            </el-form>
            <p class="login-note">刷新或关闭页面后，需要重新登录。</p>
        </section>
    </main>
</template>

<style scoped>
.login {
    box-sizing: border-box;
    min-height: 100dvh;
    display: grid;
    place-items: center;
    padding: 1rem;
    background: linear-gradient(
        135deg,
        #102d2b 0%,
        #1c4c43 52%,
        #e7f3ee 52%,
        #f1f7f5 100%
    );
}

.login-panel {
    box-sizing: border-box;
    width: min(100%, 28rem);
    padding: clamp(1.5rem, 5vw, 2.75rem);
    border-radius: 0.8rem;
    background: white;
    box-shadow: 0 1rem 3rem #122e282b;
}

.login-brand {
    color: #197565;
    font-weight: 700;
    margin: 0 0 0.65rem;
}

h1 {
    margin: 0 0 1.5rem;
    font-size: 1.9rem;
}

.submit {
    width: 100%;
}

.login-note {
    margin: 1.25rem 0 0;
    color: #516667;
    font-size: 0.875rem;
}
</style>
