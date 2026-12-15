import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { CommonModule, DatePipe } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';

import { PatientService } from '../../patient/services/patient.service';
import {
  IdType,
  MasterPatientResponse,
  PatientRequest,
  PatientStatus
} from '../../patient/models/patient.model';
import { ToastService } from '../../../shared/components/toast/toast.service';
import { PaginationComponent } from '../../../shared/components/pagination/pagination.component';
import { PageMeta } from '../../../shared/models';
import { Gender, GENDER_OPTIONS } from '../../../shared/enums';
import { ApiErrorService } from '../../../shared/ui/api-error.service';
import { IdentityService } from '../../../core/identity.service';

@Component({
  selector: 'app-patient-master-page',
  standalone: true,
  imports: [CommonModule, DatePipe, FormsModule, PaginationComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './patient-master-page.component.html',
  styleUrls: ['./patient-master-page.component.css']
})
export class PatientMasterPageComponent implements OnInit {
  protected readonly canWrite = inject(IdentityService).role() !== 'DOCTOR';
  private readonly patientService = inject(PatientService);
  private readonly router = inject(Router);
  private readonly toastService = inject(ToastService);
  private readonly apiErrorService = inject(ApiErrorService);
  private readonly destroyRef = inject(DestroyRef);

  masters = signal<MasterPatientResponse[]>([]);
  pageMeta = signal<PageMeta | null>(null);
  isLoading = signal(false);

  keyword = '';
  selectedStatus: 'ALL' | PatientStatus = 'ALL';
  page = 0;
  readonly size = 10;

  isCreateOpen = signal(false);
  isCreating = signal(false);
  newMaster = {
    fullName: '',
    dateOfBirth: '',
    gender: Gender.MALE as Gender,
    phone: '',
    email: '',
    address: '',
    idType: IdType.CCCD as IdType,
    idNumber: ''
  };

  ngOnInit(): void {
    this.loadMasters();
  }

  loadMasters(): void {
    this.isLoading.set(true);
    this.patientService.searchMasters({
      keyword: this.keyword.trim() || undefined,
      status: this.selectedStatus === 'ALL' ? undefined : this.selectedStatus,
      page: this.page,
      size: this.size
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (res) => {
        this.masters.set(res.content);
        this.pageMeta.set({
          page: res.page + 1,
          pageSize: res.size,
          total: res.totalElements,
          pages: res.totalPages
        });
        this.isLoading.set(false);
      },
      error: (err) => {
        this.isLoading.set(false);
        this.toastService.error('Lỗi', this.apiErrorService.parse(err).message || 'Không tải được danh sách hồ sơ gốc');
      }
    });
  }

  onSearch(): void {
    this.page = 0;
    this.loadMasters();
  }

  onReset(): void {
    this.keyword = '';
    this.selectedStatus = 'ALL';
    this.page = 0;
    this.loadMasters();
  }

  onPageChange(newPageOneBased: number): void {
    this.page = newPageOneBased - 1;
    this.loadMasters();
  }

  openDetail(master: MasterPatientResponse): void {
    this.router.navigate(['/patient-masters', master.id]);
  }

  openCreateModal(): void {
    this.newMaster = {
      fullName: '',
      dateOfBirth: '',
      gender: Gender.MALE,
      phone: '',
      email: '',
      address: '',
      idType: IdType.CCCD,
      idNumber: ''
    };
    this.isCreateOpen.set(true);
  }

  closeCreateModal(): void {
    if (this.isCreating()) return;
    this.isCreateOpen.set(false);
  }

  submitCreateMaster(): void {
    if (!this.newMaster.fullName.trim() || !this.newMaster.dateOfBirth) {
      this.toastService.error('Thiếu thông tin', 'Vui lòng nhập họ tên và ngày sinh');
      return;
    }

    const req: PatientRequest = {
      fullName: this.newMaster.fullName.trim(),
      dateOfBirth: this.newMaster.dateOfBirth,
      gender: this.newMaster.gender,
      phone: this.newMaster.phone.trim() || null,
      email: this.newMaster.email.trim() || null,
      address: this.newMaster.address.trim() || null,
      idType: this.newMaster.idNumber.trim() ? this.newMaster.idType : null,
      idNumber: this.newMaster.idNumber.trim() || null,
      guardianName: null,
      guardianPhone: null,
      guardianRelation: null
    };

    this.isCreating.set(true);
    this.patientService.createMaster(req)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (created) => {
          this.isCreating.set(false);
          this.isCreateOpen.set(false);
          this.toastService.success('Thành công', `Đã tạo hồ sơ gốc ${created.enterpriseId}`);
          this.loadMasters();
        },
        error: (err) => {
          this.isCreating.set(false);
          this.toastService.error('Lỗi', this.apiErrorService.parse(err).message || 'Tạo hồ sơ gốc thất bại');
        }
      });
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
