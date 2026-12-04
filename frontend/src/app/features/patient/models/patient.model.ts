import { Gender } from '../../../shared/enums';

export { Gender };

export enum PatientStatus {
  TEMPORARY = 'TEMPORARY',
  ACTIVE = 'ACTIVE',
  MERGED = 'MERGED'
}

export enum IdType {
  CCCD = 'CCCD',
  PASSPORT = 'PASSPORT',
  BHYT = 'BHYT'
}

export interface Patient {
  id: number;
  ownerAccountId: number | null;
  fullName: string;
  dateOfBirth: string;
  gender: Gender;
  phone: string | null;
  email: string | null;
  address: string | null;
  idType: IdType | null;
  idNumber: string | null;
  guardianName: string | null;
  guardianPhone: string | null;
  guardianRelation: string | null;
  status: PatientStatus;
  mergedIntoId: number | null;
  linkMasterId?: number | null;
  createdAt: string;
}

// Dùng cho cả POST (tạo) và PUT /{id} (sửa); khi sửa, backend bỏ qua idType/idNumber
export interface PatientRequest {
  fullName: string;
  dateOfBirth: string;
  gender: Gender;
  phone: string | null;
  email: string | null;
  address: string | null;
  idType: IdType | null;
  idNumber: string | null;
  guardianName: string | null;
  guardianPhone: string | null;
  guardianRelation: string | null;
}

export interface CreatePatientResponse {
  patient: Patient;
  outcome: 'REUSED_EXISTING' | 'CREATED_ACTIVE' | 'CREATED_TEMPORARY';
  duplicateQueued: boolean;
}

export interface AddIdentityRequest {
  idType: IdType;
  idNumber: string;
}

export interface ReviewNoteRequest {
  note?: string;
}

export interface MergeHistoryResponse {
  id: number;
  action: 'MERGE' | 'UNMERGE';
  sourcePatientId: number;
  targetPatientId: number;
  sourcePreviousStatus: PatientStatus;
  duplicateCandidateId: number | null;
  relatedMergeId: number | null;
  eventId: string;
  performedByAccountId: number;
  performedAt: string;
  note: string | null;
}

// Dạng trang Spring trả về: PageResponse<T>(content, page từ 0, size, totalElements, totalPages)
export interface SpringPage<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface CsvImportRowResult {
  rowNumber: number;
  fullName: string | null;
  idNumber: string | null;
  phone: string | null;
  outcome: 'CREATED_ACTIVE' | 'CREATED_TEMPORARY' | 'REUSED_EXISTING' | 'ERROR';
  duplicateQueued: boolean;
  patientId: number | null;
  message: string;
}

export interface CsvImportResultResponse {
  totalRows: number;
  createdActiveCount: number;
  createdTemporaryCount: number;
  reusedCount: number;
  duplicateQueuedCount: number;
  errorCount: number;
  rows: CsvImportRowResult[];
}

export interface MasterPatientResponse {
  id: number;
  enterpriseId: string;
  fullName: string;
  dateOfBirth: string;
  gender: Gender;
  phone: string | null;
  email: string | null;
  address: string | null;
  idType: IdType | null;
  idNumber: string | null;
  status: PatientStatus;
  createdAt: string;
  linkedPatientCount: number;
}

export interface MasterHistoryItem {
  action: string;
  actionType: string;
  date: string;
  performedBy: string;
  detail: string;
  colorCode: string;
}

export interface MasterPatientDetailResponse {
  master: MasterPatientResponse;
  linkedPatients: Patient[];
  history: MasterHistoryItem[];
}
