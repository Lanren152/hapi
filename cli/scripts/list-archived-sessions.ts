/**
 * Read-only archived-session inventory (2026-12-01).
 *
 * Uses the same hub credentials as `hapi ping-peer`; never touches the SQLite
 * file directly and never deletes anything. Writes a Markdown review sheet and
 * a JSON file for scripted follow-up.
 *
 * Usage (from cli/):
 *   bun run scripts/list-archived-sessions.ts [outputDir]
 */

import { mkdir, readFile, writeFile } from 'node:fs/promises'
import os from 'node:os'
import path from 'node:path'
import { listPeerSessions, type PeerSessionListEntry } from '@/modules/pingPeer/pingPeer'

type RawSession = PeerSessionListEntry & {
    createdAt?: number | null
    lastUserMessageAt?: number | null
    pinned?: boolean | null
    attachedJob?: unknown
    metadata?: PeerSessionListEntry['metadata'] & {
        routineWorkspace?: boolean
        routineScheduleId?: string | null
        protectedAt?: number | null
    }
}

const outputDir = process.argv[2] ?? 'D:/rain/龙虾'
const inactiveDays = Number(process.argv[3] ?? 30)
if (!Number.isFinite(inactiveDays) || inactiveDays <= 0) {
    throw new Error('inactive days must be a positive number')
}
const INACTIVE_MS = inactiveDays * 24 * 60 * 60 * 1000
const stamp = new Date().toISOString().slice(0, 10)

function oneLine(value: string | null | undefined): string {
    return (value ?? '').replace(/\s+/g, ' ').trim()
}

function projectLabel(session: RawSession): string {
    const raw = session.metadata?.path ?? ''
    const parts = raw.split(/[\\/]/).filter(Boolean)
    return parts.at(-1) ?? raw
}

function ageDays(at: number, now: number): number {
    return Math.max(0, Math.floor((now - at) / (24 * 60 * 60 * 1000)))
}

function tableRow(values: Array<string | number>): string {
    return `| ${values.map((value) => String(value).replace(/\|/g, '\\|')).join(' | ')} |`
}

const settingsPath = path.join(process.env.HAPI_HOME ?? path.join(os.homedir(), '.hapi'), 'settings.json')
const settings = JSON.parse(await readFile(settingsPath, 'utf8')) as { cliApiToken?: string }
const accessToken = settings.cliApiToken?.trim()
if (!accessToken) {
    throw new Error(`missing cliApiToken in ${settingsPath}`)
}

const rows = await listPeerSessions({ includeInactive: true, limit: 200, accessToken }) as RawSession[]
const archived = rows.filter((session) => session.metadata?.lifecycleState === 'archived')
const childCounts = new Map<string, number>()
for (const session of rows) {
    const parent = session.metadata?.parentSessionId
    if (parent) childCounts.set(parent, (childCounts.get(parent) ?? 0) + 1)
}

const now = Date.now()
const inventory = archived.map((session) => {
    const updatedAt = session.updatedAt ?? session.lastUserMessageAt ?? session.createdAt ?? 0
    const children = childCounts.get(session.id) ?? 0
    const attachedJob = session.attachedJob != null
    const routine = session.metadata?.routineWorkspace === true || Boolean(session.metadata?.routineScheduleId)
    const pinned = session.pinned === true
    const protectedState = Boolean(session.metadata?.protectedAt)
    const reasons: string[] = []
    if (session.active) reasons.push('仍在运行')
    if (children > 0) reasons.push(`有 ${children} 个子会话`)
    if (attachedJob) reasons.push('挂着 job')
    if (routine) reasons.push('例程工作窗口')
    if (pinned) reasons.push('已置顶')
    if (protectedState) reasons.push('已保护')
    if (updatedAt > 0 && now - updatedAt < INACTIVE_MS) reasons.push(`${inactiveDays} 天内活动`)
    return {
        id: session.id,
        title: oneLine(session.metadata?.name) || session.id.slice(0, 8),
        active: session.active,
        updatedAt,
        ageDays: updatedAt > 0 ? ageDays(updatedAt, now) : null,
        machine: session.machineLabel ?? session.metadata?.machineId ?? '',
        project: projectLabel(session),
        path: session.metadata?.path ?? '',
        parentSessionId: session.metadata?.parentSessionId ?? null,
        childCount: children,
        routine,
        pinned,
        attachedJob,
        suggested: reasons.length === 0,
        reasons
    }
}).sort((a, b) => b.updatedAt - a.updatedAt)

const suggested = inventory.filter((row) => row.suggested)
const manual = inventory.filter((row) => !row.suggested)

await mkdir(outputDir, { recursive: true })
const markdownPath = path.join(outputDir, `HAPI归档会话候选清单-${inactiveDays}天-${stamp}.md`)
const jsonPath = path.join(outputDir, `HAPI归档会话候选清单-${inactiveDays}天-${stamp}.json`)

const lines: string[] = [
    '# HAPI 归档会话候选清单',
    '',
    `生成时间：${new Date().toLocaleString('zh-CN')}`,
    '',
    `- 归档总数：${inventory.length}`,
    `- 建议删除（${inactiveDays} 天未活动、无子会话、无 job、非例程、未置顶）：${suggested.length}`,
    `- 需人工确认：${manual.length}`,
    '',
    '> 本文件只做盘点，没有删除任何会话。删除不可恢复。',
    '',
    '## 建议删除',
    '',
    '| 标题 | 最后活动 | 天数 | 机器 | 项目 | 会话 ID |',
    '| --- | --- | ---: | --- | --- | --- |',
    ...suggested.map((row) => tableRow([
        row.title,
        row.updatedAt ? new Date(row.updatedAt).toLocaleString('zh-CN') : '未知',
        row.ageDays ?? '',
        row.machine,
        row.project,
        row.id
    ])),
    '',
    '## 需人工确认',
    '',
    '| 标题 | 最后活动 | 天数 | 机器 | 项目 | 原因 | 会话 ID |',
    '| --- | --- | ---: | --- | --- | --- | --- |',
    ...manual.map((row) => tableRow([
        row.title,
        row.updatedAt ? new Date(row.updatedAt).toLocaleString('zh-CN') : '未知',
        row.ageDays ?? '',
        row.machine,
        row.project,
        row.reasons.join('、') || '被规则排除',
        row.id
    ])),
    ''
]

await writeFile(markdownPath, lines.join('\n'), 'utf8')
await writeFile(jsonPath, JSON.stringify({ generatedAt: now, inventory }, null, 2), 'utf8')
console.log(`archived=${inventory.length} suggested=${suggested.length} manual=${manual.length}`)
console.log(markdownPath)
console.log(jsonPath)
