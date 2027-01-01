export type UserRole = 'ADMIN' | 'MANAGER' | 'VIEWER';
export type ReportType = 'SALES_BY_REGION' | 'SALES_BY_PRODUCT' | 'TOP_CUSTOMERS';
export type ReportCadence = 'DAILY' | 'WEEKLY' | 'MONTHLY';
export type DeliveryType = 'EMAIL' | 'STORE';
export type ReportFormat = 'CSV' | 'JSON' | 'HTML_TABLE' | 'SVG_CHART';
export type RunTrigger = 'SCHEDULED' | 'MANUAL';
export type RunStatus = 'QUEUED' | 'RUNNING' | 'DONE' | 'FAILED';

export interface UserProfile {
  id: number;
  username: string;
  displayName: string;
  role: UserRole;
  timezone: string;
}

export interface LoginResponse {
  token: string;
  tokenType: string;
  expiresInSeconds: number;
  user: UserProfile;
}

export interface ReportParams {
  lastDays: number;
  limit?: number;
  region?: string | null;
}

export interface LastRunSummary {
  runId: number;
  status: RunStatus;
  trigger: RunTrigger;
  rowCount: number | null;
  lastError: string | null;
  finishedAt: string | null;
  createdAt: string;
}

export interface Report {
  id: number;
  name: string;
  type: ReportType;
  params: ReportParams;
  cadence: ReportCadence;
  days: string[];
  dayOfMonth: number | null;
  runTime: string;
  timezone: string;
  delivery: DeliveryType;
  format: ReportFormat;
  recipients: string[];
  active: boolean;
  nextRunAt: string;
  ownerId: string;
  templateVersion: number;
  lastRun: LastRunSummary | null;
  createdAt: string;
  updatedAt: string;
}

export interface ReportRequest {
  name: string;
  type: ReportType;
  params: ReportParams;
  cadence: ReportCadence;
  days?: string[];
  dayOfMonth?: number | null;
  runTime: string;
  timezone: string;
  delivery: DeliveryType;
  format?: ReportFormat;
  recipients?: string[];
  active: boolean;
}

export interface NextRunOccurrence {
  utc: string;
  local: string;
  timezone: string;
}

export interface ReportRun {
  id: number;
  reportId: number;
  reportName: string;
  reportType: ReportType;
  trigger: RunTrigger;
  scheduledFor: string | null;
  status: RunStatus;
  rowCount: number | null;
  fileKey: string | null;
  downloadable: boolean;
  lastError: string | null;
  attemptCount: number;
  maxAttempts: number;
  paramsSnapshot: string;
  templateVersion: number;
  delivery: DeliveryType;
  format: ReportFormat;
  timezone: string;
  inDlq: boolean;
  dlqReason: string | null;
  replayedFromRunId: number | null;
  startedAt: string | null;
  finishedAt: string | null;
  createdAt: string;
}

export interface PagedResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  first: boolean;
  last: boolean;
}

export interface ApiErrorPayload {
  timestamp?: string;
  status?: number;
  error?: string;
  message?: string;
  path?: string;
  fieldErrors?: Record<string, string>;
}

export interface RunFilterParams {
  reportId?: number;
  trigger?: RunTrigger | '';
  status?: RunStatus | '';
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

export interface SentEmail {
  id: number;
  recipients: string[];
  subject: string;
  htmlBody: string;
  attachmentFilename: string;
  contentType: string;
  attachmentSizeBytes: number;
  sentAt: string;
}

export interface SentEmailHistoryItem {
  runId: number;
  reportId: number;
  reportName: string;
  format: ReportFormat;
  trigger: RunTrigger;
  recipients: string[];
  rowCount: number | null;
  downloadable: boolean;
  emailSentAt: string;
}

export interface EmailInboxResponse {
  mode: 'mock' | 'smtp';
  provider: string;
  emails: SentEmail[];
  history: SentEmailHistoryItem[];
}
