import { useEffect, useMemo, useRef, useState } from 'react'
import { useTranslation } from '@/lib/use-translation'

/**
 * Screen-reader announcements for agent run start/finish (a11y).
 *
 * Chat sessions are silent for screen-reader users between sending a message
 * and the reply finishing: nothing in the thread is wired to a live region.
 * This hook turns the `thinking` flag into a short localized string that the
 * caller renders inside an aria-live region. It deliberately announces
 * boundaries only (started / finished) and never the streaming text itself.
 */
export function useRunAnnouncement(
    thinking: boolean | undefined,
    flavor: string | null | undefined
): string {
    const { t } = useTranslation()
    const [announcement, setAnnouncement] = useState('')
    const agentName = useMemo(() => {
        const trimmed = flavor?.trim() ?? ''
        return trimmed ? trimmed.charAt(0).toUpperCase() + trimmed.slice(1) : t('a11y.agentGeneric')
    }, [flavor, t])
    const prevThinkingRef = useRef(thinking)

    useEffect(() => {
        const wasThinking = prevThinkingRef.current
        if (!wasThinking && thinking) {
            setAnnouncement(t('a11y.agentStarted', { agent: agentName }))
        } else if (wasThinking && !thinking) {
            setAnnouncement(t('a11y.agentFinished', { agent: agentName }))
        }
        prevThinkingRef.current = thinking
    }, [thinking, agentName, t])

    return announcement
}
