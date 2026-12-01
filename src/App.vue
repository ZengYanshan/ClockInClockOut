<script setup lang="ts">
import { computed, nextTick, onUnmounted, ref, watch } from 'vue';
import { Download, Upload, ArrowLeft, ArrowUpRight, CalendarDays, Check, ChevronLeft, ChevronRight, Clock3, Fingerprint, Plus, Settings2, ShieldCheck, Trash2, Pencil, X } from 'lucide-vue-next';
import { classification, todayShiftStatuses, defaultShifts, punchDate, dayStats, duration, localDate, localTime, validateShifts, weekDates, weekTotal, type Data, type Punch, type Shift } from './domain';

import PixelIcon from './PixelIcon.vue';

import { parseBackup, mergeBackup, maxBackupBytes } from './backup';
import { createNavigation } from './navigation';

declare global {
    interface Window {
        BackupBridge?: { exportJson: (content: string, name: string) => void; importJson: () => void; };
    }
}

const key = 'shike-data-v1';
const data = ref<Data>({ version: 1, punches: [], shifts: defaultShifts.map(shift => ({ ...shift })) });
const error = ref('');
try {
    const saved = localStorage.getItem(key);
    if (saved) {
        const parsed = JSON.parse(saved);
        if (parsed.version !== 1 || !Array.isArray(parsed.punches) || !Array.isArray(parsed.shifts) || validateShifts(parsed.shifts) || parsed.punches.some((p: Punch) => !p.id || !/^\d{4}-\d{2}-\d{2}$/.test(p.date) || !/^([01]\d|2[0-3]):[0-5]\d:[0-5]\d$/.test(p.time))) { throw new Error(); }
        data.value = { ...parsed, shifts: parsed.shifts };
    }
} catch { error.value = '无法读取本机数据，请检查浏览器存储；原数据未被覆盖。'; }
const { page, modal, navigate, openModal, closeModal, dispose } = createNavigation();
onUnmounted(dispose);
const modalPanel = ref<HTMLElement | null>(null);
let modalTrigger: HTMLElement | null = null;
watch(modal, async (value) => {
    if (value) {
        modalTrigger = document.activeElement instanceof HTMLElement ? document.activeElement : null;
        await nextTick();
        modalPanel.value?.focus();
    } else {
        await nextTick();
        modalTrigger?.focus();
    }
});
function trapModalFocus(event: KeyboardEvent) {
    if (event.key !== 'Tab') { return; }
    const controls = modalPanel.value?.querySelectorAll<HTMLElement>('button, input, [tabindex="0"]');
    if (!controls?.length) { event.preventDefault(); return; }
    const first = controls[0];
    const last = controls[controls.length - 1];
    if (event.shiftKey && (document.activeElement === first || document.activeElement === modalPanel.value)) {
        event.preventDefault();
        last.focus();
    } else if (!event.shiftKey && (document.activeElement === last || document.activeElement === modalPanel.value)) {
        event.preventDefault();
        first.focus();
    }
}

