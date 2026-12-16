import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { ProviderCatalogService } from '../provider/services/provider-catalog.service';
import { Doctor, Specialty } from '../provider/models/provider.model';
import { BookingService } from '../booking/services/booking.service';
import { Slot } from '../booking/models/booking.model';
import { IdentityService } from '../../core/identity.service';

@Component({
  selector: 'app-public-schedule-page',
  standalone: true,
  imports: [FormsModule],
  template: `
    <section class="ui-page">
      <header class="ui-page-header">
        <div>
          <h1 class="ui-page-title">Lịch khám của các bác sĩ</h1>
          <p class="ui-page-subtitle">Chọn chuyên khoa, bác sĩ và ngày để xem những giờ còn trống</p>
        </div>
      </header>

      <div class="ui-card filters">
        <div class="ui-field">
          <label class="ui-label" for="sp">Chuyên khoa</label>
          <select id="sp" class="ui-select" [ngModel]="specialtyId()" (ngModelChange)="onSpecialty($event)">
            <option [ngValue]="null">Tất cả chuyên khoa</option>
            @for (s of specialties(); track s.id) {
              <option [ngValue]="s.id">{{ s.name }}</option>
            }
          </select>
        </div>
        <div class="ui-field">
          <label class="ui-label" for="dc">Bác sĩ</label>
          <select id="dc" class="ui-select" [ngModel]="doctorId()" (ngModelChange)="onDoctor($event)">
            @for (d of doctors(); track d.id) {
              <option [ngValue]="d.id">{{ d.fullName }}</option>
            }
          </select>
        </div>
        <div class="ui-field">
          <label class="ui-label" for="dt">Ngày khám</label>
          <input id="dt" type="date" class="ui-input" [min]="today" [ngModel]="date()" (ngModelChange)="onDate($event)">
        </div>
      </div>

      <div class="ui-card">
        @if (loading()) {
          <p class="ui-muted">Đang tải giờ khám...</p>
        } @else if (!doctorId()) {
          <p class="ui-muted">Vui lòng chọn bác sĩ để xem giờ khám.</p>
        } @else if (slots().length === 0) {
          <p class="ui-muted">Bác sĩ không có ca khám trong ngày này. Bạn thử chọn ngày khác nhé.</p>
        } @else {
          <p class="legend">
            <span class="dot free"></span> Còn trống
            <span class="dot busy"></span> Đã có người đặt hoặc không đặt được
          </p>
          <div class="grid">
            @for (s of slots(); track s.startTime) {
              <button type="button" class="slot" [class.free]="s.available" [class.picked]="picked()?.startTime === s.startTime"
                      [disabled]="!s.available" (click)="pick(s)">
                {{ hhmm(s.startTime) }}
              </button>
            }
          </div>
        }
      </div>

      @if (picked(); as p) {
        <div class="ui-card pick">
          <div>
            <div class="pick-title">{{ doctorName() }}</div>
            <div class="ui-muted">Ngày {{ dateLabel() }}, lúc {{ hhmm(p.startTime) }}</div>
          </div>
          @if (canRegister()) {
            @if (guest() && askLogin()) {
              <div class="ui-alert ui-tone-info">
                <span class="material-symbols-outlined">info</span>
                <div>Vui lòng đăng nhập để đăng ký lịch này.</div>
              </div>
              <button type="button" class="ui-btn ui-btn-primary" (click)="login()">Đăng nhập để đăng ký lịch này</button>
            } @else {
              <button type="button" class="ui-btn ui-btn-primary" (click)="register()">
                <span class="material-symbols-outlined">event_available</span> Đăng ký lịch này
              </button>
            }
          }
        </div>
      }
    </section>
  `,
  styles: [`
    .filters { display: grid; grid-template-columns: repeat(auto-fit, minmax(14rem, 1fr)); gap: 1rem; margin-bottom: 1rem; }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(5.5rem, 1fr)); gap: .6rem; }
    .slot { border: 1px solid var(--outline-variant); background: var(--surface-container-low); color: var(--on-surface-variant);
      border-radius: .75rem; padding: .6rem 0; font-weight: 600; cursor: not-allowed; opacity: .6; }
    .slot.free { background: var(--success-container); color: var(--on-success-container); border-color: transparent; cursor: pointer; opacity: 1; }
    .slot.free:hover { border-color: var(--success); }
    .slot.picked { background: var(--primary); color: var(--on-primary); }
    .legend { display: flex; gap: 1rem; align-items: center; color: var(--on-surface-variant); margin-bottom: .75rem; font-size: .875rem; }
    .dot { display: inline-block; width: .75rem; height: .75rem; border-radius: 50%; margin-right: .25rem; }
    .dot.free { background: var(--success); }
    .dot.busy { background: var(--outline-variant); }
    .pick { margin-top: 1rem; display: flex; flex-wrap: wrap; gap: 1rem; align-items: center; justify-content: space-between; }
    .pick-title { font-weight: 700; font-size: 1.05rem; }
  `]
})
export class PublicSchedulePageComponent implements OnInit {
  private readonly catalog = inject(ProviderCatalogService);
  private readonly booking = inject(BookingService);
  private readonly identity = inject(IdentityService);
  private readonly router = inject(Router);

