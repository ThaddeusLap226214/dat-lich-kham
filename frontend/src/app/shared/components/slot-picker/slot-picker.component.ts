import { Component, EventEmitter, Input, OnChanges, Output, SimpleChanges, computed, inject, signal } from '@angular/core';
import { Router } from '@angular/router';
import { ProviderCatalogService } from '../../../features/provider/services/provider-catalog.service';
import { WorkSchedule, dayOfWeekLabel } from '../../../features/provider/models/provider.model';
import { BookingService } from '../../../features/booking/services/booking.service';
import { Slot } from '../../../features/booking/models/booking.model';
import { IdentityService } from '../../../core/identity.service';

const BOOK_AHEAD_DAYS = 30;

interface ShiftRow {
  schedule: WorkSchedule;
  date: string;
  dayLabel: string;
  locked: boolean;
  lockReason: string;
}

export interface PickedSlot {
  slot: Slot;
  date: string;
}

@Component({
  selector: 'app-slot-picker',
  standalone: true,
  template: `
    @if (!doctorId) {
      <p class="ui-muted">Vui lòng chọn bác sĩ để xem ca làm việc.</p>
    } @else {
      <div class="ui-field week-field">
        <label class="ui-label" for="sp-week">Tuần khám</label>
        <select id="sp-week" class="ui-select" [value]="weekStart()" (change)="onWeek($any($event.target).value)">
          @for (w of weeks(); track w.value) {
            <option [value]="w.value" [selected]="w.value === weekStart()">{{ w.label }}</option>
          }
        </select>
        <span class="ui-hint">Đặt trước tối đa {{ ahead }} ngày (CS05)</span>
      </div>

      <h3 class="sp-title">Ca làm việc</h3>
      @if (loadingShifts()) {
        <p class="ui-muted">Đang tải ca làm việc...</p>
      } @else if (rows().length === 0) {
        <p class="ui-muted">Bác sĩ chưa có ca làm việc nào đang hoạt động.</p>
      } @else {
        <div class="sp-scroll">
          <table class="ui-table" data-testid="sp-shifts">
            <thead>
              <tr><th>Thứ</th><th>Ngày</th><th>Giờ làm việc</th><th>Phòng khám</th><th>Thời lượng / lượt</th><th></th></tr>
            </thead>
            <tbody>
              @for (r of rows(); track r.schedule.id) {
                <tr [class.sp-open]="openId() === r.schedule.id">
                  <td><strong>{{ r.dayLabel }}</strong></td>
                  <td>{{ label(r.date) }}</td>
                  <td>{{ r.schedule.startTime.slice(0, 5) }} – {{ r.schedule.endTime.slice(0, 5) }}</td>
                  <td>{{ r.schedule.roomName }}</td>
                  <td>{{ r.schedule.slotMinutes }} phút</td>
                  <td>
                    <button type="button" class="ui-btn ui-btn-outline" data-testid="sp-open"
                            [disabled]="r.locked" [title]="r.lockReason" (click)="open(r)">
                      Xem khung giờ đặt lịch của ca này
                    </button>
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }

      @if (openRow(); as o) {
        <h3 class="sp-title">Khung giờ — {{ o.dayLabel }} {{ label(o.date) }}, {{ o.schedule.startTime.slice(0, 5) }} – {{ o.schedule.endTime.slice(0, 5) }}</h3>
        @if (loadingSlots()) {
          <p class="ui-muted">Đang tải khung giờ...</p>
        } @else if (slots().length === 0) {
          <p class="ui-muted">Ca này không có khung giờ nào.</p>
        } @else {
          <div class="sp-scroll">
            <table class="ui-table" data-testid="sp-slots">
              <thead>
                <tr><th>Giờ</th><th>Phòng</th><th>Thời lượng</th><th>Trạng thái</th><th></th></tr>
              </thead>
              <tbody>
                @for (s of slots(); track s.startTime) {
                  <tr [class.sp-picked]="picked()?.startTime === s.startTime">
                    <td><strong>{{ hhmm(s.startTime) }} – {{ hhmm(s.endTime) }}</strong></td>
                    <td>{{ o.schedule.roomName }}</td>
                    <td>{{ o.schedule.slotMinutes }} phút</td>
                    <td>{{ status(s) }}</td>
                    <td>
                      @if (picked()?.startTime === s.startTime && mode === 'booking') {
                        <span class="ui-badge ui-tone-success">Đã chọn</span>
                      } @else if (canBook()) {
                        <button type="button" class="ui-btn ui-btn-primary" data-testid="sp-book"
                                [disabled]="!s.available || disabled" (click)="book(s)">
                          Đặt lịch này
                        </button>
                      }
                    </td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
          @if (askLogin()) {
            <div class="ui-alert ui-tone-info" data-testid="sp-login">
              <span class="material-symbols-outlined">info</span>
              <div>Vui lòng đăng nhập để đặt lịch này.</div>
            </div>
            <button type="button" class="ui-btn ui-btn-primary" data-testid="sp-login-btn" (click)="login()">Đăng nhập để đặt lịch này</button>
          }
        }
      }
    }
  `,
  styles: [`
    .week-field { max-width: 22rem; margin-bottom: 1rem; }
    .sp-title { margin: 1rem 0 .5rem; font-size: 1.05rem; }
    .sp-scroll { overflow-x: auto; }
    .sp-open td { background: var(--surface-container-low); }
    .sp-picked td { background: var(--success-container); }
  `]
})
export class SlotPickerComponent implements OnChanges {
  private readonly catalog = inject(ProviderCatalogService);
  private readonly booking = inject(BookingService);
  private readonly identity = inject(IdentityService);
  private readonly router = inject(Router);