const now = ref(new Date());
function refreshNow() {
    now.value = new Date();
}
const timer = window.setInterval(refreshNow, 1000);
window.addEventListener('focus', refreshNow);
document.addEventListener('visibilitychange', refreshNow);
onUnmounted(() => {
    window.clearInterval(timer);
    window.removeEventListener('focus', refreshNow);
    document.removeEventListener('visibilitychange', refreshNow);
});
const today = computed(() => localDate(now.value));
const selectedWeek = ref(localDate(new Date()));
const dates = computed(() => weekDates(selectedWeek.value));
const total = computed(() => weekTotal(data.value.punches, data.value.shifts, today.value));
const shownTotal = computed(() => weekTotal(data.value.punches, data.value.shifts, selectedWeek.value));
const weekDays = computed(() => dates.value.map((date, index) => ({
    date,
    weekday: ['一', '二', '三', '四', '五', '六', '日'][index],
    number: Number(date.slice(-2)),
    total: dayStats(data.value.punches.filter(p => punchDate(p, data.value.shifts) === date), data.value.shifts).total,
})));
const todayStatuses = computed(() => todayShiftStatuses(data.value.punches, data.value.shifts, now.value));
const days = computed(() => [selectedWeek.value].map(date => {
    const punches = data.value.punches.filter(p => punchDate(p, data.value.shifts) === date).sort((a, b) => b.date.localeCompare(a.date) || b.time.localeCompare(a.time));
    return { date, punches, ...dayStats(punches, data.value.shifts) };
}));
const notification = ref('');
let notificationTimer = 0;
function notify(message: string) {
    notification.value = message;
    window.clearTimeout(notificationTimer);
    notificationTimer = window.setTimeout(() => { notification.value = ''; }, 1000);
}
onUnmounted(() => { window.clearTimeout(notificationTimer); });
function persist(next: Data): boolean {
    try {
        localStorage.setItem(key, JSON.stringify(next));
        data.value = next;
        error.value = '';
        return true;
    } catch { error.value = '保存失败：请检查浏览器存储权限或剩余空间。'; return false; }
}
const importInput = ref<HTMLInputElement | null>(null);
const incomingBackup = ref<Data | null>(null);
function exportBackup() {
    try {
        const content = JSON.stringify({ ...data.value, exportedAt: new Date().toISOString() }, null, 4);
        const name = `打卡备份-${localDate(new Date())}.json`;
        if (window.BackupBridge) { window.BackupBridge.exportJson(content, name); return; }
        const url = URL.createObjectURL(new Blob([content], { type: 'application/json;charset=utf-8' }));
        const link = document.createElement('a');
        link.href = url;
        link.download = name;
        document.body.appendChild(link);
        link.click();
        link.remove();
        window.setTimeout(() => URL.revokeObjectURL(url), 30000);
        notify('已生成 JSON 备份');
    } catch { error.value = '导出失败，请重试'; }
}
function importBackup() {
    if (window.BackupBridge) { window.BackupBridge.importJson(); }
    else { importInput.value?.click(); }
}
function previewBackup(content: string) {
    try {
        incomingBackup.value = parseBackup(content);
        error.value = '';
        openModal('import');
    } catch (issue) { error.value = `导入失败：${issue instanceof Error ? issue.message : '无法读取备份'}`; }
}
async function readBackup(event: Event) {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    input.value = '';
    if (!file) { return; }
    if (file.size > maxBackupBytes) { error.value = '备份文件不能超过 4 MB'; return; }
    try { previewBackup(await file.text()); }
    catch { error.value = '无法读取备份文件'; }
}
function confirmImport(replace: boolean) {
    if (!incomingBackup.value) { return; }
    if (replace && !window.confirm('完整恢复会替换全部记录和时段设置。请确认已备份当前数据，是否继续？')) { return; }
    const next = replace ? incomingBackup.value : mergeBackup(data.value, incomingBackup.value);
    if (persist(next)) {
        incomingBackup.value = null;
        selectedWeek.value = today.value;
        closeModal();
        notify('导入成功');
    }
}
function nativeBackupResult(event: Event) {
    const result = (event as CustomEvent<{ content?: string; error?: string; saved?: boolean }>).detail;
    if (result.error) { error.value = result.error; }
    else if (typeof result.content === 'string') { previewBackup(result.content); }
    else if (result.saved) { notify('备份已保存'); }
}
window.addEventListener('backup-result', nativeBackupResult);
onUnmounted(() => window.removeEventListener('backup-result', nativeBackupResult));
function punch() {
    const date = new Date();
    const record: Punch = { id: crypto.randomUUID(), date: localDate(date), time: localTime(date), source: 'click' };
    if (data.value.punches.some(p => p.date === record.date && p.time === record.time)) { notify('已签到，谢谢！'); return; }
    if (persist({ ...data.value, punches: [...data.value.punches, record] })) { notify(`打卡成功`); }
}
let punchTimer: ReturnType<typeof setTimeout> | undefined;
function startLongPress(event: PointerEvent): void {
    if (!event.isPrimary || event.button !== 0) {
        return;
    }
    cancelLongPress();
    punchTimer = setTimeout(() => {
        punchTimer = undefined;
        punch();
    }, 500);
}
function cancelLongPress(): void {
    clearTimeout(punchTimer);
    punchTimer = undefined;
}
onUnmounted(cancelLongPress);
function moveWeek(offset: number) {
    const date = new Date(`${selectedWeek.value}T12:00:00`);
    date.setDate(date.getDate() + offset * 7);
    selectedWeek.value = localDate(date);
}
function pretty(date: string, weekday = false) {
    return new Date(`${date}T12:00:00`).toLocaleDateString('zh-CN', { month: 'long', day: 'numeric', ...(weekday ? { weekday: 'long' as const } : {}) }).replace(/日\s*星期/, '日 星期');
}
const formError = ref('');
const shiftForm = ref<Shift>({ id: '', name: '', inStart: '', inEnd: '', outStart: '', outEnd: '' });
const punchForm = ref<Punch>({ id: '', date: '', time: '', source: 'manual' });
const deleting = ref<{ kind: 'shift' | 'punch'; id: string; label: string } | null>(null);
function editShift(shift?: Shift) {
    shiftForm.value = shift ? { ...shift } : { id: crypto.randomUUID(), name: '', inStart: '08:50:00', inEnd: '09:10:00', outStart: '17:50:00', outEnd: '18:10:00' };
    formError.value = '';
    openModal('shift');
}
function editPunch(record?: Punch) {
    punchForm.value = record ? { ...record } : { id: crypto.randomUUID(), date: page.value === 'records' ? selectedWeek.value : today.value, time: localTime(new Date()), source: 'manual' };
    formError.value = '';
    openModal('punch');
}
function saveShift() {
    const shifts = [...data.value.shifts.filter(s => s.id !== shiftForm.value.id), { ...shiftForm.value, name: shiftForm.value.name.trim() }];
    formError.value = validateShifts(shifts);
    if (formError.value) { return; }
    if (persist({ ...data.value, shifts })) { closeModal(); notify('时段已保存，历史打卡时长已重新计算'); }
}
function savePunch() {
    const p = { ...punchForm.value, source: 'manual' as const };
    if (!p.date || !/^([01]\d|2[0-3]):[0-5]\d:[0-5]\d$/.test(p.time)) { formError.value = '请填写日期和完整的时、分、秒'; return; }
    const current = new Date();
    if (p.date > localDate(current) || (p.date === localDate(current) && p.time > localTime(current))) { formError.value = '不能保存未来的打卡时间'; return; }
    if (data.value.punches.some(item => item.id !== p.id && item.date === p.date && item.time === p.time)) { formError.value = '该日期的这一秒已有打卡记录'; return; }
    if (persist({ ...data.value, punches: [...data.value.punches.filter(item => item.id !== p.id), p] })) { selectedWeek.value = punchDate(p, data.value.shifts); closeModal(); notify('记录已保存'); }
}
function askDelete(kind: 'shift' | 'punch', id: string, label: string) {
    deleting.value = { kind, id, label };
    openModal('delete');
}
function confirmDelete() {
    const target = deleting.value!;
    const next = target.kind === 'shift' ? { ...data.value, shifts: data.value.shifts.filter(s => s.id !== target.id) } : { ...data.value, punches: data.value.punches.filter(p => p.id !== target.id) };
    if (persist(next)) { closeModal(); notify('已删除，打卡时长已重新计算'); }
}
</script>

