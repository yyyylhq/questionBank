const discard = new Set([
    'script',
    'style',
    'iframe',
    'object',
    'embed',
    'svg',
    'meta',
    'link',
    'head',
    'template',
    'img',
])
const allowed = new Set([
    'p',
    'br',
    'strong',
    'b',
    'em',
    'i',
    'u',
    's',
    'strike',
    'sup',
    'sub',
    'ul',
    'ol',
    'li',
])
const blocks = new Set([
    'div',
    'section',
    'article',
    'blockquote',
    'pre',
    'h1',
    'h2',
    'h3',
    'h4',
    'h5',
    'h6',
])

export function validGrid(
    rows: { colspan: number; rowspan: number }[][],
): boolean {
    if (!rows.length || rows.length > 200) return false
    const used = rows.map(() => new Set<number>())
    for (const [y, row] of rows.entries()) {
        let x = 0
        for (const { colspan, rowspan } of row) {
            while (used[y].has(x)) x++
            if (
                !Number.isInteger(colspan) ||
                !Number.isInteger(rowspan) ||
                colspan < 1 ||
                rowspan < 1 ||
                x + colspan > 100 ||
                y + rowspan > rows.length
            )
                return false
            for (let yy = y; yy < y + rowspan; yy++) {
                for (let xx = x; xx < x + colspan; xx++) {
                    if (used[yy].has(xx)) return false
                    used[yy].add(xx)
                }
            }
            x += colspan
        }
    }
    return (
        used[0].size > 0 &&
        used.every(
            (row) =>
                row.size === used[0].size &&
                [...row].every((column) => column < used[0].size),
        )
    )
}

/** Rebuilds clipboard content from a whitelist. Neither external attributes nor CSS are copied. */
export function sanitizeClipboard(html: string): string {
    const source = document.createElement('template')
    source.innerHTML = html
    const output = document.createElement('div')

    function appendChildren(
        input: ParentNode,
        target: HTMLElement,
        inCell: boolean,
    ) {
        for (const child of Array.from(input.childNodes)) {
            if (child.nodeType === 3) {
                target.append(document.createTextNode(child.textContent ?? ''))
                continue
            }
            if (child.nodeType !== 1) continue
            const element = child as Element
            const tag = element.localName.toLowerCase()
            if (discard.has(tag)) continue
            if (tag === 'table') {
                if (inCell)
                    target.append(
                        document.createTextNode(
                            tableText(element as HTMLTableElement),
                        ),
                    )
                else appendTable(element as HTMLTableElement, target)
                continue
            }
            if (
                blocks.has(tag) &&
                element.querySelector('table, p, div, ul, ol')
            ) {
                appendChildren(element, target, inCell)
            } else if (allowed.has(tag) || blocks.has(tag)) {
                const clean = document.createElement(
                    blocks.has(tag) ? 'p' : tag,
                )
                appendChildren(element, clean, inCell)
                target.append(clean)
            } else appendChildren(element, target, inCell)
        }
    }

    function ownRows(table: HTMLTableElement) {
        return Array.from(table.children).flatMap((child) => {
            if (child.localName === 'tr') return [child as HTMLTableRowElement]
            if (!['thead', 'tbody', 'tfoot'].includes(child.localName))
                return []
            return Array.from(child.children).filter(
                (row) => row.localName === 'tr',
            ) as HTMLTableRowElement[]
        })
    }

    function tableText(table: HTMLTableElement) {
        const clean = document.createElement('span')
        // Strip discarded elements before extracting visible text, including in nested tables.
        const clone = table.cloneNode(true) as HTMLTableElement
        clone
            .querySelectorAll([...discard].join(','))
            .forEach((node) => node.remove())
        for (const row of ownRows(clone)) {
            clean.append(
                Array.from(row.cells)
                    .map((cell) => cell.textContent?.trim() ?? '')
                    .join(' | '),
                '\n',
            )
        }
        return clean.textContent?.trim() ?? ''
    }

    function appendTable(table: HTMLTableElement, target: HTMLElement) {
        const original = ownRows(table)
        const grid = original.map((row) =>
            Array.from(row.cells).map((cell) => ({
                colspan: cell.colSpan,
                rowspan: cell.rowSpan,
            })),
        )
        if (!validGrid(grid)) {
            for (const line of tableText(table).split('\n')) {
                const p = document.createElement('p')
                p.textContent = line
                target.append(p)
            }
            return
        }

        const cleanTable = document.createElement('table')
        const body = document.createElement('tbody')
        cleanTable.append(body)
        for (const [index, row] of original.entries()) {
            const cleanRow = document.createElement('tr')
            body.append(cleanRow)
            for (const [column, cell] of Array.from(row.cells).entries()) {
                const cleanCell = document.createElement(
                    cell.localName === 'th' ? 'th' : 'td',
                )
                const spans = grid[index][column]
                if (spans.colspan > 1)
                    cleanCell.setAttribute('colspan', String(spans.colspan))
                if (spans.rowspan > 1)
                    cleanCell.setAttribute('rowspan', String(spans.rowspan))
                appendChildren(cell, cleanCell, true)
                if (!cleanCell.hasChildNodes())
                    cleanCell.append(document.createElement('p'))
                cleanRow.append(cleanCell)
            }
        }
        target.append(cleanTable)
    }

    appendChildren(source.content, output, false)
    return output.innerHTML
}
