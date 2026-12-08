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

    it('keeps the openui section out when rich blocks are switched off', () => {
        expect(withRichBlockInstruction('base', { HAPI_RICH_BLOCKS: '0' })).toBe('base');
    });
});
