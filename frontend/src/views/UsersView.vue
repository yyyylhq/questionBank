<script setup lang="ts">
import type { FormInstance, FormRules } from 'element-plus'
import { onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { requestError } from '../api/http'
import type { CreateUser, Role, User } from '../api/iam-types'
import {
    createUser,
    getUser,
    getUserRoles,
    listRoles,
    listUsers,
    replaceUserRoles,
    updateUser,
    updateUserStatus,
} from '../api/users'
import { passwordRequirements, validateNewPassword } from '../password'
import SubjectScopeDialog from '../components/SubjectScopeDialog.vue'
import { useAuthStore } from '../stores/auth'

type DialogMode = 'create' | 'detail' | 'edit' | 'roles'

const titles: Record<DialogMode, string> = {
    create: '创建用户',
    detail: '用户详情',
    edit: '编辑用户',
    roles: '分配角色',
}
const auth = useAuthStore()
const router = useRouter()
const rows = ref<User[]>([])
const scopeUser = ref<User>()
function scopesSaved() {
    notice.value = '已更新 ' + scopeUser.value?.username + ' 的授权范围。'
    scopeUser.value = undefined
}
const page = ref(1)
const size = ref(20)
const total = ref(0)
const loading = ref(false)
const listError = ref('')
const notice = ref('')
const statusUserId = ref<number | null>(null)
let listRevision = 0

const dialogOpen = ref(false)
const mode = ref<DialogMode>('create')
const selected = ref<User | null>(null)
const assigned = ref<Role[]>([])
const catalog = ref<Role[]>([])
const dialogLoading = ref(false)
const dialogReady = ref(false)
const dialogError = ref('')
const saving = ref(false)
const form = ref<FormInstance>()
let dialogRevision = 0

const model = reactive<CreateUser>({
    username: '',
    displayName: '',
    password: '',
    roleIds: [],
})
const rules: FormRules<CreateUser> = {
    username: [
        {
            required: true,
            whitespace: true,
            max: 64,
            message: '请输入用户名（最多 64 个字符）。',
        },
    ],
    displayName: [
        {
            required: true,
            whitespace: true,
            max: 100,
            message: '请输入显示名称（最多 100 个字符）。',
        },
    ],
    password: [{ required: true, validator: validateNewPassword }],
}

onMounted(() => void loadUsers())

watch(
    () => auth.hasAnyRole(['ADMIN']),
    (allowed) => {
        if (!allowed && auth.isAuthenticated)
            void router.replace({ name: 'forbidden' })
    },
)

async function loadUsers() {
    const revision = ++listRevision
    loading.value = true
    listError.value = ''
    try {
        const result = await listUsers(page.value, size.value)
        if (listRevision !== revision) return
        rows.value = result.records
        total.value = result.total
    } catch (error) {
        if (listRevision === revision) {
            rows.value = []
            listError.value = requestError(error, '加载用户列表失败。')
        }
    } finally {
        if (listRevision === revision) loading.value = false
    }
}

function setPage(value: number) {
    page.value = value
    void loadUsers()
}

function setPageSize(value: number) {
    size.value = value
    setPage(1)
}

async function openDialog(nextMode: DialogMode, user: User | null = null) {
    if (saving.value) return
    const revision = ++dialogRevision
    mode.value = nextMode
    selected.value = user
    assigned.value = []
    model.username = user?.username ?? ''
    model.displayName = user?.displayName ?? ''
    model.password = ''
    model.roleIds = []
    dialogError.value = ''
    dialogReady.value = false
    dialogLoading.value = true
    dialogOpen.value = true
    form.value?.clearValidate()
    try {
        const [detail, currentRoles, availableRoles] = await Promise.all([
            user && (nextMode === 'detail' || nextMode === 'edit')
                ? getUser(user.id)
                : null,
            user && (nextMode === 'detail' || nextMode === 'roles')
                ? getUserRoles(user.id)
                : [],
            nextMode === 'create' || nextMode === 'roles' ? listRoles() : [],
        ])
        if (dialogRevision !== revision || !dialogOpen.value) return
        if (detail) {
            selected.value = detail
            model.username = detail.username
            model.displayName = detail.displayName
        }
        assigned.value = currentRoles
        catalog.value = availableRoles
        model.roleIds = currentRoles.map((role) => role.id)
        dialogReady.value = true
    } catch (error) {
        if (dialogRevision === revision)
            dialogError.value = requestError(error, '加载用户或角色失败。')
    } finally {
        if (dialogRevision === revision) dialogLoading.value = false
    }
}

function openRowDialog(nextMode: Exclude<DialogMode, 'create'>, id: number) {
    const user = rows.value.find((row) => row.id === id)
    if (user) void openDialog(nextMode, user)
}

async function refreshOwnProfile(id: number) {
    if (id !== auth.userId) return
    try {
        await auth.refreshProfile()
    } catch (error) {
        if (auth.isAuthenticated) {
            listError.value = requestError(
                error,
                '操作已保存，当前账号信息刷新失败。',
            )
        }
    }
}

async function save() {
    if (!dialogReady.value || saving.value || mode.value === 'detail') return
    saving.value = true
    dialogError.value = ''
    const targetId = selected.value?.id
    try {
        if (
            mode.value !== 'roles' &&
            !(await form.value?.validate().catch(() => false))
        )
            return
        if (mode.value === 'create') {
            await createUser({ ...model })
            notice.value = '用户已创建。请通过「授权范围」分配上传和审核科目。'
        } else if (mode.value === 'edit' && targetId !== undefined) {
            await updateUser(targetId, {
                username: model.username,
                displayName: model.displayName,
            })
            notice.value = '用户信息已保存。'
        } else if (mode.value === 'roles' && targetId !== undefined) {
            await replaceUserRoles(targetId, model.roleIds)
            notice.value = '角色已更新。'
        }
        model.password = ''
        dialogOpen.value = false
        if (targetId !== undefined) await refreshOwnProfile(targetId)
        if (auth.hasAnyRole(['ADMIN'])) await loadUsers()
    } catch (error) {
        dialogError.value = requestError(error, '保存失败，请重试。')
    } finally {
        saving.value = false
    }
}

async function toggleStatus(id: number) {
    const user = rows.value.find((row) => row.id === id)
    if (!user || statusUserId.value !== null) return
    statusUserId.value = user.id
    listError.value = ''
    try {
        const updated = await updateUserStatus(user.id, !user.active)
        rows.value = rows.value.map((row) =>
            row.id === updated.id ? updated : row,
        )
        notice.value = updated.active ? '用户已启用。' : '用户已停用。'
        await refreshOwnProfile(user.id)
        if (auth.hasAnyRole(['ADMIN'])) await loadUsers()
    } catch (error) {
        listError.value = requestError(error, '更新用户状态失败。')
    } finally {
        statusUserId.value = null
    }
}

function displayTime(value: string) {
    return value ? `${value.replace('T', ' ').split('.')[0]} UTC` : '—'
}
</script>

<template>
    <main class="page">
        <div class="page-title">
            <h1>用户管理</h1>
            <el-button type="primary" @click="openDialog('create')"
                >创建用户</el-button
            >
        </div>

        <el-alert
            v-if="notice"
            class="notice"
            type="success"
            :title="notice"
            show-icon
            @close="notice = ''"
        />
        <el-alert
            v-if="listError"
            class="notice"
            type="error"
            :title="listError"
            :closable="false"
            show-icon
        />

        <el-card shadow="never">
            <el-table
                :data="rows"
                row-key="id"
                :empty-text="loading ? '加载中…' : '暂无用户'"
            >
                <el-table-column prop="id" label="ID" width="75" />
                <el-table-column
                    prop="username"
                    label="用户名"
                    min-width="150"
                />
                <el-table-column
                    prop="displayName"
                    label="显示名称"
                    min-width="150"
                />
                <el-table-column label="状态" width="105">
                    <template #default="{ row }">
                        <el-tag
                            :type="row.active ? 'success' : 'info'"
                            effect="plain"
                            >{{ row.active ? '已启用' : '已停用' }}</el-tag
                        >
                    </template>
                </el-table-column>
                <el-table-column label="操作" min-width="364">
                    <template #default="{ row }">
                        <el-button
                            plain
                            size="small"
                            type="primary"
                            @click="openRowDialog('detail', row.id)"
                            >详情</el-button
                        >
                        <el-button
                            plain
                            size="small"
                            type="primary"
                            @click="openRowDialog('edit', row.id)"
                            >编辑</el-button
                        >
                        <el-button
                            plain
                            size="small"
                            type="primary"
                            @click="openRowDialog('roles', row.id)"
                            >角色</el-button
                        >
                        <el-button
                            plain
                            size="small"
                            type="primary"
                            @click="scopeUser = row as User"
                            >授权范围</el-button
                        >
                        <el-popconfirm
                            :title="
                                row.active
                                    ? '停用后此用户将无法继续访问。确认停用？'
                                    : '确认启用此用户？'
                            "
                            confirm-button-text="确认"
                            cancel-button-text="取消"
                            @confirm="toggleStatus(row.id)"
                        >
                            <template #reference>
                                <el-button
                                    plain
                                    size="small"
                                    :type="row.active ? 'danger' : 'success'"
                                    :loading="statusUserId === row.id"
                                    :disabled="
                                        statusUserId !== null &&
                                        statusUserId !== row.id
                                    "
                                    >{{
                                        row.active ? '停用' : '启用'
                                    }}</el-button
                                >
                            </template>
                        </el-popconfirm>
                    </template>
                </el-table-column>
            </el-table>
            <div class="table-footer">
                <el-button :loading="loading" @click="loadUsers"
                    >刷新</el-button
                >
                <el-pagination
                    :current-page="page"
                    :page-size="size"
                    :page-sizes="[10, 20, 50, 100]"
                    :total="total"
                    layout="total, sizes, prev, pager, next"
                    :pager-count="5"
                    @update:current-page="setPage"
                    @update:page-size="setPageSize"
                />
            </div>
        </el-card>

        <el-dialog
            v-model="dialogOpen"
            :title="titles[mode]"
            width="min(92vw, 34rem)"
            :close-on-click-modal="!saving"
            :close-on-press-escape="!saving"
            :show-close="!saving"
            @closed="model.password = ''"
        >
            <p v-if="dialogLoading" role="status">加载中…</p>
            <el-alert
                v-if="dialogError"
                class="notice"
                type="error"
                :title="dialogError"
                :closable="false"
                show-icon
            />
            <el-descriptions
                v-if="dialogReady && mode === 'detail' && selected"
                :column="1"
                border
            >
                <el-descriptions-item label="用户 ID">{{
                    selected.id
                }}</el-descriptions-item>
                <el-descriptions-item label="用户名">{{
                    selected.username
                }}</el-descriptions-item>
                <el-descriptions-item label="显示名称">{{
                    selected.displayName
                }}</el-descriptions-item>
                <el-descriptions-item label="状态">{{
                    selected.active ? '已启用' : '已停用'
                }}</el-descriptions-item>
                <el-descriptions-item label="角色">
                    <span v-if="!assigned.length">未分配角色</span>
                    <span v-else class="role-tags">
                        <el-tag
                            v-for="role in assigned"
                            :key="role.id"
                            effect="plain"
                            >{{ role.name }}</el-tag
                        >
                    </span>
                </el-descriptions-item>
                <el-descriptions-item label="创建时间">{{
                    displayTime(selected.createdAt)
                }}</el-descriptions-item>
                <el-descriptions-item label="更新时间">{{
                    displayTime(selected.updatedAt)
                }}</el-descriptions-item>
            </el-descriptions>
            <el-form
                v-else-if="dialogReady"
                ref="form"
                :model="model"
                :rules="rules"
                label-position="top"
                :disabled="saving"
                @submit.prevent="save"
            >
                <template v-if="mode === 'create' || mode === 'edit'">
                    <el-form-item label="用户名" prop="username">
                        <el-input
                            v-model="model.username"
                            maxlength="64"
                            autocomplete="username"
                        />
                    </el-form-item>
                    <el-form-item label="显示名称" prop="displayName">
                        <el-input v-model="model.displayName" maxlength="100" />
                    </el-form-item>
                </template>
                <el-form-item
                    v-if="mode === 'create'"
                    label="密码"
                    prop="password"
                >
                    <el-input
                        v-model="model.password"
                        type="password"
                        maxlength="72"
                        autocomplete="new-password"
                        show-password
                    />
                    <small>{{ passwordRequirements }}</small>
                </el-form-item>
                <el-form-item
                    v-if="mode === 'create' || mode === 'roles'"
                    label="角色"
                >
                    <el-select
                        v-model="model.roleIds"
                        multiple
                        placeholder="选择角色"
                        class="role-select"
                    >
                        <el-option
                            v-for="role in catalog"
                            :key="role.id"
                            :label="`${role.name}（${role.code}）`"
                            :value="role.id"
                        />
                    </el-select>
                    <small v-if="mode === 'roles'"
                        >保存将替换
                        {{ selected?.username }}
                        的全部角色。移除角色会清除该角色的授权范围。</small
                    >
                </el-form-item>
                <el-button type="primary" native-type="submit" :loading="saving"
                    >保存</el-button
                >
            </el-form>
            <el-button
                v-if="!dialogLoading && !dialogReady"
                @click="openDialog(mode, selected)"
                >重试</el-button
            >
        </el-dialog>
        <SubjectScopeDialog
            v-if="scopeUser"
            :user="scopeUser"
            @close="scopeUser = undefined"
            @saved="scopesSaved"
        />
    </main>
</template>

<style scoped>
.page-title,
.table-footer {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 1rem;
    flex-wrap: wrap;
}

.page-title {
    margin-bottom: 1.25rem;
}

.page-title h1 {
    margin: 0;
}

.table-footer {
    margin-top: 1rem;
}

.role-select {
    width: 100%;
}
</style>
