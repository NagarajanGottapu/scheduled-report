import type {
  ApiErrorPayload,
  EmailInboxResponse,
  LoginResponse,
  NextRunOccurrence,
  PagedResponse,
  Report,
  ReportCadence,
  ReportRequest,
  ReportRun,
  RunFilterParams,
  UserProfile,
} from '../types';

const BASE_URL = (import.meta.env.VITE_API_BASE_URL as string | undefined) || '/api';
const TOKEN_KEY = 'sr_jwt_token';
const USER_KEY = 'sr_user_profile';

export class ApiError extends Error {
  status: number;
  fieldErrors: Record<string, string>;

  constructor(message: string, status: number, fieldErrors: Record<string, string> = {}) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.fieldErrors = fieldErrors;
  }
}

export const authStorage = {
  getToken(): string | null {
    return localStorage.getItem(TOKEN_KEY);
  },
  getUser(): UserProfile | null {
    const raw = localStorage.getItem(USER_KEY);
    if (!raw) return null;
    try {
      return JSON.parse(raw) as UserProfile;
    } catch {
      return null;
    }
  },
  save(session: LoginResponse): void {
    localStorage.setItem(TOKEN_KEY, session.token);
    localStorage.setItem(USER_KEY, JSON.stringify(session.user));
  },
  clear(): void {
    localStorage.removeItem(TOKEN_KEY);
    localStorage.removeItem(USER_KEY);
  },
};

type UnauthorizedHandler = () => void;
let onUnauthorized: UnauthorizedHandler | null = null;

export function setUnauthorizedHandler(handler: UnauthorizedHandler | null): void {
  onUnauthorized = handler;
}

async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  const token = authStorage.getToken();
  const headers: Record<string, string> = {
    ...(options.body ? { 'Content-Type': 'application/json' } : {}),
    ...(options.headers as Record<string, string> | undefined),
  };
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }

  const res = await fetch(`${BASE_URL}${path}`, { ...options, headers });

  if (res.status === 401 && path !== '/auth/login') {
    authStorage.clear();
    onUnauthorized?.();
  }

  if (!res.ok) {
    let payload: ApiErrorPayload = {};
    try {
      payload = (await res.json()) as ApiErrorPayload;
    } catch {
      // Fall back to HTTP status text
    }
    throw new ApiError(
      payload.message || res.statusText || 'Request failed',
      res.status,
      payload.fieldErrors || {},
    );
  }

  if (res.status === 204) {
    return undefined as T;
  }
  return (await res.json()) as T;
}

/**
 * Single centralized API module used by every React screen.
 */
export const api = {
  // Auth
  async login(username: string, password: string): Promise<LoginResponse> {
    const res = await request<LoginResponse>('/auth/login', {
      method: 'POST',
      body: JSON.stringify({ username, password }),
    });
    authStorage.save(res);
    return res;
  },

  me(): Promise<UserProfile> {
    return request<UserProfile>('/auth/me');
  },

  // Reports
  listReports(page = 0, size = 50): Promise<PagedResponse<Report>> {
    return request<PagedResponse<Report>>(`/reports?page=${page}&size=${size}`);
  },

  getReport(id: number): Promise<Report> {
    return request<Report>(`/reports/${id}`);
  },

  createReport(payload: ReportRequest): Promise<Report> {
    return request<Report>('/reports', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  updateReport(id: number, payload: ReportRequest): Promise<Report> {
    return request<Report>(`/reports/${id}`, {
      method: 'PUT',
      body: JSON.stringify(payload),
    });
  },

  deleteReport(id: number): Promise<void> {
    return request<void>(`/reports/${id}`, { method: 'DELETE' });
  },

  getNextRuns(id: number): Promise<NextRunOccurrence[]> {
    return request<NextRunOccurrence[]>(`/reports/${id}/next-runs`);
  },

  previewNextRuns(payload: {
    cadence: ReportCadence;
    days?: string[];
    dayOfMonth?: number | null;
    runTime: string;
    timezone: string;
  }): Promise<NextRunOccurrence[]> {
    return request<NextRunOccurrence[]>('/reports/preview-next-runs', {
      method: 'POST',
      body: JSON.stringify(payload),
    });
  },

  runNow(id: number): Promise<ReportRun> {
    return request<ReportRun>(`/reports/${id}/run`, { method: 'POST' });
  },

  // Runs & history
  listRuns(filters: RunFilterParams = {}): Promise<PagedResponse<ReportRun>> {
    const qs = new URLSearchParams();
    if (filters.reportId) qs.set('reportId', String(filters.reportId));
    if (filters.trigger) qs.set('trigger', filters.trigger);
    if (filters.status) qs.set('status', filters.status);
    if (filters.from) qs.set('from', filters.from);
    if (filters.to) qs.set('to', filters.to);
    qs.set('page', String(filters.page ?? 0));
    qs.set('size', String(filters.size ?? 20));
    return request<PagedResponse<ReportRun>>(`/runs?${qs.toString()}`);
  },

  getRun(runId: number): Promise<ReportRun> {
    return request<ReportRun>(`/runs/${runId}`);
  },

  async downloadRunCsv(runId: number): Promise<void> {
    const token = authStorage.getToken();
    const res = await fetch(`${BASE_URL}/runs/${runId}/download`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    });
    if (!res.ok) {
      let msg = 'Download failed';
      try {
        const body = (await res.json()) as ApiErrorPayload;
        if (body.message) msg = body.message;
      } catch {
        // Ignore parse error
      }
      throw new ApiError(msg, res.status);
    }
    const blob = await res.blob();
    const disposition = res.headers.get('Content-Disposition') || '';
    const match = disposition.match(/filename="?([^";]+)"?/i);
    const filename = match?.[1] || `report-run-${runId}.csv`;
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  },

  // DLQ (Stretch item)
  listDlq(page = 0, size = 20): Promise<PagedResponse<ReportRun>> {
    return request<PagedResponse<ReportRun>>(`/dlq?page=${page}&size=${size}`);
  },

  replayDlqRun(runId: number): Promise<ReportRun> {
    return request<ReportRun>(`/dlq/${runId}/replay`, { method: 'POST' });
  },

  // Sent Email Inbox (for local/mock mode verification)
  listSentEmails(): Promise<EmailInboxResponse> {
    return request<EmailInboxResponse>('/emails');
  },

  async downloadEmailAttachment(emailId: number, fallbackName: string): Promise<void> {
    const token = authStorage.getToken();
    const res = await fetch(`${BASE_URL}/emails/${emailId}/attachment`, {
      headers: token ? { Authorization: `Bearer ${token}` } : {},
    });
    if (!res.ok) {
      throw new ApiError('Failed to download attachment', res.status);
    }
    const blob = await res.blob();
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = fallbackName;
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
  },
};
