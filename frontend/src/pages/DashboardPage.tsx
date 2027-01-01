import React, { useCallback, useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import {
  Activity,
  AlertOctagon,
  AlertTriangle,
  CalendarClock,
  Edit3,
  FileSpreadsheet,
  Globe2,
  Play,
  Plus,
  RefreshCw,
  Trash2,
} from 'lucide-react';
import { api, ApiError } from '../api/client';
import { EmptyState, ErrorState, LoadingState } from '../components/StateViews';
import { ActiveBadge, StatusBadge } from '../components/StatusBadge';
import type { Report, UserProfile } from '../types';

function formatLocal(utcIso: string, tz: string): string {
  try {
    return new Intl.DateTimeFormat('en-GB', {
      dateStyle: 'medium',
      timeStyle: 'short',
      timeZone: tz,
    }).format(new Date(utcIso));
  } catch {
    return new Date(utcIso).toISOString();
  }
}

function formatClock(now: Date, tz: string): string {
  try {
    return new Intl.DateTimeFormat('en-GB', {
      hour: '2-digit',
      minute: '2-digit',
      hour12: false,
      timeZone: tz,
    }).format(now);
  } catch {
    return '--:--';
  }
}

export function DashboardPage({ user }: { user: UserProfile }) {
  const [reports, setReports] = useState<Report[]>([]);
  const [failedCount, setFailedCount] = useState(0);
  const [dlqCount, setDlqCount] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [now, setNow] = useState(() => new Date());
  const canEdit = user.role === 'ADMIN' || user.role === 'MANAGER';

  useEffect(() => {
    const t = window.setInterval(() => setNow(new Date()), 30_000);
    return () => window.clearInterval(t);
  }, []);

  const load = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      const [repPage, failedPage, dlqPage] = await Promise.all([
        api.listReports(0, 50),
        api.listRuns({ status: 'FAILED', page: 0, size: 1 }),
        api.listDlq(0, 1),
      ]);
      setReports(repPage.content);
      setFailedCount(failedPage.totalElements);
      setDlqCount(dlqPage.totalElements);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load dashboard');
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const handleDelete = async (report: Report) => {
    if (!window.confirm(`Delete "${report.name}" and its run history?`)) return;
    try {
      await api.deleteReport(report.id);
      await load();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to delete report');
    }
  };

  const activeReports = reports.filter((r) => r.active).length;
  const failingReports = reports.filter((r) => r.lastRun?.status === 'FAILED');

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">Reports Dashboard</h1>
          <p className="page-subtitle">
            Monitor scheduled reports, next run times across timezones, and recent failures.
          </p>
        </div>
        <div style={{ display: 'flex', gap: 10 }}>
          <button className="btn btn-secondary" onClick={() => void load()}>
            <RefreshCw size={15} />
            Refresh
          </button>
          {canEdit && (
            <Link to="/reports/new" className="btn btn-primary">
              <Plus size={16} />
              New Report
            </Link>
          )}
        </div>
      </div>

      <div className="tz-strip" aria-label="Supported timezones live clock">
        <div className="tz-pill">
          <Globe2 size={13} color="#0d9488" />
          India (IST) <strong>{formatClock(now, 'Asia/Kolkata')}</strong>
        </div>
        <div className="tz-pill">
          <Globe2 size={13} color="#0284c7" />
          UK (GMT/BST) <strong>{formatClock(now, 'Europe/London')}</strong>
        </div>
        <div className="tz-pill">
          <Globe2 size={13} color="#4f46e5" />
          US East (ET) <strong>{formatClock(now, 'America/New_York')}</strong>
        </div>
      </div>

      {failingReports.length > 0 && (
        <div className="alert alert-error" role="alert">
          <AlertTriangle size={18} />
          <div>
            <strong>{failingReports.length} report(s)</strong> failed on their last run:{' '}
            {failingReports.map((r) => r.name).join(', ')}.{' '}
            <Link to="/history?status=FAILED" style={{ textDecoration: 'underline', fontWeight: 600 }}>
              Inspect failures
            </Link>
          </div>
        </div>
      )}

      <div className="stats-grid">
        <div className="stat-card">
          <div>
            <div className="stat-label">Total Reports</div>
            <div className="stat-value">{reports.length}</div>
            <div className="stat-hint">Configured templates</div>
          </div>
          <div className="stat-icon blue">
            <FileSpreadsheet size={20} />
          </div>
        </div>
        <div className="stat-card">
          <div>
            <div className="stat-label">Active Schedules</div>
            <div className="stat-value">{activeReports}</div>
            <div className="stat-hint">Auto-running on UTC slot</div>
          </div>
          <div className="stat-icon teal">
            <Activity size={20} />
          </div>
        </div>
        <div className={`stat-card ${failedCount > 0 ? 'danger' : ''}`}>
          <div>
            <div className="stat-label">Failed Runs</div>
            <div className="stat-value">{failedCount.toLocaleString()}</div>
            <div className="stat-hint">Historical error total</div>
          </div>
          <div className="stat-icon red">
            <AlertTriangle size={20} />
          </div>
        </div>
        <div className={`stat-card ${dlqCount > 0 ? 'danger' : ''}`}>
          <div>
            <div className="stat-label">DLQ Pending Replay</div>
            <div className="stat-value">{dlqCount.toLocaleString()}</div>
            <div className="stat-hint">Awaiting operator action</div>
          </div>
          <div className="stat-icon amber">
            <AlertOctagon size={20} />
          </div>
        </div>
      </div>

      <div className="card" style={{ padding: 0, overflow: 'hidden' }}>
        {loading ? (
          <LoadingState message="Loading scheduled reports..." />
        ) : error ? (
          <ErrorState message={error} onRetry={() => void load()} />
        ) : reports.length === 0 ? (
          <EmptyState
            title="No scheduled reports yet"
            description="Create your first daily, weekly, or monthly report to get started."
            action={
              canEdit ? (
                <Link to="/reports/new" className="btn btn-primary btn-sm">
                  Create report
                </Link>
              ) : undefined
            }
          />
        ) : (
          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Report</th>
                  <th>Schedule &amp; Timezone</th>
                  <th>Delivery</th>
                  <th>Next Run</th>
                  <th>Last Result</th>
                  <th>Status</th>
                  <th style={{ textAlign: 'right' }}>Actions</th>
                </tr>
              </thead>
              <tbody>
                {reports.map((report) => {
                  const lastFailed = report.lastRun?.status === 'FAILED';
                  return (
                    <tr key={report.id} className={lastFailed ? 'row-failed' : ''}>
                      <td>
                        <div style={{ fontWeight: 600, color: '#0c192c' }}>{report.name}</div>
                        <div style={{ fontSize: 12, color: '#60738b', marginTop: 2 }}>
                          {report.type} · <span className="mono">v{report.templateVersion}</span>
                        </div>
                      </td>
                      <td>
                        <div style={{ fontSize: 13.5 }}>
                          {report.cadence} at <strong>{report.runTime}</strong>
                          {report.cadence === 'WEEKLY' && report.days.length > 0 && ` (${report.days.join(', ')})`}
                          {report.cadence === 'MONTHLY' && report.dayOfMonth && ` (Day ${report.dayOfMonth})`}
                        </div>
                        <div style={{ fontSize: 12, color: '#60738b', marginTop: 2, display: 'flex', alignItems: 'center', gap: 5 }}>
                          <CalendarClock size={12} /> {report.timezone}
                        </div>
                      </td>
                      <td>
                        <div style={{ display: 'flex', gap: 6, flexWrap: 'wrap' }}>
                          <span className="badge badge-neutral">{report.delivery}</span>
                          <span className="badge badge-active">{report.format}</span>
                        </div>
                        {report.delivery === 'EMAIL' && (
                          <div style={{ fontSize: 11, color: '#60738b', marginTop: 4 }}>
                            {report.recipients.length} recipient(s)
                          </div>
                        )}
                      </td>
                      <td>
                        <div style={{ fontWeight: 600, fontSize: 13.5 }}>{formatLocal(report.nextRunAt, report.timezone)}</div>
                        <div className="mono" style={{ fontSize: 11, color: '#60738b', marginTop: 2 }}>
                          {new Date(report.nextRunAt).toISOString().replace('T', ' ').slice(0, 16)} UTC
                        </div>
                      </td>
                      <td>
                        {report.lastRun ? (
                          <div>
                            <StatusBadge status={report.lastRun.status} />
                            {lastFailed && report.lastRun.lastError && (
                              <div
                                style={{
                                  fontSize: 11.5,
                                  color: '#be123c',
                                  marginTop: 5,
                                  maxWidth: 220,
                                  overflow: 'hidden',
                                  textOverflow: 'ellipsis',
                                  whiteSpace: 'nowrap',
                                }}
                                title={report.lastRun.lastError}
                              >
                                {report.lastRun.lastError}
                              </div>
                            )}
                          </div>
                        ) : (
                          <span style={{ color: '#90a1b7', fontSize: 13 }}>No runs yet</span>
                        )}
                      </td>
                      <td>
                        <ActiveBadge active={report.active} />
                      </td>
                      <td>
                        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 6 }}>
                          {canEdit && (
                            <>
                              <Link
                                to={`/run-now/${report.id}`}
                                className="btn btn-navy btn-sm"
                                title="Run now"
                              >
                                <Play size={13} />
                                Run
                              </Link>
                              <Link
                                to={`/reports/${report.id}/edit`}
                                className="btn btn-secondary btn-sm"
                                title="Edit report"
                              >
                                <Edit3 size={13} />
                              </Link>
                              <button
                                className="btn btn-danger btn-sm"
                                title="Delete report"
                                onClick={() => void handleDelete(report)}
                              >
                                <Trash2 size={13} />
                              </button>
                            </>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </div>
    </div>
  );
}
