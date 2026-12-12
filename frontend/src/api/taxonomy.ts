import { isAxiosError } from 'axios'
import { apiData, http, requestError } from './http'

export interface Classification {
    id: number
    parentId: number | null
    code: string
    name: string
    sortOrder: number
    active: boolean
}

export interface ClassificationBranch extends Classification {
    children: ClassificationBranch[]
}

export interface TreeFilters {
    stageId?: number
    subjectId?: number
    active?: boolean
}

export interface ClassificationDetails {
    name: string
    sortOrder?: number
}

export const childPaths = {
    stage: 'stages',
    subject: 'subjects',
    section: 'sections',
    point: 'points',
} as const

export const childCollections = {
    stage: 'subjects',
    subject: 'sections',
    section: 'points',
    point: 'categories',
} as const

export type ParentLevel = keyof typeof childPaths
export type EditableLevel = 'section' | 'point' | 'category'

const editablePaths = {
    section: 'sections',
    point: 'points',
    category: 'categories',
} as const

export function listStages(): Promise<Classification[]> {
    return apiData(http.get('/taxonomy/stages'))
}

export function listSubjects(stageId: number): Promise<Classification[]> {
    return apiData(http.get(`/taxonomy/stages/${stageId}/subjects`))
}

export function getClassificationTree(
    filters: TreeFilters,
): Promise<ClassificationBranch[]> {
    return apiData(http.get('/taxonomy/tree', { params: filters }))
}

export function createStage(
    details: ClassificationDetails,
): Promise<Classification> {
    return apiData(http.post('/taxonomy/stages', details))
}

export function deleteClassification(
    level: 'stage' | 'subject' | 'section',
    id: number,
): Promise<null> {
    return apiData(http.delete(`/taxonomy/${childPaths[level]}/${id}`))
}

export function createChild(
    level: ParentLevel,
    parentId: number,
    details: ClassificationDetails & { code?: string },
): Promise<Classification> {
    return apiData(
        http.post(
            `/taxonomy/${childPaths[level]}/${parentId}/${childCollections[level]}`,
            {
                name: details.name,
                ...(level === 'stage' ? { code: details.code } : {}),
                sortOrder: details.sortOrder,
            },
        ),
    )
}

export function updateClassification(
    level: EditableLevel,
    id: number,
    details: ClassificationDetails,
): Promise<Classification> {
    return apiData(
        http.put(`/taxonomy/${editablePaths[level]}/${id}`, {
            name: details.name,
            sortOrder: details.sortOrder,
        }),
    )
}

export function setClassificationStatus(
    level: EditableLevel,
    id: number,
    active: boolean,
): Promise<Classification> {
    return apiData(
        http.patch(`/taxonomy/${editablePaths[level]}/${id}/status`, {
            active,
        }),
    )
}

export function taxonomyError(
    error: unknown,
    fallback: string,
    conflict: string,
): string {
    return isAxiosError(error) && error.response?.status === 409
        ? conflict
        : requestError(error, fallback)
}
