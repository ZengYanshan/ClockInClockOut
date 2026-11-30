import { validateShifts, type Data, type Punch, type Shift } from './domain';

export const maxBackupBytes = 4 * 1024 * 1024;
const timePattern = /^([01]\d|2[0-3]):[0-5]\d:[0-5]\d$/;
const text = (value: unknown): value is string => typeof value === 'string' && value.length > 0 && value.length <= 200;

export function parseBackup(raw: string): Data {
    if (new TextEncoder().encode(raw).length > maxBackupBytes) { throw new Error('备份文件不能超过 4 MB'); }
    const value = JSON.parse(raw.replace(/^\uFEFF/, ''));
    if (!value || value.version !== 1 || !Array.isArray(value.punches) || !Array.isArray(value.shifts)) {
        throw new Error('不支持的备份格式或版本');
    }
    const ids = new Set<string>();
    const dates = new Set<string>();
    const punches: Punch[] = value.punches.map((p: Punch) => {
        if (!p || !text(p.id) || typeof p.date !== 'string' || !/^\d{4}-\d{2}-\d{2}$/.test(p.date)
            || !Number.isFinite(Date.parse(`${p.date}T00:00:00Z`)) || new Date(`${p.date}T00:00:00Z`).toISOString().slice(0, 10) !== p.date
            || typeof p.time !== 'string' || !timePattern.test(p.time) || !['click', 'manual'].includes(p.source)
            || ids.has(p.id) || dates.has(`${p.date} ${p.time}`)) { throw new Error('打卡记录无效或存在重复记录'); }
        ids.add(p.id);
        dates.add(`${p.date} ${p.time}`);
        return { id: p.id, date: p.date, time: p.time, source: p.source };
    });
    ids.clear();
    const shifts: Shift[] = value.shifts.map((s: Shift) => {
        if (!s || !text(s.id) || !text(s.name) || !s.name.trim() || s.name.length > 30 || ids.has(s.id)
            || [s.inStart, s.inEnd, s.outStart, s.outEnd].some(t => typeof t !== 'string' || !timePattern.test(t))) {
            throw new Error('时段设置无效或存在重复时段');
        }
        ids.add(s.id);
        return { id: s.id, name: s.name, inStart: s.inStart, inEnd: s.inEnd, outStart: s.outStart, outEnd: s.outEnd };
    });
    const issue = validateShifts(shifts);
    if (issue) { throw new Error(issue); }
    return { version: 1, punches, shifts };
}

export function mergeBackup(current: Data, incoming: Data): Data {
    const dates = new Set(current.punches.map(p => `${p.date} ${p.time}`));
    const ids = new Set(current.punches.map(p => p.id));
    const punches = [...current.punches];
    for (const p of incoming.punches) {
        if (dates.has(`${p.date} ${p.time}`)) { continue; }
        const record = { ...p, id: ids.has(p.id) ? crypto.randomUUID() : p.id };
        punches.push(record);
        dates.add(`${p.date} ${p.time}`);
        ids.add(record.id);
    }
    return { ...current, punches };
}
