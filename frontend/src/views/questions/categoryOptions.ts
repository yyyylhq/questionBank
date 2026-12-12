import type { ClassificationBranch } from '../../api/taxonomy'

export function knowledgePoints(tree: ClassificationBranch[]) {
    return tree.flatMap((stage) =>
        stage.children.flatMap((subject) =>
            subject.children.flatMap((section) =>
                section.children.map((point) => ({
                    id: point.id,
                    name: [
                        stage.name,
                        subject.name,
                        section.name,
                        point.name,
                    ].join(' / '),
                    stage: String(stage.id),
                    subject: String(subject.id),
                    children: point.children,
                })),
            ),
        ),
    )
}

export type KnowledgePoint = ReturnType<typeof knowledgePoints>[number]

export function categoryOptions(points: KnowledgePoint[]) {
    return points.flatMap((point) =>
        point.children.map((item) => ({
            id: String(item.id),
            name: point.name + ' / ' + item.name,
            stage: point.stage,
            subject: point.subject,
            pointId: point.id,
        })),
    )
}

export function compatibleSelections(
    primaryId: string,
    secondaryIds: string[],
    gradeId: string,
    categories: ReturnType<typeof categoryOptions>,
    grades: { id: string; stageId: string | null }[],
) {
    const primary = categories.find((item) => item.id === primaryId)
    const allowed = new Set(
        categories
            .filter(
                (item) =>
                    item.subject === primary?.subject && item.id !== primaryId,
            )
            .map((item) => item.id),
    )
    return {
        minGradeId: grades.some(
            (grade) => grade.id === gradeId && grade.stageId === primary?.stage,
        )
            ? gradeId
            : '',
        secondaryCategoryIds: secondaryIds.filter((id) => allowed.has(id)),
    }
}
