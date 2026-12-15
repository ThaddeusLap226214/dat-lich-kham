import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { CommonModule, DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { PatientService } from '../../../patient/services/patient.service';
import {
  IdType,
  MasterHistoryItem,
  MasterPatientResponse,
  Patient,
  PatientRequest,
  PatientStatus
} from '../../../patient/models/patient.model';
import { Gender, GENDER_OPTIONS } from '../../../../shared/enums';
import { ToastService } from '../../../../shared/components/toast/toast.service';
import { ApiErrorService } from '../../../../shared/ui/api-error.service';
import { IdentityService } from '../../../../core/identity.service';

@Component({
  selector: 'app-patient-master-detail-page',
  standalone: true,
  imports: [CommonModule, DatePipe, FormsModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './patient-master-detail-page.component.html',
  styleUrls: ['./patient-master-detail-page.component.css']
})
export class PatientMasterDetailPageComponent implements OnInit {
  protected readonly canWrite = inject(IdentityService).role() !== 'DOCTOR';
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly patientService = inject(PatientService);
  private readonly toastService = inject(ToastService);
  private readonly apiErrorService = inject(ApiErrorService);
  private readonly destroyRef = inject(DestroyRef);

  master = signal<MasterPatientResponse | null>(null);
  linkedPatients = signal<Patient[]>([]);
  history = signal<MasterHistoryItem[]>([]);
  isLoading = signal(true);

  isEditOpen = signal(false);
  isSaving = signal(false);
  editForm = {
    fullName: '',
    dateOfBirth: '',
    gender: Gender.MALE as Gender,
    phone: '',
    email: '',
    address: '',
    idType: IdType.CCCD as IdType,
    idNumber: ''
  };

  private masterId = 0;

  ngOnInit(): void {
    this.route.params.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(params => {
      const id = Number(params['id']);
      if (id) {
        this.masterId = id;
        this.loadDetail(id);
      }
    });
  }

  loadDetail(id: number): void {
    this.isLoading.set(true);
    this.patientService.getMasterDetail(id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (res) => {
          this.master.set(res.master);
          this.linkedPatients.set(res.linkedPatients);
          this.history.set(res.history ?? []);
          this.isLoading.set(false);
        },
        error: (err) => {
          this.isLoading.set(false);
          this.toastService.error('Lỗi', this.apiErrorService.parse(err).message || 'Không tải được chi tiết hồ sơ gốc');
        }
      });
  }

  goBack(): void {
    this.router.navigate(['/patient-masters']);
  }

  unlinkPatient(patientId: number): void {
    this.patientService.unlinkMaster(patientId)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.toastService.success('Thành công', `Đã gỡ liên kết hồ sơ #${patientId}`);
          this.loadDetail(this.masterId);
        },
        error: (err) => {
          this.toastService.error('Lỗi', this.apiErrorService.parse(err).message || 'Không gỡ được liên kết');
        }
      });
  }

  openEditModal(): void {
    const m = this.master();
    if (!m) return;
    this.editForm = {
      fullName: m.fullName,
      dateOfBirth: m.dateOfBirth,
      gender: m.gender,
      phone: m.phone || '',
      email: m.email || '',
      address: m.address || '',
      idType: m.idType || IdType.CCCD,
      idNumber: m.idNumber || ''
    };
    this.isEditOpen.set(true);
  }

  closeEditModal(): void {
    if (this.isSaving()) return;
    this.isEditOpen.set(false);
  }

  submitEdit(): void {
    if (!this.editForm.fullName.trim() || !this.editForm.dateOfBirth) {
      this.toastService.error('Thiếu thông tin', 'Vui lòng nhập họ tên và ngày sinh');
      return;
    }

    const req: PatientRequest = {
      fullName: this.editForm.fullName.trim(),
      dateOfBirth: this.editForm.dateOfBirth,
      gender: this.editForm.gender,
      phone: this.editForm.phone.trim() || null,
      email: this.editForm.email.trim() || null,
      address: this.editForm.address.trim() || null,
      idType: this.editForm.idNumber.trim() ? this.editForm.idType : null,
      idNumber: this.editForm.idNumber.trim() || null,
      guardianName: null,
      guardianPhone: null,
      guardianRelation: null
    };

    this.isSaving.set(true);
    this.patientService.updateMaster(this.masterId, req)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.isSaving.set(false);
          this.isEditOpen.set(false);
          this.toastService.success('Thành công', 'Đã cập nhật thông tin hồ sơ gốc');
          this.loadDetail(this.masterId);
        },
        error: (err) => {
          this.isSaving.set(false);
          this.toastService.error('Lỗi', this.apiErrorService.parse(err).message || 'Cập nhật hồ sơ gốc thất bại');
        }
      });
  }

  getInitials(name: string): string {
    if (!name) return '?';
    const parts = name.trim().split(/\s+/);
    if (parts.length >= 2) {
      return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
    }
    return parts[0].substring(0, 2).toUpperCase();
  }

  getAge(dob: string): number {
    if (!dob) return 0;
    const birth = new Date(dob);
    const today = new Date();
    let age = today.getFullYear() - birth.getFullYear();
    const m = today.getMonth() - birth.getMonth();
    if (m < 0 || (m === 0 && today.getDate() < birth.getDate())) {
      age--;
    }
    return age;
  }

  genderLabel(gender: Gender): string {
    return GENDER_OPTIONS.find(g => g.value === gender)?.label || gender;
  }

  statusLabel(status: PatientStatus): string {
    switch (status) {
      case PatientStatus.ACTIVE: return 'Đã xác minh';
      case PatientStatus.TEMPORARY: return 'Hồ sơ tạm';
      case PatientStatus.MERGED: return 'Đã gộp';
      default: return status;
    }
  }
}
