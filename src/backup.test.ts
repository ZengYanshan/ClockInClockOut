import { describe, expect, it } from 'vitest';
import { parseBackup, mergeBackup } from './backup';
import { defaultShifts, type Data } from './domain';

const data: Data = { version: 1, shifts: defaultShifts, punches: [{ id: 'one', date: '2026-11-29', time: '23:59:59', source: 'click' }] };

describe('JSON 备份', () => {
    it('完整往返并保留空时段', () => {
        expect(parseBackup(JSON.stringify(data))).toEqual(data);
        expect(parseBackup(JSON.stringify({ ...data, shifts: [] })).shifts).toEqual([]);
    });
    it('拒绝无效日期、来源、重复记录和不支持的版本', () => {
        for (const value of [
            { ...data, version: 2 },
            { ...data, punches: [null] },
            { ...data, punches: [{ ...data.punches[0], date: '2026-02-30' }] },
            { ...data, punches: [{ ...data.punches[0], source: 'other' }] },
            { ...data, punches: [...data.punches, ...data.punches] },
            { ...data, shifts: [{ ...defaultShifts[0], inStart: null }] },
        ]) { expect(() => parseBackup(JSON.stringify(value))).toThrow(); }
    });
    it('合并按日期时间去重，ID 冲突重新生成，保留当前设置', () => {
        const incoming: Data = { ...data, shifts: [], punches: [...data.punches, { ...data.punches[0], time: '00:00:01' }] };
        const result = mergeBackup(data, incoming);
        expect(result.punches).toHaveLength(2);
        expect(result.punches[1].id).not.toBe('one');
        expect(result.shifts).toEqual(defaultShifts);
        expect(data.punches).toHaveLength(1);
    });
});
