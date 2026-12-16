import { Component, ViewChild } from '@angular/core';

import { PatientListComponent } from '../components/patient-list/patient-list.component';
import { PatientFormComponent } from '../components/patient-form/patient-form.component';
import { PatientCsvImportModalComponent } from '../components/patient-csv-import-modal/patient-csv-import-modal.component';
import { Patient } from '../models/patient.model';

// Không có nút xóa: hệ thống không xóa hồ sơ bệnh nhân, hồ sơ trùng được gộp (docs/01-nghiep-vu-va-dac-ta-chuc-nang.md mục 4)
@Component({
  selector: 'app-patients-page',
  standalone: true,
  imports: [
    PatientListComponent,
    PatientFormComponent,
    PatientCsvImportModalComponent
  ],
  templateUrl: './patients-page.component.html',
  styleUrls: ['./patients-page.component.css']
})
export class PatientsPageComponent {
  @ViewChild('patientList') patientList!: PatientListComponent;
  @ViewChild('patientForm') patientForm!: PatientFormComponent;
  @ViewChild('csvImportModal') csvImportModal!: PatientCsvImportModalComponent;

  openAddModal(): void {
    this.patientForm.open();
  }

  openEditModal(patient: Patient): void {
    this.patientForm.open(patient);
  }

  openImportModal(): void {
    this.csvImportModal.open();
  }

  onPatientSaved(): void {
    this.patientList.reload();
  }
}
