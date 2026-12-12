import { afterEach, expect, it } from 'vitest'
import { http } from './http'
import {
    listDrafts,
    pendingReviews,
    copyDraft,
    saveDraft,
    submitDraft,
    type Draft,
} from './questions'

const original = http.defaults.adapter
afterEach(() => {
    http.defaults.adapter = original
})

it('保留 BIGINT 字符串，并按不同动作发送草稿快照与修订', async () => {
    const draft: Draft = {
        questionId: '9223372036854775800',
        versionId: '9223372036854775801',
        status: 'DRAFT',
        versionNo: 1,
        body: {
            primaryCategoryId: '1',
            secondaryCategoryIds: [],
            minGradeId: '4',
            questionTypeId: '8',
            schoolId: null,
            sourceYear: null,
            difficulty: 0.5,
            content: { type: 'doc', content: [{ type: 'paragraph' }] },
            answer: null,
            analysis: null,
            options: [],
            revision: '2026-12-11T12:34:56.123456',
        },
    }
    const calls: unknown[] = []
    http.defaults.adapter = async (config) => {
        calls.push([config.method, config.url, JSON.parse(config.data)])
        return {
            config,
            status: 200,
            statusText: 'OK',
            headers: {},
            data: { code: 'OK', data: draft },
        }
    }
    await saveDraft(draft.body, null)
    await saveDraft(draft.body, draft)
    await copyDraft(draft, false)
    await submitDraft(draft)
    const base = `/questions/${draft.questionId}`
    const version = `${base}/versions/${draft.versionId}`
    expect(calls).toEqual([
        ['post', '/questions', draft.body],
        ['put', version, draft.body],
        [
            'post',
            `${base}/drafts`,
            { sourceVersionId: draft.versionId, newQuestion: false },
        ],
        ['post', `${version}/submit`, { revision: draft.body.revision }],
    ])
})

it('我的题目一次请求全部可见题目，权限由服务端判断', async () => {
    const data = Array.from({ length: 100 }, (_, i) => ({
        questionId: String(i + 1),
        text: '题干',
        status: 'DRAFT',
        versionId: String(i + 1),
        subject: '语文',
        grade: '七年级',
        type: '简答题',
        uploader: 'demo2',
    }))
    http.defaults.adapter = async (config) => {
        expect(config.method).toBe('get')
        expect(config.url).toBe('/questions')
        expect(config.params).toBeUndefined()
        return {
            config,
            status: 200,
            statusText: 'OK',
            headers: {},
            data: { code: 'OK', data },
        }
    }
    expect(await listDrafts()).toEqual(data)
})

it('待审队列不限制为第一页，保留代提交账号及历史空值', async () => {
    const rows = Array.from({ length: 31 }, (_, index) => ({
        questionId: String(31 - index),
        versionId: String(31 - index),
        text: '题干',
        uploader: 'demo2',
        submitter: index === 0 ? 'admin' : null,
        submittedAt: '2026-12-12 18:28:16',
    }))
    http.defaults.adapter = async (config) => {
        expect(config.url).toBe('/reviews/pending')
        expect(config.params).toBeUndefined()
        return {
            config,
            status: 200,
            statusText: 'OK',
            headers: {},
            data: { code: 'OK', data: rows },
        }
    }
    expect(await pendingReviews()).toEqual(rows)
})
