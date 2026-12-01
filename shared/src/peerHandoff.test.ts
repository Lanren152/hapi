import { describe, expect, it } from 'vitest'
import {
    PEER_HANDOFF_INLINE_LIMIT,
    buildPeerHandoffMessage,
    shouldUsePeerHandoff
} from './peerHandoff'

describe('peer handoff', () => {
    it('builds a short path and summary message', () => {
        expect(buildPeerHandoffMessage({
            path: 'D:/rain/龙虾/_share/peer-handoffs/a.md',
            summary: '供需公式已修正，等复核 3 个数字。'
        })).toBe(
            '交接文档：D:/rain/龙虾/_share/peer-handoffs/a.md\n'
            + '摘要：供需公式已修正，等复核 3 个数字。\n'
            + '先看摘要，需要细节再读全文。'
        )
    })

    it('switches to a document above the inline limit', () => {
        expect(shouldUsePeerHandoff('字'.repeat(PEER_HANDOFF_INLINE_LIMIT))).toBe(false)
        expect(shouldUsePeerHandoff('字'.repeat(PEER_HANDOFF_INLINE_LIMIT + 1))).toBe(true)
    })
})
