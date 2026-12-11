import type { JSONContent } from '@tiptap/core'
import { isAxiosError } from 'axios'
import { apiData, http } from './http'

export interface Lookup {
    id: string
    name: string
    code: string | null
    stageId: string | null
}

export interface Lookups {
    grades: Lookup[]
    types: Lookup[]
    schools: Lookup[]
}

export interface DraftBody {
    primaryCategoryId: string
    secondaryCategoryIds: string[]
    minGradeId: string
    questionTypeId: string
    schoolId: string | null
    sourceYear: number | null
    difficulty: number
    content: JSONContent
    answer: JSONContent | null
    analysis: JSONContent | null
    options: { content: JSONContent; correct: boolean }[]
    revision: string | null
}

export interface Draft {
    questionId: string
    versionId: string
    status: string
    versionNo: number
    body: DraftBody
}

export interface Summary {
    questionId: string
    versionId: string
    text: string
    status: string
}

export function listDrafts(page: number, status?: string): Promise<Summary[]> {
    return apiData(
        http.get('/questions', {
            params: { page, status: status || undefined },
        }),
    )
}

export function loadLookups(): Promise<Lookups> {
    return apiData(http.get('/questions/lookups'))
}

export function getDraft(question: string, version: string): Promise<Draft> {
    return apiData(http.get(`/questions/${question}/versions/${version}`))
}

export function saveDraft(
    body: DraftBody,
    draft: Draft | null,
): Promise<Draft> {
    return apiData(
        draft
            ? http.put(
                  `/questions/${draft.questionId}/versions/${draft.versionId}`,
                  body,
              )
            : http.post('/questions', body),
    )
}

export async function uploadImage(file: File): Promise<string> {
    const form = new FormData()
    form.append('file', file)
    const result = await apiData<{ id: string }>(
        http.post('/files/images', form),
    )
    return result.id
}

export async function imageBlob(id: string, download = false): Promise<Blob> {
    return (
        await http.get<Blob>(`/files/${id}`, {
            responseType: 'blob',
            params: { download },
        })
    ).data
}

export function questionError(error: unknown): string {
    if (isAxiosError<{ message?: string }>(error)) {
        return error.response?.data.message || '连接失败，请稍后重试。'
    }
    return error instanceof Error ? error.message : '操作失败。'
}

export interface DraftVersion {
    id: string
    number: number
    status: string
    latest: boolean
    current: boolean
}

export function listVersions(question: string): Promise<DraftVersion[]> {
    return apiData(http.get(`/questions/${question}/versions`))
}

export function copyDraft(draft: Draft, newQuestion: boolean): Promise<Draft> {
    return apiData(
        http.post(`/questions/${draft.questionId}/drafts`, {
            sourceVersionId: draft.versionId,
            newQuestion,
        }),
    )
}

export function submitDraft(draft: Draft): Promise<Draft> {
    return apiData(
        http.post(
            `/questions/${draft.questionId}/versions/${draft.versionId}/submit`,
            {
                revision: draft.body.revision,
            },
        ),
    )
}

export interface ReviewEntry {
    versionId: string
    reviewer: string
    decision: string
    comment: string | null
    reviewedAt: string
}

export interface QueueItem {
    questionId: string
    versionId: string
    text: string
    uploader: string
    submittedAt: string
}

export function pendingReviews(page: number): Promise<QueueItem[]> {
    return apiData(http.get('/reviews/pending', { params: { page } }))
}

export function reviews(question: string): Promise<ReviewEntry[]> {
    return apiData(http.get(`/questions/${question}/reviews`))
}

export function reviewDraft(
    draft: Draft,
    decision: string,
    comment: string,
): Promise<boolean> {
    return apiData(
        http.post(
            `/questions/${draft.questionId}/versions/${draft.versionId}/review`,
            {
                decision,
                comment: comment.trim() || null,
            },
        ),
    )
}

export function reviewAccess(): Promise<boolean> {
    return apiData(http.get('/reviews/access'))
}

export function reviewDetail(
    question: string,
    version: string,
): Promise<Draft> {
    return apiData(http.get(`/reviews/pending/${question}/${version}`))
}

export function reviewHistory(
    page: number,
): Promise<(ReviewEntry & { questionId: string })[]> {
    return apiData(http.get('/reviews/history', { params: { page } }))
}
