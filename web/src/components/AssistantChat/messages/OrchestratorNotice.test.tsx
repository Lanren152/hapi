import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it } from 'vitest'
import { I18nProvider } from '@/lib/i18n-context'
import { OrchestratorNotice } from './OrchestratorNotice'

afterEach(cleanup)

function contentOf(toggle: HTMLElement): HTMLElement {
    return document.getElementById(toggle.getAttribute('aria-controls')!)!
}

function renderNotice(text: string) {
    return render(
        <I18nProvider>
            <OrchestratorNotice text={text} label="Sub-session notice" />
        </I18nProvider>,
    )
}

describe('OrchestratorNotice', () => {
    it('collapses completion summaries and expands the original text on demand', () => {
        const summary = 'P0: none. Two suggestions.'
        renderNotice(`[子会话完成] 「Review」(child-1) 完成了一轮工作。\n摘要：${summary}\n用 inspect_peer / ping_peer 继续调度。`)

        const toggle = screen.getByRole('button', { name: /Sub-session completed · Review/ })
        const content = contentOf(toggle)
        expect(toggle).toHaveAttribute('aria-expanded', 'false')
        expect(content).not.toBeVisible()

        fireEvent.click(toggle)
        expect(toggle).toHaveAttribute('aria-expanded', 'true')
        expect(content).toBeVisible()
        expect(content).toHaveTextContent(summary)
        expect(content).toHaveTextContent('用 inspect_peer / ping_peer 继续调度。')
    })

    it('keeps waiting-for-approval notices expanded', () => {
        renderNotice('[子会话等待授权] 「Review」(child-1) 正在等你决定：Bash。\nrequestId：req-1。')

        expect(screen.getByRole('button')).toHaveAttribute('aria-expanded', 'true')
        expect(screen.getByText(/正在等你决定：Bash/)).toBeVisible()
    })

    it('collapses ended notices without a summary', () => {
        renderNotice('[子会话结束] 「Review」(child-1) 已退出（用户结束）。\n用 list_peers / inspect_peer 确认状态后继续调度。')

        const toggle = screen.getByRole('button', { name: /Sub-session ended · Review/ })
        expect(toggle).toHaveAttribute('aria-expanded', 'false')
        fireEvent.click(toggle)
        expect(contentOf(toggle)).toHaveTextContent('已退出（用户结束）')
    })

    it('falls back to an expanded notice for unknown formats', () => {
        renderNotice('未知通知\n第二行')

        const toggle = screen.getByRole('button')
        expect(toggle).toHaveAttribute('aria-expanded', 'true')
        expect(contentOf(toggle)).toHaveTextContent('未知通知')
    })
})
