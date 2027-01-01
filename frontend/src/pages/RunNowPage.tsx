import React, { useEffect, useState } from 'react';
import { Link, useParams } from 'react-router-dom';
import { CheckCircle2, Clock, Download, Loader2, Play, XCircle } from 'lucide-react';
import { api, ApiError } from '../api/client';
import { ErrorState, LoadingState } from '../components/StateViews';
import { ActiveBadge, StatusBadge } from '../components/StatusBadge';
import type { Report, ReportRun } from '../types';

export function RunNowPage() {
  const { id } = useParams();
  const [reports, setReports] = useState<Report[]>([]);
  const [selectedId, setSelectedId] = useState<string>(id || '');
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [triggering, setTriggering] = useState(false);
  const [activeRun, setActiveRun] = useState<ReportRun | null>(null);
  const [downloadError, setDownloadError] = useState('');

  useEffect(() => {
    setLoading(true);
    api
      .listReports(0, 100)
      .then((res) => {
        setReports(res.content);
        if (!id && res.content.length > 0) {
          setSelectedId(String(res.content[0].id));
        }
      })
      .catch((err) => setError(err instanceof ApiError ? err.message : 'Failed to load reports'))
      .finally(() => setLoading(false));
  }, [id]);

  // Poll active run until it reaches terminal state (DONE or FAILED)
  useEffect(() => {
    if (!activeRun || activeRun.status === 'DONE' || activeRun.status === 'FAILED') {
      return;
    }
    const timer = window.setInterval(() => {
      api
        .getRun(activeRun.id)
        .then(setActiveRun)
        .catch(() => {
          // Keep polling gently on transient network blips
        });
    }, 1500);
    return () => window.clearInterval(timer);
  }, [activeRun]);

  const handleRun = async () => {
    if (!selectedId) return;
    setError('');
    setDownloadError('');
    setTriggering(true);
    try {
      const created = await api.runNow(Number(selectedId));
      setActiveRun(created);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to trigger report run');
    } finally {
      setTriggering(false);
    }
  };

  const handleDownload = async () => {
    if (!activeRun) return;
    setDownloadError('');
    try {
      await api.downloadRunCsv(activeRun.id);
    } catch (err) {
      setDownloadError(err instanceof ApiError ? err.message : 'Download failed');
    }
  };

  const selectedReport = reports.find((r) => String(r.id) === selectedId);

  if (loading) return <LoadingState message="Loading available reports..." />;

  const status = activeRun?.status;
  const queuedClass = status === 'QUEUED' ? 'active' : status ? 'done' : '';
  const runningClass =
    status === 'RUNNING' ? 'active' : status === 'DONE' || status === 'FAILED' ? 'done' : '';
  const finalClass = status === 'DONE' ? 'done' : status === 'FAILED' ? 'failed' : '';

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">Run Now</h1>
          <p className="page-subtitle">
            Trigger any report on demand (including paused reports) and track it to completion.
          </p>
        </div>
      </div>

      {error && <ErrorState message={error} />}

      <div className="card" style={{ maxWidth: 820 }}>
        <div className="form-field">
          <label htmlFor="select-report">Select Report</label>
          <select
            id="select-report"
            value={selectedId}
            onChange={(e) => setSelectedId(e.target.value)}
          >
            {reports.map((r) => (
              <option key={r.id} value={r.id}>
                {r.name} ({r.type} · {r.format} · {r.delivery} · {r.active ? 'Active' : 'Paused'})
              </option>
            ))}
          </select>
        </div>

        {selectedReport && (
          <div
            style={{
              marginTop: 14,
              padding: '14px 16px',
              borderRadius: 11,
              background: '#f4f7fb',
              border: '1px solid #dbe4ef',
              fontSize: 13.5,
              display: 'flex',
              justifyContent: 'space-between',
              alignItems: 'center',
              flexWrap: 'wrap',
              gap: 10,
            }}
          >
            <div>
              <strong>{selectedReport.name}</strong> · Window: last{' '}
              <strong>{selectedReport.params.lastDays}</strong> day(s) · Zone:{' '}
              <code>{selectedReport.timezone}</code>
            </div>
            <ActiveBadge active={selectedReport.active} />
          </div>
        )}

        <div style={{ marginTop: 20 }}>
          <button
            className="btn btn-primary"
            onClick={() => void handleRun()}
            disabled={!selectedId || triggering}
          >
            <Play size={16} />
            {triggering ? 'Queueing...' : 'Trigger Run Now'}
          </button>
        </div>
      </div>

      {activeRun && (
        <div className="card" style={{ maxWidth: 820, marginTop: 22 }}>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 12, flexWrap: 'wrap' }}>
            <div>
              <h2 style={{ margin: 0, fontSize: 19 }}>
                Run #{activeRun.id} — {activeRun.reportName}
              </h2>
              <p style={{ margin: '5px 0 0', fontSize: 13, color: '#60738b' }}>
                Trigger: <strong>{activeRun.trigger}</strong> · Format: <strong>{activeRun.format}</strong> · Delivery: {activeRun.delivery} · Attempt{' '}
                {activeRun.attemptCount}/{activeRun.maxAttempts}
              </p>
            </div>
            <StatusBadge status={activeRun.status} />
          </div>

          <div className="stepper">
            <div className={`step ${queuedClass}`}>
              <Clock size={17} />
              <span>1. Queued</span>
            </div>
            <div className={`step ${runningClass}`}>
              {status === 'RUNNING' ? <Loader2 size={17} className="spin-icon" /> : <Play size={17} />}
              <span>2. Processing</span>
            </div>
            <div className={`step ${finalClass}`}>
              {status === 'FAILED' ? <XCircle size={17} /> : <CheckCircle2 size={17} />}
              <span>{status === 'FAILED' ? '3. Failed' : '3. Ready'}</span>
            </div>
          </div>

          {(activeRun.status === 'QUEUED' || activeRun.status === 'RUNNING') && (
            <div style={{ display: 'flex', alignItems: 'center', gap: 10, marginTop: 18, color: '#1d4ed8', fontSize: 14 }}>
              <div className="spinner" />
              <span>
                {activeRun.status === 'QUEUED'
                  ? 'Waiting for background worker (polling status)...'
                  : 'Streaming query to CSV and delivering artifact...'}
              </span>
            </div>
          )}

          {activeRun.status === 'DONE' && (
            <div className="alert alert-success" style={{ marginTop: 18, marginBottom: 0, justifyContent: 'space-between', flexWrap: 'wrap' }}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
                <CheckCircle2 size={18} />
                <span>
                  Completed with <strong>{activeRun.rowCount ?? 0}</strong> row(s).
                </span>
              </div>
              <div style={{ display: 'flex', gap: 8 }}>
                {activeRun.downloadable && (
                  <button className="btn btn-primary btn-sm" onClick={() => void handleDownload()}>
                    <Download size={14} /> Download {activeRun.format}
                  </button>
                )}
                {activeRun.delivery === 'EMAIL' && (
                  <Link to="/emails" className="btn btn-navy btn-sm">
                    Open Sent Emails
                  </Link>
                )}
                <Link to="/history" className="btn btn-secondary btn-sm">
                  View in History
                </Link>
              </div>
            </div>
          )}

          {activeRun.status === 'FAILED' && (
            <div className="alert alert-error" style={{ marginTop: 18, marginBottom: 0 }}>
              <XCircle size={18} />
              <div>
                <strong>Run failed:</strong> {activeRun.lastError || 'Unknown error'}
              </div>
            </div>
          )}

          {downloadError && (
            <div className="alert alert-error" style={{ marginTop: 12, marginBottom: 0 }}>
              {downloadError}
            </div>
          )}
        </div>
      )}
    </div>
  );
}