  @Input() doctorId: number | null = null;
  @Input() mode: 'navigate' | 'booking' = 'navigate';
  @Input() initDate: string | null = null;
  @Input() initStart: string | null = null;
  @Input() disabled = false;
  @Output() slotPicked = new EventEmitter<PickedSlot>();

  readonly ahead = BOOK_AHEAD_DAYS;
  readonly schedules = signal<WorkSchedule[]>([]);
  readonly weekStart = signal(this.fmt(this.monday(new Date())));
  readonly loadingShifts = signal(false);
  readonly loadingSlots = signal(false);
  readonly openId = signal<number | null>(null);
  readonly openDate = signal('');
  readonly slots = signal<Slot[]>([]);
  readonly picked = signal<Slot | null>(null);
  readonly askLogin = signal(false);
  private pendingStart: string | null = null;
  private pendingSlot: Slot | null = null;

  readonly weeks = computed(() => {
    const list: { value: string; label: string }[] = [];
    const limit = new Date();
    limit.setDate(limit.getDate() + BOOK_AHEAD_DAYS);
    const ws = this.weekStart();
    for (let m = this.monday(new Date()); m <= limit || this.fmt(m) === ws; m = this.addDays(m, 7)) {
      const end = this.addDays(m, 6);
      list.push({ value: this.fmt(m), label: `Tuần ${this.label(this.fmt(m))} – ${this.label(this.fmt(end))}` });
      if (list.length > 10) break;
    }
    return list;
  });

  readonly rows = computed<ShiftRow[]>(() => {
    const today = this.fmt(new Date());
    const limit = this.fmt(this.addDays(new Date(), BOOK_AHEAD_DAYS));
    const start = this.parse(this.weekStart());
    return this.schedules()
      .filter(s => s.active)
      .map(s => {
        const date = this.fmt(this.addDays(start, s.dayOfWeek - 1));
        let lockReason = '';
        if (date < today) lockReason = 'Ngày đã qua';
        else if (date > limit) lockReason = `Quá ${BOOK_AHEAD_DAYS} ngày`;
        else if (date < s.effectiveFrom || (s.effectiveTo && date > s.effectiveTo)) lockReason = 'Ca chưa hiệu lực';
        return { schedule: s, date, dayLabel: dayOfWeekLabel(s.dayOfWeek), locked: !!lockReason, lockReason };
      })
      .sort((a, b) => a.date.localeCompare(b.date) || a.schedule.startTime.localeCompare(b.schedule.startTime));
  });

  readonly openRow = computed(() => this.rows().find(r => r.schedule.id === this.openId()) ?? null);
  readonly canBook = computed(() => ['GUEST', 'PATIENT', 'RECEPTIONIST'].includes(this.identity.role()));

  ngOnChanges(ch: SimpleChanges): void {
    if (ch['doctorId']) {
      this.reset();
      if (this.doctorId) this.loadShifts();
    }
  }

