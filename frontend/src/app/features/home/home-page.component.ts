import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { IdentityService } from '../../core/identity.service';
import { ProviderCatalogService } from '../provider/services/provider-catalog.service';
import { Specialty } from '../provider/models/provider.model';
import { RoleDashboardComponent } from './role-dashboard.component';

@Component({
  selector: 'app-home-page',
  standalone: true,
  imports: [RouterLink, RoleDashboardComponent],
  template: `
    @if (identity.role() === 'GUEST') {
      <div class="home">
        <section class="hero">
          <div class="hero-text">
            <h1>Đặt lịch khám dễ dàng, không phải xếp hàng chờ</h1>
            <p>Chọn bác sĩ, chọn giờ còn trống và nhận thư nhắc lịch khám ngay trong hộp thư của bạn.</p>
          </div>
          <img class="hero-img" src="/hero-bac-si.webp" alt="Bác sĩ đang tư vấn cho bệnh nhân" width="1200" height="675">
        </section>

        <section class="steps">
          <img class="steps-img" src="/dat-lich-dien-thoai.webp" alt="Đặt lịch khám trên điện thoại" width="1200" height="675" loading="lazy">
          <div class="steps-text">
            <h2>Đặt lịch trong 3 bước</h2>
            <ol>
              <li><span class="num">1</span><div><strong>Chọn bác sĩ</strong><br>Tìm theo chuyên khoa bạn cần khám.</div></li>
              <li><span class="num">2</span><div><strong>Chọn giờ còn trống</strong><br>Xem lịch của bác sĩ theo từng ngày.</div></li>
              <li><span class="num">3</span><div><strong>Xác nhận</strong><br>Nhận thư xác nhận và thư nhắc trước giờ khám.</div></li>
            </ol>
            <div class="hero-actions steps-actions">
              <a class="ui-btn ui-btn-primary big" routerLink="/lich-kham-bac-si">
                <span class="material-symbols-outlined">event_available</span> Đặt lịch khám
              </a>
              <a class="ui-btn ui-btn-outline big" routerLink="/doctors">
                <span class="material-symbols-outlined">stethoscope</span> Xem bác sĩ
              </a>
            </div>
          </div>
        </section>

        @if (specialties().length > 0) {
          <section>
            <h2>Các chuyên khoa</h2>
            <div class="specs">
              @for (s of specialties(); track s.id) {
                <a class="spec" routerLink="/doctors">
                  <span class="material-symbols-outlined">medical_services</span>
                  <div>
                    <div class="spec-name">{{ s.name }}</div>
                    @if (s.description) { <div class="spec-desc">{{ s.description }}</div> }
                  </div>
                </a>
              }
            </div>
          </section>
        }
      </div>
    } @else {
      <app-role-dashboard />
    }
  `,
  styles: [`
    .home { max-width: 70rem; display: flex; flex-direction: column; gap: 2.5rem; }
    h1 { font: var(--font-headline-lg); font-size: 2rem; line-height: 1.25; color: var(--on-surface); }
    h2 { font: var(--font-title-lg); font-size: 1.4rem; margin-bottom: 1rem; }
    .hero, .steps { display: grid; grid-template-columns: 1fr 1fr; gap: 2rem; align-items: center;
      background: var(--surface-container-lowest); border: 1px solid var(--outline-variant); border-radius: 1.5rem; padding: 2rem; overflow: hidden; }
    .hero-text p { color: var(--on-surface-variant); margin: 1rem 0 1.5rem; font-size: 1.05rem; }
    .hero-actions { display: flex; flex-wrap: wrap; gap: .75rem; }
    .steps-actions { margin-top: 1.5rem; }
    .big { padding: .75rem 1.4rem; border-radius: .9rem; font-size: 1rem; }
    img { width: 100%; height: auto; border-radius: 1rem; display: block; }
    ol { list-style: none; padding: 0; display: flex; flex-direction: column; gap: 1rem; }
    li { display: flex; gap: 1rem; align-items: flex-start; color: var(--on-surface-variant); }
    .num { flex: none; width: 2.25rem; height: 2.25rem; border-radius: 50%; background: var(--primary); color: var(--on-primary);
      display: inline-flex; align-items: center; justify-content: center; font-weight: 700; }
    .specs { display: grid; grid-template-columns: repeat(auto-fill, minmax(15rem, 1fr)); gap: .9rem; }
    .spec { display: flex; gap: .9rem; align-items: center; padding: 1rem 1.1rem; background: var(--surface-container-lowest);
      border: 1px solid var(--outline-variant); border-radius: 1rem; }
    .spec:hover { border-color: var(--primary); box-shadow: 0 2px 8px rgba(0, 97, 148, .12); }
    .spec .material-symbols-outlined { color: var(--primary); background: var(--primary-fixed); border-radius: .75rem; padding: .5rem; }
    .spec-name { font-weight: 600; }
    .spec-desc { font-size: .8rem; color: var(--on-surface-variant); }
    @media (max-width: 900px) { .hero, .steps { grid-template-columns: 1fr; } }
  `]
})
export class HomePageComponent implements OnInit {
  protected readonly identity = inject(IdentityService);
  private readonly catalog = inject(ProviderCatalogService);

  readonly specialties = signal<Specialty[]>([]);

  ngOnInit(): void {
    this.catalog.listSpecialties().subscribe({
      next: list => this.specialties.set(list.filter(s => s.active)),
      error: () => this.specialties.set([])
    });
  }
}
