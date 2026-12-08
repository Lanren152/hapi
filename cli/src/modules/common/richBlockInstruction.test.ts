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

    it('keeps the openui section out when rich blocks are switched off', () => {
        expect(withRichBlockInstruction('base', { HAPI_RICH_BLOCKS: '0' })).toBe('base');
    });
});