  onWeek(value: string): void {
    this.weekStart.set(value);
    this.closeSlots();
  }

  open(row: ShiftRow): void {
    this.openId.set(row.schedule.id);
    this.loadSlots(row.date, row.schedule.id);
  }

  book(s: Slot): void {
    const date = this.openDate();
    if (this.mode === 'booking') {
      this.picked.set(s);
      this.slotPicked.emit({ slot: s, date });
      return;
    }
    this.picked.set(s);
    if (this.identity.role() === 'GUEST') {
      this.askLogin.set(true);
      return;
    }
    this.router.navigateByUrl(this.bookingUrl(s, date));
  }

  login(): void {
    const s = this.picked();
    if (s) this.identity.login(this.bookingUrl(s, this.openDate()));
  }

  status(s: Slot): string {
    if (s.available) return 'Còn trống';
    const date = s.startTime.substring(0, 10);
    const now = new Date();
    if (date > this.fmt(this.addDays(now, BOOK_AHEAD_DAYS))) return `Quá ${BOOK_AHEAD_DAYS} ngày`;
    const start = new Date(s.startTime).getTime();
    if (start < now.getTime()) return 'Đã qua giờ';
    if (start < now.getTime() + 2 * 3600000 && this.identity.role() !== 'RECEPTIONIST') return 'Quá sát giờ hoặc đã có người đặt';
    return 'Đã có người đặt';
  }

  hhmm(iso: string): string {
    return iso.substring(11, 16);
  }

  label(date: string): string {
    const [, m, d] = date.split('-');
    return `${d}/${m}`;
  }

  private bookingUrl(s: Slot, date: string): string {
    const q = new URLSearchParams({ doctorId: String(this.doctorId), date, start: s.startTime });
    return '/booking?' + q.toString();
  }

  private reset(): void {
    this.schedules.set([]);
    this.closeSlots();
    this.weekStart.set(this.fmt(this.monday(new Date())));
    this.pendingStart = this.initStart;
  }

  private closeSlots(): void {
    this.openId.set(null);
    this.slots.set([]);
    this.picked.set(null);
    this.askLogin.set(false);
  }

  private loadShifts(): void {
    this.loadingShifts.set(true);
    this.catalog.listWorkSchedules(this.doctorId as number).subscribe({
      next: list => {
        this.schedules.set(list);
        this.loadingShifts.set(false);
        this.applyInit();
      },
      error: () => this.loadingShifts.set(false)
    });
  }

  private applyInit(): void {
    if (!this.initDate || !this.pendingStart) return;
    this.weekStart.set(this.fmt(this.monday(this.parse(this.initDate))));
    const date = this.initDate;
    this.booking.getSlots(this.doctorId as number, date).subscribe(list => {
      const wanted = list.find(s => s.startTime === this.pendingStart);
      this.pendingStart = null;
      if (!wanted) return;
      this.openId.set(wanted.workScheduleId);
      this.openDate.set(date);
      this.slots.set(list.filter(s => s.workScheduleId === wanted.workScheduleId));
      if (wanted.available) {
        this.picked.set(wanted);
        if (this.mode === 'booking') this.slotPicked.emit({ slot: wanted, date });
      }
    });
  }

  private loadSlots(date: string, scheduleId: number): void {
    this.loadingSlots.set(true);
    this.picked.set(null);
    this.askLogin.set(false);
    this.openDate.set(date);
    this.booking.getSlots(this.doctorId as number, date).subscribe({
      next: list => {
        this.slots.set(list.filter(s => s.workScheduleId === scheduleId));
        this.loadingSlots.set(false);
      },
      error: () => {
        this.slots.set([]);
        this.loadingSlots.set(false);
      }
    });
  }

  private monday(d: Date): Date {
    const r = new Date(d.getFullYear(), d.getMonth(), d.getDate());
    r.setDate(r.getDate() - ((r.getDay() + 6) % 7));
    return r;
  }

  private addDays(d: Date, n: number): Date {
    const r = new Date(d.getFullYear(), d.getMonth(), d.getDate());
    r.setDate(r.getDate() + n);
    return r;
  }

  private parse(s: string): Date {
    const [y, m, d] = s.split('-').map(Number);
    return new Date(y, m - 1, d);
  }

  private fmt(d: Date): string {
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  }
}
