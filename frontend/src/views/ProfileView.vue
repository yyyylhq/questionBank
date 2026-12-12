<script setup lang="ts">
import type { FormInstance, FormRules } from 'element-plus'
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
    changePassword,
    getMyPermissions,
    type MyPermissions,
} from '../api/auth'
import { requestError } from '../api/http'
import { passwordRequirements, validateNewPassword } from '../password'
import { useAuthStore } from '../stores/auth'

const auth = useAuthStore()
const router = useRouter()
const permissions = ref<MyPermissions>()
const permissionError = ref('')
const loadingPermissions = ref(false)
const modules = computed(() => {
    const data = permissions.value
    if (!data) return []
    const upload = data.grants.filter((grant) => grant.role === 'UPLOADER')
    const review = data.grants.filter((grant) => grant.role === 'REVIEWER')
    const scope = (grants: MyPermissions['grants']) => [
        ...new Set(grants.map((g) => g.stage + ' · ' + g.subject)),
    ]
    const all = ['全部学段和科目']
    return [
        {
            name: '题目上传',
            enabled: data.admin || upload.length > 0,
            detail: data.admin
                ? '管理全部题目，可创建、编辑和提交草稿'
                : auth.hasAnyRole(['UPLOADER'])
                  ? upload.length
                      ? '可新建、编辑和提交本人题目'
                      : '未分配上传范围，已有题目仅可查看'
                  : '未分配上传角色',
            scope: data.admin ? all : scope(upload),
        },
        {
            name: '题目审核',
            enabled: data.reviewEnabled,
            detail: data.reviewEnabled
                ? data.excludesOwn
                    ? '可审核他人的题目，不能审核本人上传的题目'
                    : '可审核本人和他人上传的题目'
                : !auth.hasAnyRole(['REVIEWER'])
                  ? '未分配审核角色'
                  : review.length
                    ? '当前系统未启用审核员审核'
                    : '未分配审核范围',
            scope: data.admin ? all : scope(review),
        },
        {
            name: '分类管理',
            enabled: data.admin || data.grants.length > 0,
            detail: data.admin
                ? '管理学段、科目和下级分类'
                : data.grants.length
                  ? '可查看并新增板块、知识点和题型'
                  : '未分配上传或审核范围',
            scope: data.admin ? all : scope(data.grants),
        },
        {
            name: '公共题库',
            enabled: true,
            detail: '搜索和查看已发布题目',
            scope: [],
        },
        {
            name: '用户管理',
            enabled: data.admin,
            detail: data.admin ? '管理账号、角色和授权范围' : '仅管理员可用',
            scope: [],
        },
        {
            name: '题库统计',
            enabled: data.admin,
            detail: data.admin
                ? '查看全库统计和管理待清理资源'
                : '仅管理员可用',
            scope: [],
        },
    ]
})
async function loadPermissions() {
    if (loadingPermissions.value) return
    loadingPermissions.value = true
    permissionError.value = ''
    try {
        await auth.refreshProfile()
        permissions.value = await getMyPermissions()
    } catch (error) {
        permissions.value = undefined
        permissionError.value = requestError(error, '权限加载失败，请重试。')
    } finally {
        loadingPermissions.value = false
    }
}
onMounted(loadPermissions)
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
            <div class="account-stack">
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
                        <el-descriptions-item label="账号状态"
                            ><el-tag
                                :type="auth.user.active ? 'success' : 'danger'"
                                >{{
                                    auth.user.active ? '已启用' : '已停用'
                                }}</el-tag
                            ></el-descriptions-item
                        >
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
            <el-card shadow="never">
                <template #header
                    ><div class="permission-header">
                        <strong>我的权限</strong>
                        <el-button
                            size="small"
                            plain
                            type="primary"
                            :loading="loadingPermissions"
                            @click="loadPermissions"
                            >刷新权限</el-button
                        >
                    </div></template
                >
                <el-alert
                    v-if="permissionError"
                    type="error"
                    :title="permissionError"
                    :closable="false"
                />
                <p v-else-if="loadingPermissions">正在读取权限…</p>
                <template v-else-if="permissions">
                    <section
                        v-for="item in modules"
                        :key="item.name"
                        class="permission-row"
                    >
                        <div class="module-title">
                            <strong>{{ item.name }}</strong>
                            <el-tag
                                size="small"
                                :type="item.enabled ? 'success' : 'info'"
                                >{{
                                    item.enabled ? '已授权' : '未授权'
                                }}</el-tag
                            >
                        </div>
                        <div class="description">{{ item.detail }}</div>
                        <div v-if="item.scope.length" class="role-tags">
                            <el-tag
                                v-for="name in item.scope"
                                :key="name"
                                effect="plain"
                                >{{ name }}</el-tag
                            >
                        </div>
                    </section>
                    <p v-if="!permissions.admin" class="hint">
                        如需调整权限，请联系管理员。授权变更后可点击「刷新权限」。
                    </p>
                </template>
            </el-card>
        </div>
    </main>
</template>

<style scoped>
.account-stack {
    display: grid;
    gap: 1rem;
    min-width: 0;
}
.permission-header,
.module-title {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 12px;
}
.permission-row {
    padding: 15px 0;
    border-bottom: 1px solid #edf0f6;
}
.permission-row:first-child {
    padding-top: 0;
}
.permission-row:last-of-type {
    border-bottom: none;
    padding-bottom: 0;
}
.description,
.hint {
    margin: 6px 0 0;
    font-size: 14px;
    line-height: 1.6;
    color: #607089;
}
.permission-row .role-tags {
    margin-top: 8px;
}
.hint {
    margin-top: 18px;
}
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
