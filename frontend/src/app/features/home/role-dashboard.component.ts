import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AppPage, pagesFor } from '../../core/app-pages';
import { IdentityService } from '../../core/identity.service';
import { AppointmentAgendaService } from '../appointments/services/appointment-agenda.service';
import { AppointmentView } from '../appointments/models/appointment-agenda.model';
import { DuplicateQueueService } from '../duplicate-queue/services/duplicate-queue.service';

type CardState = 'loading' | 'ready' | 'error';

@Component({
  selector: 'app-role-dashboard',
  standalone: true,
  imports: [RouterLink],
  template: `
    <section class="dash">
      <h2>Xin chào, {{ identity.identity().label }}</h2>

      @switch (identity.role()) {
        @case ('PATIENT') {
          <div class="next-card">
            <span class="material-symbols-outlined">event_upcoming</span>
            <div class="next-body">
              <div class="next-title">Lịch khám sắp tới</div>
              @if (state() === 'loading') {
                <div class="next-sub">Đang tải...</div>
              } @else if (state() === 'error') {
                <div class="next-sub">Chưa xem được lịch khám lúc này. Bạn thử tải lại trang sau ít phút.</div>
              } @else {
                @if (next(); as n) {
                  <div class="next-time">{{ n.startTime.slice(11, 16) }} · {{ n.startTime.slice(8, 10) }}/{{ n.startTime.slice(5, 7) }}/{{ n.startTime.slice(0, 4) }}</div>
                  <div class="next-sub">
                    @if (n.doctor) { {{ n.doctor.fullName }} }
                    @if (n.room) { · {{ n.room.name }} }
                  </div>
                } @else {
                  <div class="next-sub">Bạn chưa có lịch khám nào sắp tới.</div>
                }
              }
            </div>
            <a class="next-btn" routerLink="/my-appointments">Xem chi tiết</a>
          </div>
        }
        @case ('RECEPTIONIST') {
          <div class="summary">
            <span class="material-symbols-outlined">rule</span>
            <div>
              <div class="summary-title">Hồ sơ nghi trùng chờ duyệt</div>
              @if (state() === 'loading') {
                <div class="summary-text">Đang tải...</div>
              } @else if (state() === 'error') {
                <div class="summary-text">Chưa xem được số hồ sơ chờ duyệt lúc này.</div>
              } @else if (count() === 0) {
                <div class="summary-text">Không có cặp hồ sơ nào đang chờ duyệt.</div>
              } @else {
                <div class="summary-text"><strong>{{ count() }}</strong> cặp hồ sơ đang chờ bạn xem.</div>
              }
            </div>
          </div>
        }
        @case ('DOCTOR') {
          <div class="summary">
            <span class="material-symbols-outlined">today</span>
            <div>
              <div class="summary-title">Lịch khám hôm nay</div>
              @if (state() === 'loading') {
                <div class="summary-text">Đang tải...</div>
              } @else if (state() === 'error') {
                <div class="summary-text">Chưa xem được lịch khám hôm nay lúc này.</div>
              } @else if (count() === 0) {
                <div class="summary-text">Hôm nay bạn chưa có lượt khám nào.</div>
              } @else {
                <div class="summary-text">Hôm nay bạn có <strong>{{ count() }}</strong> lượt khám.</div>
              }
            </div>
          </div>
        }
        @case ('ADMIN') {
          <p class="hint">Chọn một mục bên dưới để quản lý hệ thống.</p>
        }
      }

      @if (shortcuts().length > 0) {
        <div class="cards">
          @for (p of shortcuts(); track p.path) {
            <a class="card" [routerLink]="'/' + p.path">
              <span class="material-symbols-outlined">{{ p.icon }}</span>
              <div class="card-title">{{ p.title }}</div>
            </a>
          }
        </div>
      }
    </section>
  `,
  styles: [`
    .dash { display: flex; flex-direction: column; gap: 1rem; }
    h2 { font: var(--font-title-lg); }
    .hint { color: var(--on-surface-variant); }
    .next-card { display: flex; gap: 1rem; align-items: center; flex-wrap: wrap; padding: 1.5rem; background: var(--primary); color: var(--on-primary); border-radius: 1rem; box-shadow: 0 4px 14px rgba(0, 97, 148, .25); }
    .next-card .material-symbols-outlined { font-size: 3rem; }
    .next-body { flex: 1; min-width: 14rem; }
    .next-title { font-size: .9rem; opacity: .9; }
    .next-time { font-size: 2rem; font-weight: 700; line-height: 1.2; }
    .next-sub { font-size: 1rem; }
    .next-btn { background: var(--on-primary); color: var(--primary); padding: .6rem 1.2rem; border-radius: .75rem; font-weight: 600; }
    .summary { display: flex; gap: .75rem; align-items: center; padding: 1rem; background: var(--surface-container-lowest); border: 1px solid var(--outline-variant); border-radius: .75rem; }
    .summary .material-symbols-outlined { color: var(--primary); font-size: 2rem; }
    .summary-title { font-size: .8rem; color: var(--on-surface-variant); }
    .summary-text { font-size: 1rem; }
    .cards { display: grid; grid-template-columns: repeat(auto-fill, minmax(16rem, 1fr)); gap: .75rem; }
    .card { display: flex; gap: .75rem; align-items: center; padding: 1rem; background: var(--surface-container-lowest); border: 1px solid var(--outline-variant); border-radius: .75rem; }
    .card:hover { border-color: var(--primary); }
    .card .material-symbols-outlined { color: var(--primary); }
    .card-title { font-weight: 600; }
  `]
})
export class RoleDashboardComponent implements OnInit {
  protected readonly identity = inject(IdentityService);
  private readonly agenda = inject(AppointmentAgendaService);
  private readonly duplicates = inject(DuplicateQueueService);

