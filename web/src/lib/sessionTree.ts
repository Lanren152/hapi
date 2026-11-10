import type { SessionSummary } from '@hapi/protocol'

/**
 * Session-tree helpers for the web sidebar (2026-11-05, orchestration).
 *
 * Children carry `metadata.parentSessionId`; the sidebar orders them directly
 * under their parent and renders one indent level per depth (visual cap 2).
 * Pinned/unpinned partitions are ordered separately so the pin divider keeps
 * its meaning.
 */

export type SessionTreeMeta = {
    /** 0 = root, 1 = child, 2 = grandchild, ... (render caps the indent). */
    depth: number
    /** Direct parent's display name when the parent is in the list. */
    parentName: string | null
    /** Direct children that are active or thinking right now. */
    activeChildCount: number
    /** Direct children in the list, used by the per-parent collapse control. */
    childCount: number
}

export function sessionDisplayName(session: Pick<SessionSummary, 'id' | 'metadata'>): string {
    const name = session.metadata?.name?.trim()
    if (name) return name
    // Untitled sessions get a prompt-derived title from the hub; prefer it
    // over the directory basename for parent labels.
    const promptTitle = session.metadata?.promptTitle?.trim()
    if (promptTitle) return promptTitle
    const path = session.metadata?.path?.trim()
    const base = path?.split(/[\\/]/).filter(Boolean).pop()
    if (base) return base
    return session.id.slice(0, 8)
}

/**
 * Depth-first order: every child sits right after its parent; roots keep their
 * incoming order. Orphans (parent missing from the list) stay roots, and a
 * parent cycle cannot drop rows (unvisited sessions append in original order).
 */
export function orderSessionsForTree(sessions: readonly SessionSummary[]): SessionSummary[] {
    if (sessions.length < 2) return [...sessions]

    const ids = new Set(sessions.map((session) => session.id))
    const childrenByParent = new Map<string, SessionSummary[]>()
    const roots: SessionSummary[] = []

    for (const session of sessions) {
        const parentId = session.metadata?.parentSessionId
        if (parentId && parentId !== session.id && ids.has(parentId)) {
            const children = childrenByParent.get(parentId) ?? []
            children.push(session)
            childrenByParent.set(parentId, children)
        } else {
            roots.push(session)
        }
    }

    const ordered: SessionSummary[] = []
    const visited = new Set<string>()
    const visit = (session: SessionSummary): void => {
        if (visited.has(session.id)) return
        visited.add(session.id)
        ordered.push(session)
        for (const child of childrenByParent.get(session.id) ?? []) {
            visit(child)
        }
    }
    for (const root of roots) visit(root)
    for (const session of sessions) visit(session)
    return ordered
}

export function buildSessionTreeMeta(sessions: readonly SessionSummary[]): Map<string, SessionTreeMeta> {
    const byId = new Map(sessions.map((session) => [session.id, session]))
    const activeChildren = new Map<string, number>()
    const childCounts = new Map<string, number>()

    for (const session of sessions) {
        const parentId = session.metadata?.parentSessionId
        if (!parentId || !byId.has(parentId)) continue
        childCounts.set(parentId, (childCounts.get(parentId) ?? 0) + 1)
        if (session.active || session.thinking) {
            activeChildren.set(parentId, (activeChildren.get(parentId) ?? 0) + 1)
        }
    }

    const meta = new Map<string, SessionTreeMeta>()
    for (const session of sessions) {
        const parentId = session.metadata?.parentSessionId
        let depth = 0
        let current = parentId && byId.has(parentId) ? byId.get(parentId) : undefined
        const seen = new Set<string>([session.id])
        while (current && !seen.has(current.id)) {
            seen.add(current.id)
            depth += 1
            const nextId = current.metadata?.parentSessionId
            current = nextId && byId.has(nextId) ? byId.get(nextId) : undefined
        }
        const parent = parentId && byId.has(parentId) ? byId.get(parentId) : null
        meta.set(session.id, {
            depth,
            parentName: parent ? sessionDisplayName(parent) : null,
            activeChildCount: activeChildren.get(session.id) ?? 0,
            childCount: childCounts.get(session.id) ?? 0
        })
    }
    return meta
}
