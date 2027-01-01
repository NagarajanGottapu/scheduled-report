import React, { useCallback, useEffect, useState } from 'react';
import { useSearchParams } from 'react-router-dom';
import {
  AlertTriangle,
  ChevronLeft,
  ChevronRight,
  Download,
  RotateCcw,
} from 'lucide-react';
import { api, ApiError } from '../api/client';
import { EmptyState, ErrorState, LoadingState } from '../components/StateViews';
import { StatusBadge } from '../components/StatusBadge';
import type {
  PagedResponse,
  Report,
  ReportRun,
  RunStatus,
  RunTrigger,
  UserProfile,
} from '../types';

export function RunHistoryPage({ user }: { user: UserProfile }) {
  const [searchParams] = useSearchParams();
  const [tab, setTab] = useState<'history' | 'dlq'>('history');

  const [reports, setReports] = useState<Report[]>([]);
  const [reportId, setReportId] = useState(searchParams.get('reportId') || '');
  const [trigger, setTrigger] = useState<RunTrigger | ''>(
    (searchParams.get('trigger') as RunTrigger) || '',
  );
  const [status, setStatus] = useState<RunStatus | ''>(
    (searchParams.get('status') as RunStatus) || '',
  );
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');
  const [page, setPage] = useState(0);

  const [data, setData] = useState<PagedResponse<ReportRun> | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [replayingId, setReplayingId] = useState<number | null>(null);

  const isAdmin = user.role === 'ADMIN';

  useEffect(() => {
    api.listReports(0, 100).then((r) => setReports(r.content)).catch(() => {});
  }, []);

  const loadHistory = useCallback(async () => {
    setLoading(true);
    setError('');
    try {
      if (tab === 'dlq') {
        const res = await api.listDlq(page, 20);
        setData(res);
      } else {
        const res = await api.listRuns({
          reportId: reportId ? Number(reportId) : undefined,
          trigger,
          status,
          from: fromDate ? `${fromDate}T00:00:00Z` : undefined,
          to: toDate ? `${toDate}T23:59:59Z` : undefined,
          page,
          size: 20,
        });
        setData(res);
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load runs');
    } finally {
      setLoading(false);
    }
  }, [tab, page, reportId, trigger, status, fromDate, toDate]);

  useEffect(() => {
    void loadHistory();
  }, [loadHistory]);

  const handleFilterChange = (setter: (v: string) => void) => (val: string) => {
    setter(val);
    setPage(0);
  };

  const resetFilters = () => {
    setReportId('');
    setTrigger('');
    setStatus('');
    setFromDate('');
    setToDate('');
    setPage(0);
  };

  const handleDownload = async (runId: number) => {
    try {
      await api.downloadRunCsv(runId);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Download failed');
    }
  };

  const handleReplay = async (runId: number) => {
    setReplayingId(runId);
    setNotice('');
    setError('');
    try {
      const replayed = await api.replayDlqRun(runId);
      setNotice(`Queued replay run #${replayed.id} from failed run #${runId}.`);
      await loadHistory();
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to replay DLQ run');
    } finally {
      setReplayingId(null);
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">Run History</h1>
          <p className="page-subtitle">
            Browse paginated scheduled &amp; manual runs or replay dead-lettered failures.
          </p>
        </div>
      </div>

      <div className="tabs">
        <button
          className={`tab-btn ${tab === 'history' ? 'active' : ''}`}
          onClick={() => {
            setTab('history');
            setPage(0);
            setNotice('');
          }}
        >
          All Runs
        </button>
        <button
          className={`tab-btn ${tab === 'dlq' ? 'active' : ''}`}
          onClick={() => {
            setTab('dlq');
            setPage(0);
            setNotice('');
          }}
        >
          <AlertTriangle size={15} />
          Dead-Letter Queue
        </button>
      </div>

      {notice && <div className="alert alert-success">{notice}</div>}

      <div className="card">
        {tab === 'history' && (
          <div className="filters-bar">
            <div className="form-field">
              <label htmlFor="filter-report">Report</label>
              <select
                id="filter-report"
                value={reportId}
                onChange={(e) => handleFilterChange(setReportId)(e.target.value)}
              >
                <option value="">All reports</option>
                {reports.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.name}
                  </option>
                ))}
              </select>
            </div>

            <div className="form-field">
              <label htmlFor="filter-trigger">Trigger</label>
              <select
                id="filter-trigger"
                value={trigger}
                onChange={(e) => handleFilterChange((v) => setTrigger(v as RunTrigger | ''))(e.target.value)}
              >
                <option value="">All</option>
                <option value="SCHEDULED">SCHEDULED</option>
                <option value="MANUAL">MANUAL</option>
              </select>
            </div>

            <div className="form-field">
              <label htmlFor="filter-status">Status</label>
              <select
                id="filter-status"
                value={status}
                onChange={(e) => handleFilterChange((v) => setStatus(v as RunStatus | ''))(e.target.value)}
              >
                <option value="">All</option>
                <option value="QUEUED">QUEUED</option>
                <option value="RUNNING">RUNNING</option>
                <option value="DONE">DONE</option>
                <option value="FAILED">FAILED</option>
              </select>
            </div>

            <div className="form-field">
              <label htmlFor="filter-from">From (UTC)</label>
              <input
                id="filter-from"
                type="date"
                value={fromDate}
                onChange={(e) => handleFilterChange(setFromDate)(e.target.value)}
              />
            </div>

            <div className="form-field">
              <label htmlFor="filter-to">To (UTC)</label>
              <input
                id="filter-to"
                type="date"
                value={toDate}
                onChange={(e) => handleFilterChange(setToDate)(e.target.value)}
              />
            </div>

            <button className="btn btn-secondary" onClick={resetFilters}>
              Reset
            </button>
          </div>
        )}

        {loading ? (
          <LoadingState message={tab === 'dlq' ? 'Loading DLQ...' : 'Loading run history...'} />
        ) : error ? (
          <ErrorState message={error} onRetry={() => void loadHistory()} />
        ) : !data || data.content.length === 0 ? (
          <EmptyState
            title={tab === 'dlq' ? 'Dead-letter queue is empty' : 'No matching runs found'}
            description={
              tab === 'dlq'
                ? 'No runs have exhausted their retry budget.'
                : 'Try adjusting your filters or trigger a report from Run Now.'
            }
          />
        ) : (
          <>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>ID</th>
                    <th>Report</th>
                    <th>Trigger</th>
                    <th>Status</th>
                    <th>Rows</th>
                    <th>Created (UTC)</th>
                    <th>Error / DLQ Reason</th>
                    <th style={{ textAlign: 'right' }}>Action</th>
                  </tr>
                </thead>
                <tbody>
                  {data.content.map((run) => (
                    <tr key={run.id} className={run.status === 'FAILED' ? 'row-failed' : ''}>
                      <td style={{ fontFamily: 'ui-monospace, monospace', fontSize: 13 }}>
                        #{run.id}
                        {run.replayedFromRunId && (
                          <div style={{ fontSize: 11, color: '#0d9488' }}>
                            replay of #{run.replayedFromRunId}
                          </div>
                        )}
                      </td>
                      <td>
                        <div style={{ fontWeight: 600 }}>{run.reportName}</div>
                        <div style={{ fontSize: 11, color: '#64748b' }}>
                          {run.reportType} · {run.format} · {run.delivery} · v{run.templateVersion}
                        </div>
                      </td>
                      <td>
                        <span className="badge badge-neutral">{run.trigger}</span>
                      </td>
                      <td>
                        <StatusBadge status={run.status} />
                      </td>
                      <td>{run.rowCount ?? '—'}</td>
                      <td style={{ fontSize: 13, whiteSpace: 'nowrap' }}>
                        {run.createdAt.replace('T', ' ').slice(0, 19)}
                      </td>
                      <td style={{ maxWidth: 260, fontSize: 12, color: '#b91c1c' }}>
                        {run.dlqReason || run.lastError || <span style={{ color: '#94a3b8' }}>—</span>}
                      </td>
                      <td style={{ textAlign: 'right' }}>
                        {tab === 'dlq' ? (
                          isAdmin ? (
                            <button
                              className="btn btn-primary btn-sm"
                              disabled={replayingId === run.id}
                              onClick={() => void handleReplay(run.id)}
                            >
                              <RotateCcw size={13} />
                              {replayingId === run.id ? 'Replaying...' : 'Replay'}
                            </button>
                          ) : (
                            <span style={{ fontSize: 12, color: '#94a3b8' }}>Admin only</span>
                          )
                        ) : run.downloadable ? (
                          <button
                            className="btn btn-secondary btn-sm"
                            onClick={() => void handleDownload(run.id)}
                          >
                            <Download size={13} /> {run.format}
                          </button>
                        ) : (
                          <span style={{ fontSize: 12, color: '#94a3b8' }}>—</span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <div className="pagination">
              <div>
                Showing page <strong>{data.page + 1}</strong> of <strong>{Math.max(1, data.totalPages)}</strong> (
                {data.totalElements.toLocaleString()} total)
              </div>
              <div style={{ display: 'flex', gap: 8 }}>
                <button
                  className="btn btn-secondary btn-sm"
                  disabled={data.first}
                  onClick={() => setPage((p) => Math.max(0, p - 1))}
                >
                  <ChevronLeft size={14} /> Prev
                </button>
                <button
                  className="btn btn-secondary btn-sm"
                  disabled={data.last}
                  onClick={() => setPage((p) => p + 1)}
                >
                  Next <ChevronRight size={14} />
                </button>
              </div>
            </div>
          </>
        )}
      </div>
    </div>
  );
}
