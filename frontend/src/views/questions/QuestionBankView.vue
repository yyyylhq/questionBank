<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import type { JSONContent } from '@tiptap/core'
import { apiData, http } from '../../api/http'
import { questionError, type Lookups } from '../../api/questions'
import QuestionEditor from '../../components/editor/QuestionEditor.vue'
import { useQuestionImages } from './useQuestionImages'

interface Hit {
    id: string
    text: string
    stage: string
    subject: string
    grade: string
    category: string
    type: string
    year: number | null
    school: string | null
    difficulty: number
}

interface Published {
    id: string
    versionNo: number
    content: JSONContent
    answer: JSONContent | null
    analysis: JSONContent | null
    options: { content: JSONContent; correct: boolean }[]
}

type PathNode = { id: string; name: string }
const paths = ref<PathNode[][]>([])
const metadata = ref<Lookups>({ grades: [], types: [], schools: [] })
const hits = ref<Hit[]>([])
const total = ref(0)
const page = ref(1)
const selected = ref<Published | null>(null)
const error = ref('')
const busy = ref(false)
const detailBusy = ref(false)
const filters = ref<Record<string, string | undefined>>({})
const numeric = ref<{
    sourceYear?: number
    minDifficulty?: number
    maxDifficulty?: number
}>({})
function reset() {
    filters.value = {}
    numeric.value = {}
    void search(1)
}
const choices = computed(() => {
    type Entry = { id: string; label: string }
    const levels: Entry[][] = [[], [], [], [], []]
    const seen = levels.map(() => new Set<string>())
    for (const path of paths.value) {
        const names: string[] = []
        path.forEach(({ id, name }, depth) => {
            names.push(name)
            if (!seen[depth].has(id)) {
                seen[depth].add(id)
                levels[depth].push({ id, label: names.join(' / ') })
            }
        })
    }
    const lookup = (items: Lookups[keyof Lookups]) =>
        items.map((item) => ({ id: item.id, label: item.name }))
    return [
        { key: 'stageId', label: '学段', items: levels[0] },
        { key: 'subjectId', label: '科目', items: levels[1] },
        {
            key: 'gradeId',
            label: '学生年级',
            items: lookup(metadata.value.grades),
        },
        { key: 'sectionId', label: '板块', items: levels[2] },
        { key: 'pointId', label: '知识点', items: levels[3] },
        { key: 'primaryCategoryId', label: '主题型', items: levels[4] },
        { key: 'secondaryCategoryId', label: '副题型', items: levels[4] },
        {
            key: 'typeId',
            label: '作答形式',
            items: lookup(metadata.value.types),
        },
        {
            key: 'schoolId',
            label: '来源学校',
            items: lookup(metadata.value.schools),
        },
    ]
})
const { images, preload, downloadable } = useQuestionImages()

onMounted(async () => {
    try {
        const [classification, lookups] = await Promise.all([
            apiData<PathNode[][]>(
                http.get('/question-bank/classification-paths'),
            ),
            apiData<Lookups>(http.get('/question-bank/lookups')),
            search(1),
        ])
        paths.value = classification
        metadata.value = lookups
    } catch (failure) {
        error.value = questionError(failure)
    }
})
async function search(next: number) {
    if (busy.value) return
    busy.value = true
    error.value = ''
    try {
        const result = await apiData<{
            entries: Hit[]
            total: number
            page: number
        }>(
            http.get('/question-bank', {
                params: { ...filters.value, ...numeric.value, page: next },
            }),
        )
        hits.value = result.entries
        total.value = result.total
        page.value = result.page
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        busy.value = false
    }
}

async function show(id: string) {
    if (detailBusy.value) return
    detailBusy.value = true
    try {
        const result = await apiData<Published>(
            http.get(`/question-bank/${id}`),
        )
        await preload([
            result.content,
            result.answer,
            result.analysis,
            ...result.options.map((o) => o.content),
        ])
        selected.value = result
    } catch (failure) {
        error.value = questionError(failure)
    } finally {
        detailBusy.value = false
    }
}
</script>

