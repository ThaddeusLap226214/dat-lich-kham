import { Component, OnInit, inject, signal } from '@angular/core';
import { forkJoin } from 'rxjs';
import { ApiCall, Part } from '../../core/app-pages';
import { ApiProbeService, ProbeResult } from '../../core/api-probe.service';

interface ServiceCheck {
  part: Part | 'GW';
  name: string;
  call: ApiCall;
}

// Mỗi thành phần một API GET để biết thành phần đó có đang chạy và nhận request qua Gateway không
const CHECKS: ServiceCheck[] = [
  { part: 'P6', name: 'Auth Service', call: { method: 'GET', path: '/accounts' } },
  { part: 'P3', name: 'Provider Service', call: { method: 'GET', path: '/specialties' } },
  { part: 'P1', name: 'Patient Service', call: { method: 'GET', path: '/patients?size=1' } },
  { part: 'P2', name: 'Scheduling Service', call: { method: 'GET', path: '/slots?doctorId=1&date={today}' } },
  { part: 'P5', name: 'Reminder Service', call: { method: 'GET', path: '/reminders/logs' } },
  { part: 'GW', name: 'API Gateway (API Composition)', call: { method: 'GET', path: '/composite/doctor-agenda?doctorId=1&date={today}' } }
];

@Component({
  selector: 'app-system-status-page',
  standalone: true,
  template: `
    <section class="ui-page">
      <header class="ui-page-header">
        <div>
          <h1 class="ui-page-title">Trạng thái hệ thống</h1>
          <p class="ui-page-subtitle">Tình trạng các thành phần của hệ thống, dành cho quản trị viên</p>
        </div>
        <div class="ui-page-actions">
          <button class="ui-btn ui-btn-primary" (click)="check()" [disabled]="loading()">
            <span class="material-symbols-outlined">refresh</span> Kiểm tra lại
          </button>
        </div>
      </header>
      <div class="ui-card" style="padding: 0; overflow-x: auto;">
        <table class="ui-table">
          <thead><tr><th>Phần</th><th>Thành phần</th><th>API thử</th><th>Kết quả</th></tr></thead>
          <tbody>
            @for (row of rows(); track row.check.name) {
              <tr>
                <td><span class="badge">{{ row.check.part }}</span></td>
                <td>{{ row.check.name }}</td>
                <td><code>{{ row.check.call.path }}</code></td>
                <td [class]="tone(row.result)">{{ label(row.result) }}</td>
              </tr>
            }
          </tbody>
        </table>
      </div>
      <p class="legend">
        <span class="ok">200</span> hoạt động bình thường ·
        <span class="ok">4xx</span> service chạy, tài khoản đang đăng nhập chưa đủ quyền gọi API thử ·
        <span class="todo">501</span> service chạy, API này chưa hỗ trợ ·
        <span class="down">503 / lỗi</span> service chưa bật hoặc đang khởi động
      </p>
    </section>
  `,
  styles: [`
    code { font-size: .8rem; }
    .legend { color: var(--on-surface-variant); margin-top: 1rem; }
    .badge { background: var(--primary-fixed); color: var(--on-primary-fixed-variant); padding: .1rem .5rem; border-radius: 999px; font-size: .75rem; font-weight: 600; }
    .ok { color: #2e7d32; font-weight: 600; }
    .todo { color: #b26500; font-weight: 600; }
    .down { color: var(--error); font-weight: 600; }
  `]
})
export class SystemStatusPageComponent implements OnInit {
  private readonly probe = inject(ApiProbeService);

  readonly rows = signal<{ check: ServiceCheck; result: ProbeResult | null }[]>(CHECKS.map(check => ({ check, result: null })));
  readonly loading = signal(false);

  ngOnInit(): void {
    this.check();
  }

  check(): void {
    this.loading.set(true);
    forkJoin(CHECKS.map(c => this.probe.probe(c.call))).subscribe(results => {
      this.rows.set(CHECKS.map((check, i) => ({ check, result: results[i] })));
      this.loading.set(false);
    });
  }

  tone(r: ProbeResult | null): string {
    if (!r) return '';
    if (r.status >= 200 && r.status < 300) return 'ok';
    if (this.answeredButDenied(r)) return 'ok';
    if (r.status === 501) return 'todo';
    return 'down';
  }

  label(r: ProbeResult | null): string {
    if (!r) return 'đang kiểm tra…';
    if (r.status >= 200 && r.status < 300) return r.status + ' — đã chạy';
    if (this.answeredButDenied(r)) return r.status + ' — đã chạy (cần đăng nhập / quyền)';
    if (r.status === 501) return '501 — chưa hỗ trợ';
    return (r.status || 'không kết nối') + ' — không phản hồi';
  }

  // 404 vẫn tính là lỗi: đường dẫn sai hoặc Gateway chưa có route
  private answeredButDenied(r: ProbeResult): boolean {
    return r.status >= 400 && r.status < 500 && r.status !== 404;
  }
}
