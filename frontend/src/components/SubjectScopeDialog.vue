<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import type { Role, User } from '../api/iam-types'
import { requestError } from '../api/http'
import {
    getSubjectScopes,
    getUserRoles,
    replaceSubjectScopes,
    type SubjectScopes,
} from '../api/users'
import { listStages, listSubjects, type Classification } from '../api/taxonomy'

const props = defineProps<{ user: User }>()
const emit = defineEmits<{ close: []; saved: [] }>()
const loading = ref(true)
const saving = ref(false)
const ready = ref(false)
const error = ref('')
const roles = ref<Role[]>([])
const stages = ref<{ stage: Classification; subjects: Classification[] }[]>([])
const scopes = ref<SubjectScopes>({ upload: [], review: [] })
const admin = computed(() => roles.value.some((role) => role.code === 'ADMIN'))
const actions = [
    { role: 'UPLOADER', key: 'upload', name: '上传范围' },
    { role: 'REVIEWER', key: 'review', name: '审核范围' },
] as const
const available = computed(() =>
    actions.filter((action) =>
        roles.value.some((role) => role.code === action.role),
    ),
)
async function load() {
    loading.value = true
    error.value = ''
    try {
        const [assigned, selected, all] = await Promise.all([
            getUserRoles(props.user.id),
            getSubjectScopes(props.user.id),
            listStages(),
        ])
        roles.value = assigned
        scopes.value = selected
        stages.value = await Promise.all(
            all
                .filter((stage) => stage.active)
                .map(async (stage) => ({
                    stage,
                    subjects: (await listSubjects(stage.id)).filter(
                        (subject) => subject.active,
                    ),
                })),
        )
        ready.value = true
    } catch (failure) {
        error.value = requestError(failure, '授权范围加载失败。')
    } finally {
        loading.value = false
    }
}
onMounted(load)
async function save() {
    if (!ready.value || saving.value || admin.value || !available.value.length)
        return
    saving.value = true
    error.value = ''
    try {
        await replaceSubjectScopes(props.user.id, scopes.value)
        emit('saved')
    } catch (failure) {
        error.value = requestError(
            failure,
            '保存失败，请重新打开并检查用户角色和科目。',
        )
    } finally {
        saving.value = false
    }
}
</script>
<template>
    <el-dialog
        :model-value="true"
        :title="'授权范围 · ' + user.username"
        width="min(94vw,680px)"
        :close-on-click-modal="false"
        :show-close="!saving"
        :close-on-press-escape="!saving"
        @close="emit('close')"
    >
        <el-alert v-if="error" :title="error" type="error" :closable="false" />
        <p v-if="loading">正在加载授权范围…</p>
        <template v-else-if="ready">
            <el-alert
                v-if="admin"
                title="管理员不受学段和科目限制。"
                type="info"
                :closable="false"
            />
            <el-alert
                v-else-if="!available.length"
                title="请先为该用户分配上传或审核角色。"
                type="info"
                :closable="false"
            />
            <template v-else>
                <el-alert
                    title="仅允许操作已勾选的科目。清空选择会撤销该项权限，新增科目需要单独授权。"
                    type="info"
                    :closable="false"
                />
                <div class="scope-list">
                    <section v-for="action in available" :key="action.key">
                        <h3>
                            {{ action.name }}
                            <el-tag>{{ scopes[action.key].length }} 项</el-tag>
                        </h3>
                        <div
                            v-for="{ stage, subjects } in stages"
                            :key="stage.id"
                            class="stage"
                        >
                            <strong>{{ stage.name }}</strong>
                            <el-checkbox-group
                                v-if="subjects.length"
                                v-model="scopes[action.key]"
                                :disabled="saving"
                                :aria-label="action.name + ' · ' + stage.name"
                            >
                                <el-checkbox
                                    v-for="subject in subjects"
                                    :key="subject.id"
                                    :value="subject.id"
                                    :label="subject.name"
                                />
                            </el-checkbox-group>
                            <span v-else>暂无科目</span>
                        </div>
                    </section>
                </div>
            </template>
        </template>
        <template #footer>
            <el-button :disabled="saving" @click="emit('close')"
                >关闭</el-button
            >
            <el-button v-if="!ready && !loading" @click="load">重试</el-button>
            <el-button
                v-if="ready && !admin && available.length"
                type="primary"
                :loading="saving"
                @click="save"
                >保存授权</el-button
            >
        </template>
    </el-dialog>
</template>
<style scoped>
.scope-list {
    max-height: 55vh;
    overflow: auto;
}
h3 {
    display: flex;
    gap: 10px;
    align-items: center;
    color: #25314a;
    font-size: 16px;
}
.stage {
    display: grid;
    grid-template-columns: 25% minmax(0, 1fr);
    gap: 12px;
    align-items: center;
    padding: 10px 14px;
    background: #f6f8fc;
    margin-bottom: 6px;
    border-radius: 8px;
    overflow-wrap: anywhere;
}
.stage :deep(.el-checkbox-group) {
    display: flex;
    flex-wrap: wrap;
    gap: 6px 20px;
}
.stage :deep(.el-checkbox) {
    margin: 0;
}
</style>
