import { describe, expect, it } from 'bun:test'
import type { Database } from 'bun:sqlite'
import { Store } from './index'

const SHANGHAI = 'Asia/Shanghai'
const NOW = Date.UTC(2026, 10, 24, 0, 0) // 2026-11-24 08:00 Shanghai

function createStore() {
    return new Store(':memory:')
}

describe('schedules store', () => {
    it('creates a manual daily schedule and computes next_at', () => {
        const store = createStore()
        const schedule = store.schedules.createManual('ns', {
            title: '吃降压药',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI,
            remindBeforeMin: 10,
            description: '每天固定吃药',
            outputPath: '/tmp/meds'
        }, NOW)

        expect(schedule.source).toBe('manual')
        expect(schedule.runMode).toBe('reminder')
        expect(schedule.description).toBe('每天固定吃药')
        expect(schedule.outputPath).toBe('/tmp/meds')
        expect(schedule.nextAt).toBe(Date.UTC(2026, 10, 24, 1, 0))
        expect(schedule.enabled).toBe(true)
        expect(schedule.remindBeforeMin).toBe(10)
        expect(store.schedules.list('ns')).toHaveLength(1)
        store.close()
    })

    it('patches timing fields and keeps next_at for title-only edits', () => {
        const store = createStore()
        const schedule = store.schedules.createManual('ns', {
            title: '旧标题',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI
        }, NOW)
        const nextAt = schedule.nextAt

        const titleOnly = store.schedules.updateManual(schedule.id, 'ns', { title: '新标题' }, NOW + 1_000)
        expect(titleOnly.outcome).toBe('updated')
        if (titleOnly.outcome !== 'updated') throw new Error('unreachable')
        expect(titleOnly.schedule.title).toBe('新标题')
        expect(titleOnly.schedule.nextAt).toBe(nextAt)

        const later = store.schedules.updateManual(schedule.id, 'ns', { atTime: '10:00' }, NOW + 2_000)
        expect(later.outcome).toBe('updated')
        if (later.outcome !== 'updated') throw new Error('unreachable')
        expect(later.schedule.nextAt).toBe(Date.UTC(2026, 10, 24, 2, 0))
        store.close()
    })

    it('soft-deletes manual rows and rejects Windows edits', () => {
        const store = createStore()
        const manual = store.schedules.createManual('ns', {
            title: '手填',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI
        }, NOW)
        expect(store.schedules.deleteManual(manual.id, 'ns', NOW + 1).outcome).toBe('deleted')
        expect(store.schedules.list('ns')).toHaveLength(0)
        expect(store.schedules.list('ns', true)).toHaveLength(1)
        expect(store.schedules.list('ns', true)[0]?.removedAt).toBe(NOW + 1)

        const snapshot = store.schedules.upsertWindows('ns', [{
            externalId: '\\DouyinMonitor',
            title: 'DouyinMonitor',
            kind: 'daily',
            atTime: '09:17',
            timezone: SHANGHAI,
            nextAt: Date.UTC(2026, 10, 25, 1, 17)
        }], NOW)
        expect(snapshot.upserted).toBe(1)
        const windows = store.schedules.list('ns').find((row) => row.source === 'windows')!
        expect(store.schedules.updateManual(windows.id, 'ns', { title: 'x' }).outcome).toBe('read-only')
        expect(store.schedules.deleteManual(windows.id, 'ns').outcome).toBe('read-only')
        store.close()
    })

    it('upserts a whole Windows snapshot and soft-deletes missing tasks', () => {
        const store = createStore()
        const first = store.schedules.upsertWindows('ns', [
            {
                externalId: '\\A',
                title: 'A',
                kind: 'daily',
                atTime: '09:00',
                timezone: SHANGHAI,
                nextAt: 1
            },
            {
                externalId: '\\B',
                title: 'B',
                kind: 'weekly',
                atTime: '10:00',
                weekdays: '4',
                timezone: SHANGHAI,
                nextAt: 2
            }
        ], NOW)
        expect(first.upserted).toBe(2)
        expect(first.removed).toBe(0)

        const second = store.schedules.upsertWindows('ns', [{
            externalId: '\\A',
            title: 'A renamed',
            kind: 'daily',
            atTime: '09:05',
            timezone: SHANGHAI,
            nextAt: 3
        }], NOW + 10)
        expect(second.upserted).toBe(1)
        expect(second.removed).toBe(1)
        expect(store.schedules.list('ns').map((row) => row.title).sort()).toEqual(['A renamed'])

        const reAdd = store.schedules.upsertWindows('ns', [
            {
                externalId: '\\A',
                title: 'A renamed',
                kind: 'daily',
                atTime: '09:05',
                timezone: SHANGHAI,
                nextAt: 3
            },
            {
                externalId: '\\B',
                title: 'B',
                kind: 'weekly',
                atTime: '10:00',
                weekdays: '4',
                timezone: SHANGHAI,
                nextAt: 4
            }
        ], NOW + 20)
        expect(reAdd.upserted).toBe(2)
        expect(store.schedules.list('ns').map((row) => row.title).sort()).toEqual(['A renamed', 'B'])
        store.close()
    })

    it('stores aliases for manual rows and only allows alias edits on Windows rows', () => {
        const store = createStore()
        const manual = store.schedules.createManual('ns', {
            title: '吃药',
            alias: '每天吃药',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI
        }, NOW)
        expect(manual.alias).toBe('每天吃药')
        const manualAlias = store.schedules.updateManual(manual.id, 'ns', { alias: '降压药' }, NOW + 1)
        expect(manualAlias.outcome).toBe('updated')
        if (manualAlias.outcome !== 'updated') throw new Error('unreachable')
        expect(manualAlias.schedule.alias).toBe('降压药')

        store.schedules.upsertWindows('ns', [{
            externalId: '\\DouyinMonitor',
            title: 'DouyinMonitor',
            kind: 'daily',
            atTime: '09:17',
            timezone: SHANGHAI,
            nextAt: 1
        }], NOW)
        const windows = store.schedules.list('ns').find((row) => row.source === 'windows')!
        const aliasOnly = store.schedules.updateManual(windows.id, 'ns', { alias: '抖音监控' }, NOW + 2)
        expect(aliasOnly.outcome).toBe('updated')
        if (aliasOnly.outcome !== 'updated') throw new Error('unreachable')
        expect(aliasOnly.schedule.alias).toBe('抖音监控')

        expect(store.schedules.updateManual(windows.id, 'ns', { atTime: '10:00' }).outcome).toBe('read-only')
        expect(store.schedules.updateManual(windows.id, 'ns', {
            alias: 'x',
            title: 'y'
        }).outcome).toBe('read-only')

        // Collector snapshots never own alias; a re-push must preserve it.
        store.schedules.upsertWindows('ns', [{
            externalId: '\\DouyinMonitor',
            title: 'DouyinMonitor renamed',
            alias: '采集器别名',
            kind: 'daily',
            atTime: '09:17',
            timezone: SHANGHAI,
            nextAt: 2
        }], NOW + 3)
        expect(store.schedules.get(windows.id, 'ns')?.alias).toBe('抖音监控')
        store.close()
    })

    it('rejects aliases longer than 60 characters', () => {
        const store = createStore()
        expect(() => store.schedules.createManual('ns', {
            title: '长别名',
            alias: 'x'.repeat(61),
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI
        }, NOW)).toThrow('alias')
        store.close()
    })

    it('accepts logon/once Windows rows with null next_at', () => {
        const store = createStore()
        const result = store.schedules.upsertWindows('ns', [
            {
                externalId: '\\cc-connect',
                title: 'cc-connect',
                kind: 'logon',
                timezone: SHANGHAI,
                nextAt: null
            },
            {
                externalId: '\\HappyDaemon',
                title: 'Happy Daemon',
                kind: 'once',
                timezone: SHANGHAI,
                nextAt: null,
                description: '开机守护',
                action: 'node daemon.js',
                outputPath: 'D:\\rain\\out',
                lastOutputAt: 123,
                lastOutputCount: 4
            }
        ], NOW)
        expect(result.upserted).toBe(2)
        expect(store.schedules.list('ns').map((row) => row.kind).sort()).toEqual(['logon', 'once'])
        const daemon = store.schedules.list('ns').find((row) => row.title === 'Happy Daemon')!
        expect(daemon.runMode).toBe('mirror')
        expect(daemon.description).toBe('开机守护')
        expect(daemon.action).toBe('node daemon.js')
        expect(daemon.outputPath).toBe('D:\\rain\\out')
        expect(daemon.lastOutputCount).toBe(4)
        expect(store.schedules.listDue(NOW + 60_000)).toHaveLength(0)
        store.close()
    })

    it('patches weekly and monthly timing fields', () => {
        const store = createStore()
        const weekly = store.schedules.createManual('ns', {
            title: '周报',
            kind: 'weekly',
            atTime: '09:00',
            weekdays: '1',
            timezone: SHANGHAI
        }, NOW)
        const weeklyUpdate = store.schedules.updateManual(weekly.id, 'ns', {
            atTime: '07:30',
            weekdays: '5,3'
        }, NOW + 1_000)
        expect(weeklyUpdate.outcome).toBe('updated')
        if (weeklyUpdate.outcome !== 'updated') throw new Error('unreachable')
        expect(weeklyUpdate.schedule.atTime).toBe('07:30')
        expect(weeklyUpdate.schedule.weekdays).toBe('3,5')
        expect(weeklyUpdate.schedule.nextAt).not.toBeNull()

        const monthly = store.schedules.createManual('ns', {
            title: '月报',
            kind: 'monthly',
            atTime: '09:00',
            monthDay: 15,
            timezone: SHANGHAI
        }, NOW)
        const monthlyUpdate = store.schedules.updateManual(monthly.id, 'ns', {
            atTime: '10:00',
            monthDay: 20
        }, NOW + 2_000)
        expect(monthlyUpdate.outcome).toBe('updated')
        if (monthlyUpdate.outcome !== 'updated') throw new Error('unreachable')
        expect(monthlyUpdate.schedule.atTime).toBe('10:00')
        expect(monthlyUpdate.schedule.monthDay).toBe(20)
        expect(monthlyUpdate.schedule.nextAt).not.toBeNull()
        store.close()
    })

    it('fires once per due occurrence and lists only eligible rows', () => {
        const store = createStore()
        const schedule = store.schedules.createManual('ns', {
            title: '到期',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI
        }, NOW)
        const dueAt = schedule.nextAt!
        expect(store.schedules.listDue(dueAt - 1)).toHaveLength(0)
        expect(store.schedules.listDue(dueAt)).toHaveLength(1)

        expect(store.schedules.markFired(schedule.id, dueAt + 5, dueAt + 86_400_000)).toBe(true)
        expect(store.schedules.markFired(schedule.id, dueAt + 6, dueAt + 86_400_000)).toBe(false)
        expect(store.schedules.listDue(dueAt + 7)).toHaveLength(0)
        store.close()
    })

    it('records a Windows run only when lastRunAt advances past a known baseline', () => {
        const store = createStore()
        const item = {
            externalId: '\\DouyinMonitor',
            title: 'DouyinMonitor',
            kind: 'daily' as const,
            atTime: '09:17',
            timezone: SHANGHAI,
            nextAt: NOW + 60_000
        }
        // First sight is a baseline, not a run: a fresh hub must not backfill.
        const first = store.schedules.upsertWindows('ns', [{
            ...item,
            lastRunAt: NOW - 3_600_000,
            lastResult: 0
        }], NOW)
        expect(first.finishedRuns).toHaveLength(0)
        const id = first.changedIds[0]!

        const repeated = store.schedules.upsertWindows('ns', [{
            ...item,
            lastRunAt: NOW - 3_600_000,
            lastResult: 0
        }], NOW + 10)
        expect(repeated.finishedRuns).toHaveLength(0)
        expect(store.scheduleRuns.list(id)).toHaveLength(0)

        const advanced = store.schedules.upsertWindows('ns', [{
            ...item,
            lastRunAt: NOW,
            lastResult: 1
        }], NOW + 20)
        expect(advanced.finishedRuns).toHaveLength(1)
        const failed = advanced.finishedRuns[0]!
        expect(failed).toMatchObject({
            scheduleId: id,
            trigger: 'schedule',
            status: 'failed',
            startedAt: NOW,
            finishedAt: NOW + 20,
            summary: null,
            error: '1',
            triggeredByRunId: null
        })

        // Repeating the same snapshot must not append another run.
        const sameAgain = store.schedules.upsertWindows('ns', [{
            ...item,
            lastRunAt: NOW,
            lastResult: 1
        }], NOW + 30)
        expect(sameAgain.finishedRuns).toHaveLength(0)
        expect(store.scheduleRuns.list(id)).toHaveLength(1)

        const success = store.schedules.upsertWindows('ns', [{
            ...item,
            lastRunAt: NOW + 40,
            lastResult: 0
        }], NOW + 50)
        expect(success.finishedRuns).toHaveLength(1)
        expect(success.finishedRuns[0]).toMatchObject({
            status: 'success',
            error: null
        })
        expect(store.scheduleRuns.list(id)).toHaveLength(2)
        store.close()
    })

    it('treats a running Windows task (0x41301) as pending, then records the finished result', () => {
        const store = createStore()
        const item = {
            externalId: '\\XrayProxy',
            title: 'XrayProxy',
            kind: 'daily' as const,
            atTime: '09:17',
            timezone: SHANGHAI,
            nextAt: NOW + 60_000
        }
        const first = store.schedules.upsertWindows('ns', [{
            ...item,
            lastRunAt: NOW - 60_000,
            lastResult: 0
        }], NOW)
        expect(first.finishedRuns).toHaveLength(0)
        const id = first.changedIds[0]!

        // The collector sampled the task mid-run. 0x41301 is a scheduler
        // state, not an exit code: this must not become a failed run.
        const running = store.schedules.upsertWindows('ns', [{
            ...item,
            lastRunAt: NOW,
            lastResult: 0x41301
        }], NOW + 10)
        expect(running.finishedRuns).toHaveLength(0)

        const stillRunning = store.schedules.upsertWindows('ns', [{
            ...item,
            lastRunAt: NOW,
            lastResult: 0x41301
        }], NOW + 20)
        expect(stillRunning.finishedRuns).toHaveLength(0)
        expect(store.scheduleRuns.list(id)).toHaveLength(0)

        // Finished under the same lastRunAt: the skipped sample resolves now.
        const done = store.schedules.upsertWindows('ns', [{
            ...item,
            lastRunAt: NOW,
            lastResult: 0
        }], NOW + 30)
        expect(done.finishedRuns).toHaveLength(1)
        expect(done.finishedRuns[0]).toMatchObject({
            status: 'success',
            startedAt: NOW,
            error: null
        })
        expect(store.scheduleRuns.list(id)).toHaveLength(1)
        store.close()
    })

    it('defaults notify/trigger fields and validates after-chain targets', () => {
        const store = createStore()
        const manual = store.schedules.createManual('ns', {
            title: '上游',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI,
            runMode: 'agent',
            prompt: '上游任务',
            targetSessionId: 'session-1'
        }, NOW)
        expect(manual.notifyMode).toBe('always')
        expect(manual.triggerType).toBe('time')
        expect(manual.afterScheduleId).toBeNull()

        const windows = store.schedules.upsertWindows('ns', [{
            externalId: '\\A',
            title: 'A',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI,
            nextAt: NOW + 1
        }], NOW)
        expect(store.schedules.get(windows.changedIds[0]!, 'ns')?.notifyMode).toBe('failure')
        expect(store.schedules.get(windows.changedIds[0]!, 'ns')?.triggerType).toBe('time')

        const downstream = store.schedules.createManual('ns', {
            title: '下游',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI,
            runMode: 'agent',
            prompt: '汇总 {{upstream.title}}',
            targetSessionId: 'session-1',
            notifyMode: 'silent',
            triggerType: 'after',
            afterScheduleId: manual.id
        }, NOW)
        expect(downstream.nextAt).toBeNull()
        expect(downstream.notifyMode).toBe('silent')
        expect(downstream.triggerType).toBe('after')
        expect(store.schedules.listAfter('ns', manual.id).map((row) => row.id)).toEqual([downstream.id])
        store.schedules.updateManual(downstream.id, 'ns', { ignored: true }, NOW + 1)
        expect(store.schedules.listAfter('ns', manual.id)).toHaveLength(0)
        store.schedules.updateManual(downstream.id, 'ns', { ignored: false }, NOW + 2)
        const dueIds = store.schedules.listDue(NOW + 365 * 86_400_000).map((row) => row.id)
        expect(dueIds).toContain(manual.id)
        expect(dueIds).not.toContain(downstream.id)

        expect(() => store.schedules.createManual('ns', {
            title: '缺上游',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI,
            triggerType: 'after'
        }, NOW)).toThrow('afterScheduleId')

        expect(() => store.schedules.createManual('ns', {
            title: '提醒下游',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI,
            triggerType: 'after',
            afterScheduleId: manual.id
        }, NOW)).toThrow('runMode=agent')

        expect(() => store.schedules.createManual('other', {
            title: '跨空间下游',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI,
            runMode: 'agent',
            prompt: '跨空间任务',
            targetSessionId: 'session-1',
            triggerType: 'after',
            afterScheduleId: manual.id
        }, NOW)).toThrow('existing schedule')

        // Chain A -> B -> C, then point A at C: the walk returns to A.
        const middle = store.schedules.createManual('ns', {
            title: '中间',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI,
            runMode: 'agent',
            prompt: '中间任务',
            targetSessionId: 'session-1',
            triggerType: 'after',
            afterScheduleId: downstream.id
        }, NOW)
        expect(() => store.schedules.updateManual(manual.id, 'ns', {
            triggerType: 'after',
            afterScheduleId: middle.id
        }, NOW)).toThrow('itself')
        expect(() => store.schedules.updateManual(downstream.id, 'ns', {
            triggerType: 'after',
            afterScheduleId: downstream.id
        }, NOW)).toThrow('itself')

        // Switching back to time clears the upstream link and restores next_at.
        const backToTime = store.schedules.updateManual(manual.id, 'ns', { triggerType: 'time' }, NOW + 10)
        expect(backToTime.outcome).toBe('updated')
        if (backToTime.outcome !== 'updated') throw new Error('unreachable')
        expect(backToTime.schedule.afterScheduleId).toBeNull()
        expect(backToTime.schedule.nextAt).not.toBeNull()
        store.close()
    })

    it('stores Windows task identity and preserves it when snapshots omit it', () => {
        const store = createStore()
        const base = {
            externalId: '\\DouyinMonitor',
            title: 'DouyinMonitor',
            kind: 'daily' as const,
            atTime: '09:17',
            timezone: SHANGHAI,
            nextAt: NOW + 60_000
        }
        const first = store.schedules.upsertWindows('ns', [{
            ...base,
            taskPath: '\\Hapi\\DouyinMonitor',
            taskName: 'DouyinMonitor'
        }], NOW)
        const id = first.changedIds[0]!
        expect(store.schedules.get(id, 'ns')).toMatchObject({
            taskPath: '\\Hapi\\DouyinMonitor',
            taskName: 'DouyinMonitor'
        })

        // Old collector clients omit the fields; the stored identity survives
        // and the snapshot is still treated as unchanged.
        const oldClient = store.schedules.upsertWindows('ns', [{ ...base }], NOW + 10)
        expect(oldClient.changedIds).toHaveLength(0)
        expect(store.schedules.get(id, 'ns')).toMatchObject({
            taskPath: '\\Hapi\\DouyinMonitor',
            taskName: 'DouyinMonitor'
        })

        const renamed = store.schedules.upsertWindows('ns', [{
            ...base,
            taskPath: '\\Hapi\\DouyinMonitor2',
            taskName: 'DouyinMonitor2'
        }], NOW + 20)
        expect(renamed.changedIds).toEqual([id])
        expect(store.schedules.get(id, 'ns')?.taskName).toBe('DouyinMonitor2')
        store.close()
    })

    it('stores collector followUp and clears it when a snapshot omits it', () => {
        const store = createStore()
        const base = {
            externalId: '\\DouyinMonitor',
            title: 'DouyinMonitor',
            kind: 'daily' as const,
            atTime: '09:17',
            timezone: SHANGHAI,
            nextAt: NOW + 60_000
        }
        const first = store.schedules.upsertWindows('ns', [{
            ...base,
            followUp: {
                reviewBatches: 2,
                reviewItems: 5,
                reviewLatestAt: NOW,
                fillPending: 1,
                fillLatestAt: null
            }
        }], NOW)
        const id = first.changedIds[0]!
        expect(store.schedules.get(id, 'ns')?.followUp).toEqual({
            reviewBatches: 2,
            reviewItems: 5,
            reviewLatestAt: NOW,
            fillPending: 1,
            fillLatestAt: null
        })

        // Same values, different key order: not a visible change.
        const reordered = store.schedules.upsertWindows('ns', [{
            ...base,
            followUp: {
                fillLatestAt: null,
                fillPending: 1,
                reviewLatestAt: NOW,
                reviewItems: 5,
                reviewBatches: 2
            }
        }], NOW + 10)
        expect(reordered.changedIds).toHaveLength(0)

        // The collector is authoritative: omitting followUp clears it.
        const cleared = store.schedules.upsertWindows('ns', [{ ...base }], NOW + 20)
        expect(cleared.changedIds).toEqual([id])
        expect(store.schedules.get(id, 'ns')?.followUp).toBeNull()

        // Manual rows never carry collector follow-up.
        const manual = store.schedules.createManual('ns', {
            title: '手填',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI
        }, NOW)
        expect(manual.followUp).toBeNull()
        store.schedules.updateManual(manual.id, 'ns', { title: '手填 2' }, NOW + 30)
        expect(store.schedules.get(manual.id, 'ns')?.followUp).toBeNull()
        store.close()
    })

    it('round-trips recentOutputs with canonical key order and whitelisted fields', () => {
        const store = createStore()
        const base = {
            externalId: '\\DouyinMonitor',
            title: 'DouyinMonitor',
            kind: 'daily' as const,
            atTime: '09:17',
            timezone: SHANGHAI,
            nextAt: NOW + 60_000
        }
        const first = store.schedules.upsertWindows('ns', [{
            ...base,
            followUp: {
                recentOutputs: [
                    { size: 10, modifiedAt: NOW + 2, name: 'b.txt' },
                    { name: 'a.txt', size: 5, modifiedAt: NOW + 1 }
                ],
                fillLatestAt: null,
                reviewBatches: 2,
                reviewItems: 3,
                fillPending: 1,
                reviewLatestAt: NOW
            }
        }], NOW)
        const id = first.changedIds[0]!
        expect(store.schedules.get(id, 'ns')?.followUp).toEqual({
            reviewBatches: 2,
            reviewItems: 3,
            reviewLatestAt: NOW,
            fillPending: 1,
            fillLatestAt: null,
            recentOutputs: [
                { name: 'b.txt', modifiedAt: NOW + 2, size: 10 },
                { name: 'a.txt', modifiedAt: NOW + 1, size: 5 }
            ]
        })

        const internalDb = (store as unknown as { db: Database }).db
        const raw = internalDb.prepare('SELECT follow_up AS value FROM schedules WHERE id = ?')
            .get(id) as { value: string }
        expect(raw.value).toBe(JSON.stringify({
            reviewBatches: 2,
            reviewItems: 3,
            reviewLatestAt: NOW,
            fillPending: 1,
            fillLatestAt: null,
            recentOutputs: [
                { name: 'b.txt', modifiedAt: NOW + 2, size: 10 },
                { name: 'a.txt', modifiedAt: NOW + 1, size: 5 }
            ]
        }))

        // Same values with scrambled key order: canonical serialization means
        // the snapshot is unchanged.
        const repeat = store.schedules.upsertWindows('ns', [{
            ...base,
            followUp: {
                reviewLatestAt: NOW,
                fillPending: 1,
                reviewItems: 3,
                recentOutputs: [
                    { name: 'b.txt', modifiedAt: NOW + 2, size: 10 },
                    { modifiedAt: NOW + 1, size: 5, name: 'a.txt' }
                ],
                reviewBatches: 2,
                fillLatestAt: null
            }
        }], NOW + 10)
        expect(repeat.changedIds).toHaveLength(0)

        // Legacy/hand-written JSON is parsed through the same whitelist.
        internalDb.prepare('UPDATE schedules SET follow_up = ? WHERE id = ?').run(JSON.stringify({
            reviewBatches: 2,
            recentOutputs: [
                { name: 'ok.txt', modifiedAt: 1, size: 1, extra: 'drop' },
                { name: 'broken.txt', modifiedAt: 1 },
                ...Array.from({ length: 6 }, (_value, index) => ({
                    name: `extra-${index}.txt`,
                    modifiedAt: 1,
                    size: 1
                }))
            ],
            unknown: 'drop'
        }), id)
        expect(store.schedules.get(id, 'ns')?.followUp).toEqual({
            reviewBatches: 2,
            recentOutputs: [
                { name: 'ok.txt', modifiedAt: 1, size: 1 },
                { name: 'extra-0.txt', modifiedAt: 1, size: 1 },
                { name: 'extra-1.txt', modifiedAt: 1, size: 1 },
                { name: 'extra-2.txt', modifiedAt: 1, size: 1 },
                { name: 'extra-3.txt', modifiedAt: 1, size: 1 }
            ]
        })
        store.close()
    })

    it('stores logon delay and preserves it when a snapshot omits it', () => {
        const store = createStore()
        const base = {
            externalId: '\\cc-connect',
            title: 'cc-connect',
            kind: 'logon' as const,
            timezone: SHANGHAI,
            nextAt: null
        }
        const first = store.schedules.upsertWindows('ns', [{
            ...base,
            logonDelayMs: 60_000
        }], NOW)
        const id = first.changedIds[0]!
        expect(store.schedules.get(id, 'ns')?.logonDelayMs).toBe(60_000)

        const oldClient = store.schedules.upsertWindows('ns', [{ ...base }], NOW + 10)
        expect(oldClient.changedIds).toHaveLength(0)
        expect(store.schedules.get(id, 'ns')?.logonDelayMs).toBe(60_000)

        const cleared = store.schedules.upsertWindows('ns', [{
            ...base,
            logonDelayMs: 0
        }], NOW + 20)
        expect(cleared.changedIds).toEqual([id])
        expect(store.schedules.get(id, 'ns')?.logonDelayMs).toBe(0)

        const manual = store.schedules.createManual('ns', {
            title: '手填',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI
        }, NOW)
        expect(manual.logonDelayMs).toBeNull()
        store.close()
    })

    it('parks ignored rows and keeps ignore metadata user-owned across snapshots', () => {
        const store = createStore()
        const base = {
            externalId: '\\DouyinMonitor',
            title: 'DouyinMonitor',
            kind: 'daily' as const,
            atTime: '09:17',
            timezone: SHANGHAI,
            nextAt: NOW + 60_000,
            taskPath: '\\Hapi\\DouyinMonitor',
            taskName: 'DouyinMonitor',
            runAllowed: true
        }
        const first = store.schedules.upsertWindows('ns', [base], NOW)
        const id = first.changedIds[0]!
        expect(store.schedules.get(id, 'ns')).toMatchObject({
            ignored: false,
            ignoredAt: null,
            runAllowed: true,
            notifyMode: 'failure'
        })

        const ignored = store.schedules.updateManual(id, 'ns', {
            ignored: true,
            notifyMode: 'silent'
        }, NOW + 10)
        expect(ignored.outcome).toBe('updated')
        if (ignored.outcome !== 'updated') throw new Error('unreachable')
        expect(ignored.schedule).toMatchObject({
            ignored: true,
            ignoredAt: NOW + 10,
            notifyMode: 'silent',
            runAllowed: true
        })
        expect(store.schedules.listDue(NOW + 60_000).map((row) => row.id)).not.toContain(id)

        // Snapshot must not revive the row or reset the user's notification tier.
        const second = store.schedules.upsertWindows('ns', [{
            ...base,
            nextAt: NOW + 120_000,
            runAllowed: false
        }], NOW + 20)
        expect(second.changedIds).toEqual([id])
        expect(store.schedules.get(id, 'ns')).toMatchObject({
            ignored: true,
            ignoredAt: NOW + 10,
            notifyMode: 'silent',
            runAllowed: false
        })

        // Old collector snapshot without runAllowed keeps the last known value.
        store.schedules.upsertWindows('ns', [{
            ...base,
            nextAt: NOW + 180_000,
            runAllowed: undefined
        }], NOW + 30)
        expect(store.schedules.get(id, 'ns')?.runAllowed).toBe(false)

        // Unignore clears the timestamp but keeps the row.
        const unignored = store.schedules.updateManual(id, 'ns', { ignored: false }, NOW + 40)
        expect(unignored.outcome).toBe('updated')
        if (unignored.outcome !== 'updated') throw new Error('unreachable')
        expect(unignored.schedule).toMatchObject({ ignored: false, ignoredAt: null })

        expect(store.schedules.updateManual(id, 'ns', { title: 'x' }).outcome).toBe('read-only')
        expect(store.schedules.updateManual(id, 'ns', { atTime: '10:00' }).outcome).toBe('read-only')
        store.close()
    })

    it('parks manual rows and restores soft-deleted manual rows', () => {
        const store = createStore()
        const schedule = store.schedules.createManual('ns', {
            title: '吃药',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI
        }, NOW)

        const parked = store.schedules.updateManual(schedule.id, 'ns', { ignored: true }, NOW + 1)
        expect(parked.outcome).toBe('updated')
        if (parked.outcome !== 'updated') throw new Error('unreachable')
        expect(parked.schedule.ignored).toBe(true)
        expect(parked.schedule.ignoredAt).toBe(NOW + 1)

        expect(store.schedules.listDue(NOW + 86_400_000).map((row) => row.id))
            .not.toContain(schedule.id)

        expect(store.schedules.deleteManual(schedule.id, 'ns', NOW + 2).outcome).toBe('deleted')
        expect(store.schedules.list('ns')).toHaveLength(0)

        const restored = store.schedules.restoreManual(schedule.id, 'ns', NOW + 3)
        expect(restored.outcome).toBe('restored')
        if (restored.outcome !== 'restored') throw new Error('unreachable')
        expect(restored.schedule.removedAt).toBeNull()
        expect(restored.schedule.ignored).toBe(true)
        expect(store.schedules.list('ns')).toHaveLength(1)

        expect(store.schedules.restoreManual(schedule.id, 'ns', NOW + 4)).toEqual({
            outcome: 'not-deleted'
        })
        expect(store.schedules.restoreManual('missing', 'ns')).toEqual({ outcome: 'not-found' })

        const windows = store.schedules.upsertWindows('ns', [{
            externalId: '\\A',
            title: 'A',
            kind: 'daily',
            atTime: '09:00',
            timezone: SHANGHAI,
            nextAt: NOW + 1
        }], NOW)
        expect(store.schedules.restoreManual(windows.changedIds[0]!, 'ns')).toEqual({
            outcome: 'read-only'
        })
        store.close()
    })
})
