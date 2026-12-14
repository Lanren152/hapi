import { describe, expect, it } from 'vitest';
import { withRichBlockInstruction } from './richBlockInstruction';

describe('rich block instruction', () => {
    it('teaches both the legacy hapi-block contract and the openui fence', () => {
        const prompt = withRichBlockInstruction('base');
        expect(prompt.startsWith('base')).toBe(true);
        expect(prompt).toContain('hapi-block/v1');
        expect(prompt).toContain('```openui');
        expect(prompt).toContain('root = Panel(');
        expect(prompt).toContain('Compare(objects');
    });

    it('sends structured relations to openui and keeps hapi-block for what openui cannot express', () => {
        const prompt = withRichBlockInstruction('base');
        expect(prompt).toContain('everything else with structure belongs in openui');
        expect(prompt).toContain('a decision the turn needs: choice or confirm');
        // The old policy made hapi-block the default for any numeric answer;
        // that now belongs to openui and must not come back.
        expect(prompt).not.toContain('If the reply contains numeric data and no block uses it');
        expect(prompt).not.toContain('3 or more related figures: metrics');
        // A reply that pastes bare JSON is rendered as text, so the fence rule
        // must stay explicit for the message path (the tool path is the only
        // one that takes the raw object).
        expect(prompt).toContain('shown to the user as plain text, never as a card');
    });

    it('routes bare URLs and files to link/file cards', () => {
        const prompt = withRichBlockInstruction('base');
        expect(prompt).toContain('A bare URL in prose is a missed card');
        expect(prompt).toContain('link: {"v":1,"type":"link"');
        expect(prompt).toContain('file: {"v":1,"type":"file"');
        expect(prompt).toContain('local file -> send_file');
        expect(prompt).toContain('Never leave a bare URL or absolute path as the only content when a card can carry it.');
    });

    it('describes full-fidelity HTML artifacts', () => {
        const prompt = withRichBlockInstruction('base');
        expect(prompt).toContain('HTML artifacts render as a full WebView page');
        expect(prompt).toContain('relative local assets are not available on the phone');
    });

    it('keeps artifact cards text-only', () => {
        const prompt = withRichBlockInstruction('base');
        expect(prompt).toContain('artifact is ONLY for markdown/text/html reports');
        expect(prompt).toContain('Never use artifact for images, video, audio, PDF, APK or archives');
        expect(prompt).toContain('a produced markdown/text/html report: artifact');
    });

    it('keeps the openui section out when rich blocks are switched off', () => {
        expect(withRichBlockInstruction('base', { HAPI_RICH_BLOCKS: '0' })).toBe('base');
    });
});
