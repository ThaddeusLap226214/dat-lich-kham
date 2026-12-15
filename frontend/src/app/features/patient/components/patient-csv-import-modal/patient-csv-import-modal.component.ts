import { ChangeDetectionStrategy, Component, EventEmitter, Output, inject, signal } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule } from '@angular/router';

import { PatientService } from '../../services/patient.service';
import { CsvImportResultResponse } from '../../models/patient.model';
import { ToastService } from '../../../../shared/components/toast/toast.service';
import { ApiErrorService } from '../../../../shared/ui/api-error.service';

@Component({
  selector: 'app-patient-csv-import-modal',
  standalone: true,
  imports: [CommonModule, RouterModule],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './patient-csv-import-modal.component.html',
  styleUrls: ['./patient-csv-import-modal.component.css']
})
export class PatientCsvImportModalComponent {
  @Output() imported = new EventEmitter<void>();

  private readonly patientService = inject(PatientService);
  private readonly toastService = inject(ToastService);
  private readonly apiErrorService = inject(ApiErrorService);

  isOpen = signal(false);
  isDragging = signal(false);
  isUploading = signal(false);
  selectedFile = signal<File | null>(null);
  result = signal<CsvImportResultResponse | null>(null);

  open(): void {
    this.selectedFile.set(null);
    this.result.set(null);
    this.isUploading.set(false);
    this.isOpen.set(true);
  }

  close(): void {
    if (this.isUploading()) return;
    this.isOpen.set(false);
  }

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    const file = input.files?.[0];
    if (file) {
      this.pickFile(file);
    }
    input.value = '';
  }

  onDragOver(event: DragEvent): void {
    event.preventDefault();
    this.isDragging.set(true);
  }

  onDragLeave(event: DragEvent): void {
    event.preventDefault();
    this.isDragging.set(false);
  }

  onDrop(event: DragEvent): void {
    event.preventDefault();
    this.isDragging.set(false);
    const file = event.dataTransfer?.files?.[0];
    if (file) {
      this.pickFile(file);
    }
  }

  private pickFile(file: File): void {
    if (!file.name.toLowerCase().endsWith('.csv')) {
      this.toastService.error('Định dạng không hợp lệ', 'Vui lòng chọn file định dạng .csv');
      return;
    }
    this.selectedFile.set(file);
    this.result.set(null);
  }

  downloadTemplate(): void {
    const csvContent =
      '\uFEFFlocalPatientCode,fullName,dateOfBirth,gender,nationalId,healthInsuranceNo,phoneNumber,address\n' +
      'BN_001,Nguyễn Văn An,12/03/1985,MALE,079085001234,DN479085001234,0901111111,"12 Lê Lợi, Quận 1, TP.HCM"\n' +
      'BN_002,Trần Thị Bích,24/07/1992,FEMALE,079192002345,DN479192002345,0901111112,"45 Nguyễn Trãi, Quận 5, TP.HCM"\n' +
      'BN_003,Lê Văn Cường,05/11/1998,MALE,,,0912345678,"120 Cầu Giấy, Hà Nội"\n';

    const blob = new Blob([csvContent], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = 'patient_template.csv';
    a.click();
    URL.revokeObjectURL(url);
  }

  submitImport(): void {
    const file = this.selectedFile();
    if (!file || this.isUploading()) return;

    this.isUploading.set(true);
    this.patientService.importCsv(file).subscribe({
      next: (res) => {
        this.isUploading.set(false);
        this.result.set(res);
        this.toastService.success(
          'Import hoàn tất',
          `Đã xử lý ${res.totalRows} dòng (${res.createdActiveCount + res.createdTemporaryCount} tạo mới, ${res.duplicateQueuedCount} nghi trùng)`
        );
        this.imported.emit();
      },
      error: (err) => {
        this.isUploading.set(false);
        this.toastService.error('Import thất bại', this.apiErrorService.parse(err).message || 'Import file CSV thất bại');
      }
    });
  }

  outcomeLabel(outcome: string): string {
    switch (outcome) {
      case 'CREATED_ACTIVE': return 'Hồ sơ đã xác minh';
      case 'CREATED_TEMPORARY': return 'Tạo hồ sơ tạm';
      case 'REUSED_EXISTING': return 'Tái sử dụng';
      case 'ERROR': return 'Lỗi';
      default: return outcome;
    }
  }
}
