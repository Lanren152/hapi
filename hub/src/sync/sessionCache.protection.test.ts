import { describe, expect, it } from 'bun:test'
import type { SyncEvent } from '@hapi/protocol/types'
import { Store } from '../store'
import type { EventPublisher } from './eventPublisher'
import { SessionCache } from './sessionCache'

function createPublisher(events: SyncEvent[]): EventPublisher {
    return {
        emit: (event: SyncEvent) => {
            events.push(event)
        }
    } as unknown as EventPublisher
}

describe('session protection', () => {
    it('stores the marker and refuses deletion until it is cleared', async () => {
        const store = new Store(':memory:')
        const cache = new SessionCache(store, createPublisher([]))
        const session = cache.getOrCreateSession(
            'protected-session',
            { path: '/tmp/project', host: 'localhost', flavor: 'claude' },
            null,
            'default'
        )

        cache.setSessionProtected(session.id, true)
        expect(cache.getSession(session.id)?.metadata?.protectedAt).toBeNumber()
        await expect(cache.deleteSession(session.id)).rejects.toThrow(/protected/)

        cache.setSessionProtected(session.id, false)
        expect(cache.getSession(session.id)?.metadata?.protectedAt).toBeUndefined()
    })
})