<template>
    <div class="app-shell home-shell">
        <main>
            <div v-if="error" class="error-banner" role="alert">{{ error }}</div>
            <section class="home page">
                <div class="machine-head">
                    <div class="screen-bezel">
                        <div class="machine-screen" :class="{ 'content-screen': page !== 'home' }">
                            <div v-if="page === 'home'" class="screen-home" :inert="!!modal">
                                <div class="machine-date">{{ today.replaceAll('-', '.') }} <span>{{
                                    now.toLocaleDateString('zh-CN', { weekday: 'long' }) }}</span></div>
                                <time class="machine-clock">{{ localTime(now) }}</time>
                                <div class="machine-week-total"><span>本周<br />累计</span><strong>{{ duration(total)
                                        }}</strong></div>
                                <section class="machine-today" aria-label="今日各时段打卡情况">
                                    <div class="machine-status-heading"><span>今日打卡</span><span>签到</span><span>签退</span>
                                    </div>
                                    <div class="machine-status-list">
                                        <div v-for="status in todayStatuses" :key="status.shift.id"
                                            class="machine-status-row">
                                            <span class="machine-status-name">{{ status.shift.name }}</span>
                                            <span
                                                :class="{ 'status-punched': /^\d{2}:\d{2}:\d{2}$/.test(status.incoming), 'status-active': status.incomingActive, 'status-pending': status.incoming === '未开始', 'status-missing': status.incoming === '未打卡' }">{{
                                                status.incoming }}</span>
                                            <span
                                                :class="{ 'status-punched': /^\d{2}:\d{2}:\d{2}$/.test(status.outgoing), 'status-active': status.outgoingActive, 'status-pending': status.outgoing === '未开始', 'status-missing': status.outgoing === '未打卡' }">{{
                                                status.outgoing }}</span>
                                        </div>
                                        <p v-if="!todayStatuses.length" class="machine-status-empty">暂无打卡时段</p>
                                    </div>
                                </section>
                                <svg class="screen-wave" viewBox="0 0 708 240" preserveAspectRatio="none"
                                    aria-hidden="true">
                                    <path d="M0 146 C160 24 280 112 414 86 C550 66 602 12 708 0 V240 H0 Z"
                                        fill="currentColor" />
                                </svg>
                            </div>
                            <div v-else :key="page" class="screen-content" :inert="!!modal">
                                <!-- 打卡记录页 -->
                                <section v-if="page === 'records'" class="page records">
                                    <!-- 顶部周 -->
                                    <div class="week-picker"><button class="icon-button" aria-label="上一周"
                                            @click="moveWeek(-1)">
                                            <PixelIcon name="chevron-left" :size="20" />
                                        </button><span>{{ dates[0].replaceAll('-', '.') }} — {{ dates[6].replaceAll('-',
                                            '.') }}</span><button class="icon-button" aria-label="下一周"
                                            @click="moveWeek(1)">
                                            <PixelIcon name="chevron-right" :size="20" />
                                        </button></div>

                                    <div class="section-heading">
                                        <h3>{{ dates.includes(today) ? '本周' : '非本周' }} <button
                                                v-if="!dates.includes(today)" class="text-button"
                                                @click="selectedWeek = today">回到本周</button></h3><span>累计<b>{{
                                                    duration(shownTotal) }}</b></span>
                                    </div>
                                    <!-- 日历 -->
                                    <div class="records-week" aria-label="周一至周日打卡时长">
                                        <div v-for="day in weekDays" :key="day.date" class="records-week-day">
                                            <span class="records-week-label">{{ day.weekday }}</span>
                                            <button type="button" class="records-week-date" :class="{ 'is-selected': day.date === selectedWeek, 'is-today': day.date === today }"
                                                :aria-pressed="day.date === selectedWeek" :aria-label="`查看 ${day.date} 的打卡记录`"
                                                @click="selectedWeek = day.date">
                                                <time :datetime="day.date"
                                                    :aria-current="day.date === today ? 'date' : undefined">{{
                                                    day.number }}</time>
                                                <small :class="day.total > 0 ? 'status-punched' : 'status-missing'"
                                                    :aria-label="`${day.date} 打卡时长 ${duration(day.total)}`">{{
                                                    duration(day.total) }}</small>
                                            </button>
                                        </div>
                                    </div>
                                    <!-- 选中日期的打卡记录 -->
                                    <article v-for="day in days" :key="day.date" class="day-card">
                                        <!-- 表格 -->
                                        <div class="day-content">
                                            <table class="daily-status-table">
                                                <thead>
                                                    <tr>
                                                        <th scope="col">打卡时段</th>
                                                        <th scope="col">签到</th>
                                                        <th scope="col">签退</th>
                                                        <th scope="col">打卡时长</th>
                                                    </tr>
                                                </thead>
                                                <tbody>
                                                    <tr v-for="group in day.groups" :key="group.shift.id">
                                                        <th scope="row">{{ group.shift.name }}</th>
                                                        <td :class="group.start ? 'status-punched' : 'status-missing'">
                                                            {{ group.start?.time ?? '未打卡' }}</td>
                                                        <td :class="group.end ? 'status-punched' : 'status-missing'">{{
                                                            group.end?.time ?? '未打卡' }}</td>
                                                        <td
                                                            :class="group.total > 0 ? 'status-punched' : 'status-missing'">
                                                            {{ duration(group.total) }}</td>
                                                    </tr>
                                                    <tr v-if="!day.groups.length">
                                                        <td colspan="4">暂无打卡时段</td>
                                                    </tr>
                                                </tbody>
                                            </table>
                                            <details class="daily-record-details">
                                                <summary>管理打卡记录（{{ day.punches.length }} 条）</summary>
                                                <div v-for="p in day.punches" :key="p.id" class="record-row"><span
                                                        class="record-dot"
                                                        :class="{ outside: classification(p, data.shifts).startsWith('时段外') }"></span>
                                                    <div class="record-label">{{ classification(p, data.shifts)
                                                        }}<small>{{ p.source ===
                                                            'manual' ? '手动记录' : '即时打卡' }}</small></div><time>{{ p.time
                                                        }}</time>
                                                    <button class="small-icon" aria-label="编辑记录" @click="editPunch(p)">
                                                        <PixelIcon name="pencil" :size="16" />
                                                    </button>
                                                    <button class="small-icon danger" aria-label="删除记录"
                                                        @click="askDelete('punch', p.id, `${p.date} ${p.time} 的记录`)">
                                                        <PixelIcon name="trash" :size="16" />
                                                    </button>
                                                </div>
                                            </details>
                                        </div>
                                    </article>
                                </section>

                                <!-- 打卡时段设置页 -->
                                <section v-else class="page settings">
                                    <!-- 返回按钮 -->
                                    <!-- <button class="text-button" @click="navigate('home')"><ArrowLeft :size="18" /> 返回首页</button> -->

                                    <div v-if="!data.shifts.length" class="empty">
                                        <PixelIcon name="clock" :size="38" :stroke-width="1.2" />
                                        <h3>添加第一个时段</h3>
                                        <p>未设置打卡时段时，仍可正常记录打卡</p>
                                    </div>
                                    <article v-for="shift in data.shifts" :key="shift.id" class="shift-card">
                                        <div class="shift-heading">
                                            <h3>{{ shift.name }}</h3>
                                            <div><button class="small-icon" aria-label="编辑时段" @click="editShift(shift)">
                                                    <PixelIcon name="pencil" :size="17" />
                                                </button><button class="small-icon danger" aria-label="删除时段"
                                                    @click="askDelete('shift', shift.id, shift.name)">
                                                    <PixelIcon name="trash" :size="17" />
                                                </button></div>
                                        </div>
                                        <div class="range-row"><span>签到时间</span><time>{{ shift.inStart }} — {{
                                                shift.inEnd }}</time></div>
                                        <div class="range-row"><span>签退时间</span><time>{{ shift.outStart }} — {{
                                                shift.outEnd }}</time></div>
                                    </article>
                                    <button class="primary-button" @click="editShift()">
                                        <PixelIcon name="plus" :size="20" /> 新增时段
                                    </button>
                                </section>
                            </div>
                            <div class="screen-notification" role="status" aria-atomic="true">
                                <template v-if="notification">
                                    <PixelIcon name="check" :size="36" aria-hidden="true" />
                                    <span>{{ notification }}</span>
                                </template>
                            </div>
                            <nav class="screen-nav" :inert="!!modal" aria-label="页面导航">
                                <button :aria-current="page === 'home' ? 'page' : undefined"
                                    @click="navigate('home')">打卡</button>
                                <button :aria-current="page === 'records' ? 'page' : undefined"
                                    @click="navigate('records')">记录</button>
                                <button :aria-current="page === 'settings' ? 'page' : undefined"
                                    @click="navigate('settings')">设置</button>
                            </nav>
                            <div v-if="modal" class="modal-backdrop" @click.self="closeModal()"
                                @keydown.esc.stop="closeModal()" @keydown="trapModalFocus">
                                <section ref="modalPanel" class="modal" tabindex="-1" role="dialog" aria-modal="true"
                                    :aria-label="modal === 'shift' ? '编辑时段' : modal === 'punch' ? '编辑记录' : modal === 'import' ? '导入备份' : '确认删除'">
                                    <header class="modal-header">
                                        <h3>{{ modal === 'shift' ? '编辑时段' : modal === 'punch' ? '补卡 / 修改记录' : modal === 'import' ? '导入备份' : '确认删除' }}
                                        </h3><button class="icon-button" aria-label="关闭" @click="closeModal()">
                                            <PixelIcon name="close" :size="22" />
                                        </button>
                                    </header>
                                    <form v-if="modal === 'shift'" @submit.prevent="saveShift"><label>时段名称<input
                                                v-model="shiftForm.name" maxlength="30" placeholder="例如：日间时段" required
                                                autofocus></label><label>签到时间<div class="time-inputs">
                                                <input v-model="shiftForm.inStart" type="time" step="1" required
                                                    aria-label="签到开始时间"><span>—</span><input v-model="shiftForm.inEnd"
                                                    type="time" step="1" required aria-label="签到结束时间">
                                            </div></label><label>签退时间<div class="time-inputs"><input
                                                    v-model="shiftForm.outStart" type="time" step="1" required
                                                    aria-label="签退开始时间"><span>—</span><input v-model="shiftForm.outEnd"
                                                    type="time" step="1" required aria-label="签退结束时间"></div></label>
                                        <p class="form-hint">时段精确到秒，允许共用端点，交界秒归后一个时段；签退结束时间可跨午夜。</p>
                                        <p v-if="formError" class="form-error" role="alert">{{ formError }}</p><button
                                            class="primary-button" type="submit">保存时段</button>
                                    </form>
                                    <form v-else-if="modal === 'punch'" @submit.prevent="savePunch"><label>打卡日期<input
                                                v-model="punchForm.date" type="date" :max="today"
                                                required></label><label>打卡时间<input v-model="punchForm.time" type="time"
                                                step="1" required></label>
                                        <p class="form-hint">手动记录会按当前时段自动归类并重新计算打卡时长。</p>
                                        <p v-if="formError" class="form-error" role="alert">{{ formError }}</p><button
                                            class="primary-button" type="submit">保存记录</button>
                                    </form>
                                    <div v-else-if="modal === 'import' && incomingBackup">
                                        <p class="form-hint">备份包含 {{ incomingBackup.punches.length }} 条打卡记录、{{ incomingBackup.shifts.length }} 个时段。</p>
                                        <p class="form-hint">合并按日期和时间去重，保留当前时段；完整恢复将替换全部记录及设置，请先导出当前备份。</p>
                                        <button class="primary-button" @click="confirmImport(false)">合并记录</button>
                                        <button class="primary-button delete-button" @click="confirmImport(true)">完整恢复</button>
                                    </div>
                                    <div v-else>
                                        <p class="delete-copy">确定删除「{{ deleting?.label }}」吗？此操作无法撤销，相关打卡时长将重新计算。</p>
                                        <div class="confirm-actions"><button class="add-button"
                                                @click="closeModal()">取消</button><button
                                                class="primary-button delete-button"
                                                @click="confirmDelete">确认删除</button></div>
                                    </div>
                                    <p v-if="error" class="form-error" role="alert">{{ error }}</p>
                                </section>
                            </div>
                        </div>
                    </div>
                </div>
                <div class="machine-controls" :inert="!!modal">
                    <div class="machine-backup-buttons" aria-label="数据备份">
                        <button class="machine-key" aria-label="导出" @click="exportBackup"><Download aria-hidden="true" /></button>
                        <button class="machine-key" aria-label="导入" @click="importBackup"><Upload aria-hidden="true" /></button>
                    </div>
                    <input ref="importInput" type="file" accept=".json,application/json" hidden @change="readBackup" />
                    <div class="machine-indicator" aria-hidden="true"></div>
                    <div class="scanner-frame">
                        <div class="scanner-recess">
                            <button class="scanner-button" aria-label="长按打卡" @pointerdown="startLongPress"
                                @pointerup="cancelLongPress" @pointerleave="cancelLongPress"
                                @pointercancel="cancelLongPress" @keydown.enter.prevent="!$event.repeat && punch()"
                                @keydown.space.prevent="!$event.repeat && punch()" @contextmenu.prevent>
                                <!-- <span class="scanner-light" aria-hidden="true"></span> -->
                                <Fingerprint class="scanner-fingerprint" :stroke-width="1.4" aria-hidden="true" />
                            </button>
                        </div>
                    </div>
                </div>
            </section>
        </main>
    </div>
</template>