  readonly state = signal<CardState>('loading');
  readonly next = signal<AppointmentView | null>(null);
  readonly count = signal(0);

  readonly shortcuts = computed<AppPage[]>(() => {
    const pages = pagesFor(this.identity.role()).filter(p => p.path !== 'register');
    if (this.identity.role() !== 'PATIENT') {
      return pages;
    }
    const first = ['booking', 'my-appointments'];
    return [...pages].sort((a, b) => this.rank(a.path, first) - this.rank(b.path, first));
  });

  ngOnInit(): void {
    const { role, doctorId } = this.identity.identity();
    if (role === 'PATIENT') {
      this.agenda.getMyAppointments().subscribe({
        next: list => {
          const now = Date.now();
          const upcoming = list
            .filter(a => (a.status === 'CONFIRMED' || a.status === 'HELD') && new Date(a.startTime).getTime() >= now)
            .sort((a, b) => a.startTime.localeCompare(b.startTime));
          this.next.set(upcoming[0] ?? null);
          this.state.set('ready');
        },
        error: () => this.state.set('error')
      });
    } else if (role === 'RECEPTIONIST') {
      this.duplicates.count().subscribe({
        next: r => { this.count.set(r.count); this.state.set('ready'); },
        error: () => this.state.set('error')
      });
    } else if (role === 'DOCTOR' && doctorId !== null) {
      this.agenda.getDoctorAgenda(doctorId, this.today()).subscribe({
        next: list => {
          this.count.set(list.filter(a => a.status !== 'CANCELLED' && a.status !== 'EXPIRED').length);
          this.state.set('ready');
        },
        error: () => this.state.set('error')
      });
    } else {
      this.state.set(role === 'DOCTOR' ? 'error' : 'ready');
    }
  }

  formatDateTime(iso: string): string {
    const [date, time] = iso.split('T');
    const [y, m, d] = date.split('-');
    return `${time?.slice(0, 5) ?? ''} ngày ${d}/${m}/${y}`;
  }

  private rank(path: string, first: string[]): number {
    const i = first.indexOf(path);
    return i === -1 ? first.length : i;
  }

  private today(): string {
    const d = new Date();
    const pad = (n: number) => String(n).padStart(2, '0');
    return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;
  }
}