  readonly today = this.fmt(new Date());
  readonly specialties = signal<Specialty[]>([]);
  readonly doctors = signal<Doctor[]>([]);
  readonly slots = signal<Slot[]>([]);
  readonly loading = signal(false);
  readonly specialtyId = signal<number | null>(null);
  readonly doctorId = signal<number | null>(null);
  readonly date = signal(this.fmt(new Date(Date.now() + 86400000)));
  readonly picked = signal<Slot | null>(null);
  readonly askLogin = signal(false);

  readonly guest = computed(() => this.identity.role() === 'GUEST');
  readonly canRegister = computed(() => ['GUEST', 'PATIENT', 'RECEPTIONIST'].includes(this.identity.role()));
  readonly doctorName = computed(() => this.doctors().find(d => d.id === this.doctorId())?.fullName ?? '');
  readonly dateLabel = computed(() => this.date().split('-').reverse().join('/'));

  ngOnInit(): void {
    this.catalog.listSpecialties().subscribe(list => this.specialties.set(list.filter(s => s.active)));
    this.loadDoctors();
  }

  onSpecialty(id: number | null): void {
    this.specialtyId.set(id);
    this.doctorId.set(null);
    this.loadDoctors();
  }

  onDoctor(id: number): void {
    this.doctorId.set(id);
    this.loadSlots();
  }

  onDate(value: string): void {
    this.date.set(value);
    this.loadSlots();
  }

  pick(s: Slot): void {
    this.picked.set(s);
    this.askLogin.set(false);
  }

  register(): void {
    if (this.guest()) {
      this.askLogin.set(true);
      return;
    }
    this.router.navigateByUrl(this.bookingUrl());
  }

  login(): void {
    this.identity.login(this.bookingUrl());
  }

  hhmm(iso: string): string {
    return iso.substring(11, 16);
  }

  private bookingUrl(): string {
    const p = this.picked();
    const q = new URLSearchParams({ doctorId: String(this.doctorId()), date: this.date(), start: p?.startTime ?? '' });
    return '/booking?' + q.toString();
  }

  private loadDoctors(): void {
    this.catalog.listDoctors(this.specialtyId()).subscribe(list => {
      const active = list.filter(d => d.active);
      this.doctors.set(active);
      this.doctorId.set(active[0]?.id ?? null);
      this.loadSlots();
    });
  }

  private loadSlots(): void {
    this.picked.set(null);
    this.askLogin.set(false);
    const id = this.doctorId();
    if (!id || !this.date()) {
      this.slots.set([]);
      return;
    }
    this.loading.set(true);
    this.booking.getSlots(id, this.date()).subscribe({
      next: list => { this.slots.set(list); this.loading.set(false); },
      error: () => { this.slots.set([]); this.loading.set(false); }
    });
  }

  private fmt(d: Date): string {
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
  }
}
