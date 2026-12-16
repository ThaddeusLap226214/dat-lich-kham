import { Component, OnInit, inject } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ProviderCatalogService } from '../services/provider-catalog.service';
import { Doctor, Specialty } from '../models/provider.model';
import { SlotPickerComponent } from '../../../shared/components/slot-picker/slot-picker.component';
import { ApiErrorService } from '../../../shared/ui/api-error.service';

@Component({
  selector: 'app-doctors-page',
  standalone: true,
  imports: [CommonModule, FormsModule, RouterLink, SlotPickerComponent],
  template: `
    <section class="ui-page">
      <header class="ui-page-header">
        <div>
          <h1 class="ui-page-title">Chuyên khoa &amp; bác sĩ</h1>
          <p class="ui-page-subtitle">Tra cứu chuyên khoa, đội ngũ bác sĩ và lịch làm việc hàng tuần tại phòng khám</p>
        </div>
        <div class="ui-page-actions">
          <a class="ui-btn ui-btn-primary" routerLink="/booking">
            <span class="material-symbols-outlined">event_available</span> Đặt lịch khám
          </a>
        </div>
      </header>

      @if (errorMessage) {
        <div class="ui-alert ui-alert-danger">
          <span class="material-symbols-outlined">error</span>
          <div class="ui-alert-content">{{ errorMessage }}</div>
        </div>
      }

      <div class="ui-toolbar">
        <div class="ui-field">
          <label class="ui-label">Lọc theo chuyên khoa</label>
          <select class="ui-select" [(ngModel)]="selectedSpecialtyId" (change)="loadDoctors()">
            <option [ngValue]="null">-- Tất cả chuyên khoa --</option>
            @for (spec of specialties; track spec.id) {
              <option [ngValue]="spec.id">{{ spec.name }} ({{ spec.code }})</option>
            }
          </select>
        </div>
      </div>

      @if (loadingDoctors) {
        <div class="ui-card">Đang tải danh sách bác sĩ...</div>
      } @else if (doctors.length === 0) {
        <div class="ui-card">Không có bác sĩ nào đang hoạt động cho chuyên khoa này.</div>
      } @else {
        <div class="ui-card" style="padding: 0; overflow-x: auto;">
          <table class="ui-table">
            <thead>
              <tr>
                <th>Bác sĩ</th>
                <th>Học hàm / Chức danh</th>
                <th>Chuyên khoa</th>
                <th>Liên hệ</th>
                <th style="width: 220px;">Lịch làm việc</th>
              </tr>
            </thead>
            <tbody>
              @for (doc of doctors; track doc.id) {
                <tr>
                  <td><strong>{{ doc.fullName }}</strong></td>
                  <td>{{ doc.title || 'Bác sĩ' }}</td>
                  <td>{{ doc.specialtyName }}</td>
                  <td>
                    @if (doc.phone) { <div>{{ doc.phone }}</div> }
                    @if (doc.email) { <div style="font-size: 0.85em; opacity: 0.8;">{{ doc.email }}</div> }
                  </td>
                  <td>
                    <button type="button" class="ui-btn ui-btn-outline" (click)="toggleSchedules(doc)">
                      <span class="material-symbols-outlined">schedule</span>
                      {{ selectedDoctor?.id === doc.id ? 'Ẩn ca làm việc' : 'Xem ca làm việc' }}
                    </button>
                  </td>
                </tr>
              }
            </tbody>
          </table>
        </div>
      }

      @if (selectedDoctor) {
        <div class="ui-card" style="margin-top: 16px;">
          <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 12px;">
            <h2 style="margin: 0; font-size: 1.05rem;">
              Lịch làm việc trong tuần — {{ selectedDoctor.fullName }} ({{ selectedDoctor.specialtyName }})
            </h2>
            <button type="button" class="ui-btn ui-btn-outline" (click)="selectedDoctor = null">Đóng</button>
          </div>

          <app-slot-picker [doctorId]="selectedDoctor.id" mode="navigate" />
        </div>
      }
    </section>
  `
})
export class DoctorsPageComponent implements OnInit {
  private readonly catalogService = inject(ProviderCatalogService);
  private readonly apiError = inject(ApiErrorService);

  specialties: Specialty[] = [];
  doctors: Doctor[] = [];
  selectedSpecialtyId: number | null = null;
  selectedDoctor: Doctor | null = null;

  loadingDoctors = false;
  errorMessage = '';

  ngOnInit(): void {
    this.catalogService.listSpecialties().subscribe({
      next: (data) => (this.specialties = data),
      error: (err) => (this.errorMessage = this.apiError.show(err).message)
    });
    this.loadDoctors();
  }

  loadDoctors(): void {
    this.loadingDoctors = true;
    this.errorMessage = '';
    this.selectedDoctor = null;
    this.catalogService.listDoctors(this.selectedSpecialtyId).subscribe({
      next: (data) => {
        this.doctors = data;
        this.loadingDoctors = false;
      },
      error: (err) => {
        this.errorMessage = this.apiError.show(err).message;
        this.loadingDoctors = false;
      }
    });
  }

  toggleSchedules(doctor: Doctor): void {
    if (this.selectedDoctor?.id === doctor.id) {
      this.selectedDoctor = null;
      return;
    }
    this.selectedDoctor = doctor;
  }
}

