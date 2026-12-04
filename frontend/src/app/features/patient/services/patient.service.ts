import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

import { environment } from '../../../../environments/environment';
import {
  AddIdentityRequest,
  CreatePatientResponse,
  CsvImportResultResponse,
  MasterPatientDetailResponse,
  MasterPatientResponse,
  MergeHistoryResponse,
  Patient,
  PatientRequest,
  ReviewNoteRequest,
  SpringPage
} from '../models/patient.model';
import { PatientSearchParams } from '../models/patient-search-params.model';

@Injectable({
  providedIn: 'root'
})
export class PatientService {
  private readonly http = inject(HttpClient);
  private readonly apiUrl = environment.apiUrl;
  private readonly basePath = '/patients';

  search(params: PatientSearchParams): Observable<SpringPage<Patient>> {
    let httpParams = new HttpParams();

    if (params.keyword) {
      httpParams = httpParams.set('keyword', params.keyword);
    }
    if (params.status) {
      httpParams = httpParams.set('status', params.status);
    }
    if (params.page !== undefined) {
      httpParams = httpParams.set('page', params.page.toString());
    }
    if (params.size !== undefined) {
      httpParams = httpParams.set('size', params.size.toString());
    }

    return this.http.get<SpringPage<Patient>>(`${this.apiUrl}${this.basePath}`, {
      params: httpParams
    });
  }

  mine(): Observable<Patient[]> {
    return this.http.get<Patient[]>(`${this.apiUrl}${this.basePath}/mine`);
  }

  getById(id: number): Observable<Patient> {
    return this.http.get<Patient>(`${this.apiUrl}${this.basePath}/${id}`);
  }

  create(request: PatientRequest): Observable<CreatePatientResponse> {
    return this.http.post<CreatePatientResponse>(`${this.apiUrl}${this.basePath}`, request);
  }

  update(id: number, request: PatientRequest): Observable<Patient> {
    return this.http.put<Patient>(`${this.apiUrl}${this.basePath}/${id}`, request);
  }

  addIdentity(id: number, request: AddIdentityRequest): Observable<Patient> {
    return this.http.post<Patient>(`${this.apiUrl}${this.basePath}/${id}/identity`, request);
  }

  unmerge(id: number, request: ReviewNoteRequest): Observable<MergeHistoryResponse> {
    return this.http.post<MergeHistoryResponse>(`${this.apiUrl}${this.basePath}/${id}/unmerge`, request);
  }

  getMergeHistory(id: number): Observable<MergeHistoryResponse[]> {
    return this.http.get<MergeHistoryResponse[]>(`${this.apiUrl}${this.basePath}/${id}/merge-history`);
  }

  importCsv(file: File): Observable<CsvImportResultResponse> {
    const formData = new FormData();
    formData.append('file', file);
    return this.http.post<CsvImportResultResponse>(`${this.apiUrl}${this.basePath}/import-csv`, formData);
  }

  searchMasters(params: PatientSearchParams): Observable<SpringPage<MasterPatientResponse>> {
    let httpParams = new HttpParams();
    if (params.keyword) {
      httpParams = httpParams.set('keyword', params.keyword);
    }
    if (params.status) {
      httpParams = httpParams.set('status', params.status);
    }
    if (params.page !== undefined) {
      httpParams = httpParams.set('page', params.page.toString());
    }
    if (params.size !== undefined) {
      httpParams = httpParams.set('size', params.size.toString());
    }
    return this.http.get<SpringPage<MasterPatientResponse>>(`${this.apiUrl}${this.basePath}/masters`, {
      params: httpParams
    });
  }

  getMasterDetail(id: number): Observable<MasterPatientDetailResponse> {
    return this.http.get<MasterPatientDetailResponse>(`${this.apiUrl}${this.basePath}/masters/${id}`);
  }

  createMaster(request: PatientRequest): Observable<MasterPatientResponse> {
    return this.http.post<MasterPatientResponse>(`${this.apiUrl}${this.basePath}/masters`, request);
  }

  updateMaster(id: number, request: PatientRequest): Observable<MasterPatientResponse> {
    return this.http.put<MasterPatientResponse>(`${this.apiUrl}${this.basePath}/masters/${id}`, request);
  }

  unlinkMaster(patientId: number): Observable<Patient> {
    return this.http.post<Patient>(`${this.apiUrl}${this.basePath}/${patientId}/unlink-master`, {});
  }
}
