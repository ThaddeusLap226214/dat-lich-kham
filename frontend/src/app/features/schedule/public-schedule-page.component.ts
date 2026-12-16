import { Component, OnInit, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { ProviderCatalogService } from '../provider/services/provider-catalog.service';
import { Doctor, Specialty } from '../provider/models/provider.model';
import { SlotPickerComponent } from '../../shared/components/slot-picker/slot-picker.component';

@Component({
  selector: 'app-public-schedule-page',
  standalone: true,
  imports: [FormsModule, SlotPickerComponent],
  template: `
    <section class="ui-page">
      <header class="ui-page-header">
        <div>
          <h1 class="ui-page-title">Lịch khám của các bác sĩ</h1>
          <p class="ui-page-subtitle">Chọn chuyên khoa, bác sĩ, tuần và ca làm việc để xem khung giờ còn trống</p>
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
      </div>

      <div class="ui-card">
        <app-slot-picker [doctorId]="doctorId()" mode="navigate" />
      </div>
    </section>
  `,
  styles: [`
    .filters { display: grid; grid-template-columns: repeat(auto-fit, minmax(14rem, 1fr)); gap: 1rem; margin-bottom: 1rem; }
  `]
})
export class PublicSchedulePageComponent implements OnInit {
  private readonly catalog = inject(ProviderCatalogService);

  readonly specialties = signal<Specialty[]>([]);
  readonly doctors = signal<Doctor[]>([]);
  readonly specialtyId = signal<number | null>(null);
  readonly doctorId = signal<number | null>(null);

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
  }

  private loadDoctors(): void {
    this.catalog.listDoctors(this.specialtyId()).subscribe(list => {
      const active = list.filter(d => d.active);
      this.doctors.set(active);
      this.doctorId.set(active[0]?.id ?? null);
    });
  }
}
