import { afterEach, describe, expect, it, vi } from 'vitest';
import type { ApiSessionClient } from '@/api/apiSession';
import { buildHapiMcpBridge } from '@/codex/utils/buildHapiMcpBridge';
import { AGY_LEAD_HAPI_MCP_TOOLS, AGY_SAFE_HAPI_MCP_TOOLS, getAgySystemPromptAppend } from './systemPrompt';

function makeRealSessionClient(sessionId = 'agy-session-1'): ApiSessionClient {
    return {
        sessionId,
        isPending: () => false,
        materialize: vi.fn(async () => true),
        getMetadata: () => ({}),
        refreshMetadata: vi.fn(async () => true),
        flushMetadata: vi.fn(async () => true),
        updateMetadata: vi.fn(),
        rpcHandlerManager: { registerHandler: vi.fn() }
    } as unknown as ApiSessionClient;
}

describe('getAgySystemPromptAppend & server-side AGY HAPI MCP bridge boundary', () => {
    const cleanups: Array<() => void> = [];

    afterEach(() => {
        for (const stop of cleanups.splice(0)) {
            stop();
        }
    });

    it('restricts system prompt instructions to exposed safe tools and preserves /sessions/<id> non-FS guard', () => {
        const prompt = getAgySystemPromptAppend(AGY_SAFE_HAPI_MCP_TOOLS, {});
        expect(prompt).toContain('"change_title"');
        expect(prompt).toContain('skill_lookup');
        expect(prompt).toContain('hapi job run');
        expect(prompt).toContain('hapi-block/v1');
        expect(prompt).toContain('/sessions/<id> is a HAPI hub path');
        expect(prompt).toContain('Peer session MCP tools are not exposed in this Antigravity session');
        expect(prompt).not.toContain('Call "inspect_peer"');
        expect(prompt).not.toContain('call "ping_peer"');
        expect(prompt).not.toContain('call "list_peers"');
        expect(prompt).not.toContain('call "spawn_peer"');
        expect(prompt).not.toContain('mcp_hapi_display_image');
        expect(getAgySystemPromptAppend(['change_title'], {})).not.toContain('hapi job run');
    });

    it('includes peer citation and agy media prompts when lead tools are enabled', () => {
        const prompt = getAgySystemPromptAppend(AGY_LEAD_HAPI_MCP_TOOLS, {});
        expect(prompt).toContain('Call "inspect_peer"');
        expect(prompt).toContain('hapi job run');
        expect(prompt).toContain('mcp_hapi_display_image');
        expect(prompt).toContain('mcp_hapi_display_video');
        expect(prompt).toContain('mcp_hapi_display_media');
        expect(prompt).toContain('Images larger than 25 MiB or audio/video larger than 64 MiB cannot be displayed inline');
        expect(prompt).toContain('hapi-block/v1');
    });

    it('omits rich block instruction and render_block tool when HAPI_RICH_BLOCKS=0', async () => {
        expect(getAgySystemPromptAppend(AGY_SAFE_HAPI_MCP_TOOLS, { HAPI_RICH_BLOCKS: '0' })).not.toContain('hapi-block/v1');

        const prev = process.env.HAPI_RICH_BLOCKS;
        process.env.HAPI_RICH_BLOCKS = '0';
        try {
            const bridge = await buildHapiMcpBridge(makeRealSessionClient('agy-rich-off'), {
                workingDirectory: process.cwd(),
                skillLookup: { workingDirectory: process.cwd(), flavor: 'agy' },
                enabledTools: AGY_SAFE_HAPI_MCP_TOOLS
            });
            cleanups.push(bridge.server.stop);

            const toolsArgIdx = bridge.mcpServers.hapi.args.indexOf('--tools');
            expect(toolsArgIdx).toBeGreaterThanOrEqual(0);
            expect(bridge.mcpServers.hapi.args[toolsArgIdx + 1]).toBe('change_title,session_job,skill_lookup');
            expect(bridge.mcpServers.hapi.tools).not.toHaveProperty('render_block');
        } finally {
            if (prev === undefined) delete process.env.HAPI_RICH_BLOCKS;
            else process.env.HAPI_RICH_BLOCKS = prev;
        }
    });

    it('exposes only AGY_SAFE_HAPI_MCP_TOOLS on the real HTTP/stdio HAPI MCP bridge', async () => {
        const bridge = await buildHapiMcpBridge(makeRealSessionClient(), {
            workingDirectory: process.cwd(),
            skillLookup: { workingDirectory: process.cwd(), flavor: 'agy' },
            enabledTools: AGY_SAFE_HAPI_MCP_TOOLS
        });
        cleanups.push(bridge.server.stop);

        const toolsArgIdx = bridge.mcpServers.hapi.args.indexOf('--tools');
        expect(toolsArgIdx).toBeGreaterThanOrEqual(0);
        expect(bridge.mcpServers.hapi.args[toolsArgIdx + 1]).toBe('change_title,render_block,render_ui,session_job,skill_lookup');
        expect(Object.keys(bridge.mcpServers.hapi.tools ?? {}).sort()).toEqual([
            'change_title',
            'render_block',
            'session_job',
            'skill_lookup'
        ]);
    });

    it('exposes display_* as prompt-gated and render_block as auto-approved for AGY_LEAD_HAPI_MCP_TOOLS', async () => {
        const bridge = await buildHapiMcpBridge(makeRealSessionClient('agy-lead-1'), {
            workingDirectory: process.cwd(),
            skillLookup: { workingDirectory: process.cwd(), flavor: 'agy' },
            enabledTools: AGY_LEAD_HAPI_MCP_TOOLS
        });
        cleanups.push(bridge.server.stop);

        const toolsArgIdx = bridge.mcpServers.hapi.args.indexOf('--tools');
        expect(toolsArgIdx).toBeGreaterThanOrEqual(0);
        expect(bridge.mcpServers.hapi.args[toolsArgIdx + 1].split(',')).toEqual(
            expect.arrayContaining(['display_image', 'display_video', 'display_media', 'render_block'])
        );
        expect(bridge.mcpServers.hapi.tools?.display_image).toEqual({ approval_mode: 'prompt' });
        expect(bridge.mcpServers.hapi.tools?.display_video).toEqual({ approval_mode: 'prompt' });
        expect(bridge.mcpServers.hapi.tools?.display_media).toEqual({ approval_mode: 'prompt' });
        expect(bridge.mcpServers.hapi.tools?.render_block).toEqual({ approval_mode: 'approve' });
    });
});
