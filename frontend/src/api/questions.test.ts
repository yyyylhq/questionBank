import { afterEach, expect, it } from 'vitest'
import { http } from './http'
import { copyDraft, saveDraft, submitDraft, type Draft } from './questions'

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