<template>
    <main class="bank">
        <h1>公共题库</h1>
        <el-alert v-if="error" :title="error" type="error" show-icon />
        <el-form
            label-position="top"
            class="filters"
            @submit.prevent="search(1)"
        >
            <el-form-item label="题干关键词">
                <el-input v-model="filters.keyword" maxlength="100" clearable />
            </el-form-item>
            <el-form-item
                v-for="field in choices"
                :key="field.key"
                :label="field.label"
            >
                <el-select v-model="filters[field.key]" filterable clearable>
                    <el-option
                        v-for="item in field.items"
                        :key="item.id"
                        :label="item.label"
                        :value="item.id"
                    />
                </el-select>
            </el-form-item>
            <el-form-item label="年份">
                <el-input-number
                    v-model="numeric.sourceYear"
                    :min="1000"
                    :max="9999"
                    :precision="0"
                />
            </el-form-item>
            <el-form-item label="最低难度系数">
                <el-input-number
                    v-model="numeric.minDifficulty"
                    :min="0"
                    :max="1"
                    :step="0.001"
                    :precision="3"
                />
            </el-form-item>
            <el-form-item label="最高难度系数">
                <el-input-number
                    v-model="numeric.maxDifficulty"
                    :min="0"
                    :max="1"
                    :step="0.001"
                    :precision="3"
                />
            </el-form-item>
            <el-form-item label="查询">
                <el-button type="primary" native-type="submit" :loading="busy"
                    >搜索</el-button
                >
                <el-button @click="reset">清空筛选</el-button>
            </el-form-item>
        </el-form>
        <el-table
            v-loading="busy"
            :data="hits"
            empty-text="暂无符合条件的已发布题目"
        >
            <el-table-column prop="text" label="题干" min-width="220" />
            <el-table-column prop="subject" label="科目" />
            <el-table-column prop="grade" label="最低年级" />
            <el-table-column prop="category" label="主题型" />
            <el-table-column prop="difficulty" label="难度" />
            <el-table-column label="操作">
                <template #default="{ row }">
                    <el-button
                        plain
                        type="primary"
                        :disabled="detailBusy"
                        @click="show(row.id)"
                        >详情</el-button
                    >
                </template>
            </el-table-column>
        </el-table>
        <el-pagination
            :current-page="page"
            :page-size="30"
            :total="total"
            layout="prev, pager, next, total"
            @current-change="search"
        />
        <section v-if="selected" :key="selected.id">
            <h2>已发布版本 {{ selected.versionNo }}</h2>
            <p v-if="downloadable.length">
                <a
                    v-for="(id, index) in downloadable"
                    :key="id"
                    :href="images.resolve(id)"
                    :download="`question-image-${id}`"
                >
                    下载图片 {{ index + 1 }}
                </a>
            </p>
            <h3>题干</h3>
            <QuestionEditor
                :initial-value="selected.content"
                :image-resources="images"
                readonly
                storage-mode
            />
            <template v-if="selected.options.length">
                <h3>选项</h3>
                <div v-for="(option, index) in selected.options" :key="index">
                    <p>
                        选项 {{ index + 1
                        }}{{ option.correct ? ' · 正确' : '' }}
                    </p>
                    <QuestionEditor
                        :initial-value="option.content"
                        :image-resources="images"
                        readonly
                        storage-mode
                    />
                </div>
            </template>
            <template v-if="selected.answer">
                <h3>答案</h3>
                <QuestionEditor
                    :initial-value="selected.answer"
                    :image-resources="images"
                    readonly
                    storage-mode
                />
            </template>
            <template v-if="selected.analysis">
                <h3>解析</h3>
                <QuestionEditor
                    :initial-value="selected.analysis"
                    :image-resources="images"
                    readonly
                    storage-mode
                />
            </template>
        </section>
    </main>
</template>

<style scoped>
.bank {
    max-width: 76rem;
    margin: auto;
    padding: 1rem;
}

.filters {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(12rem, 1fr));
    gap: 0 1rem;
}
</style>
