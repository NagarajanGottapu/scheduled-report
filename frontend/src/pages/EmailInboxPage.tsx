import React, { useCallback, useEffect, useState } from 'react';
import { Download, Mail, RefreshCw } from 'lucide-react';
import { api, ApiError } from '../api/client';
import { EmptyState, ErrorState, LoadingState } from '../components/StateViews';
import type { EmailInboxResponse, SentEmail, UserProfile } from '../types';

export function EmailInboxPage({ user }: { user: UserProfile }) {
  const [data, setData] = useState<EmailInboxResponse | null>(null);
  const [selected, setSelected] = useState<SentEmail | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');

  const canAccess = user.role === 'ADMIN' || user.role === 'MANAGER';

  const load = useCallback(async () => {
    if (!canAccess) {
      setLoading(false);
      return;
    }
    setLoading(true);
    setError('');
    try {
      const res = await api.listSentEmails();
      setData(res);
      if (res.emails.length > 0 && !selected) {
        setSelected(res.emails[0]);
      } else if (selected) {
        const refreshed = res.emails.find((e) => e.id === selected.id);
        setSelected(refreshed || res.emails[0] || null);
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to load sent emails');
    } finally {
      setLoading(false);
    }
  }, [canAccess, selected]);

  useEffect(() => {
    void load();
  }, [canAccess]);

  if (!canAccess) {
    return (
      <div className="card">
        <ErrorState message="Access denied: Sent Emails is available to ADMIN and MANAGER roles only." />
      </div>
    );
  }

  const handleDownloadMock = async (email: SentEmail) => {
    try {
      await api.downloadEmailAttachment(email.id, email.attachmentFilename);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to download attachment');
    }
  };

  const handleDownloadRun = async (runId: number) => {
    try {
      await api.downloadRunCsv(runId);
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Failed to download report artifact');
    }
  };

  return (
    <div>
      <div className="page-header">
        <div>
          <h1 className="page-title">Sent Emails</h1>
          <p className="page-subtitle">
            {data?.mode === 'smtp'
              ? 'Real email delivery log pulled directly from PostgreSQL (ADMIN & MANAGER only).'
              : 'Preview delivered report emails, inline SVG charts, HTML tables, and downloadable attachments.'}
          </p>
        </div>
        <button className="btn btn-secondary" onClick={() => void load()}>
          <RefreshCw size={15} />
          Refresh
        </button>
      </div>

      {data?.mode === 'smtp' && (
        <div className="alert" style={{ background: '#eff6ff', color: '#1d4ed8', border: '1px solid #bfdbfe' }}>
          <Mail size={18} />
          <div>
            Running in <strong>SMTP mode</strong> (provider: <code>{data.provider}</code>). Showing latest delivered
            email runs from PostgreSQL below (use <strong>Mailpit</strong> at <code>http://localhost:8025</code> for
            raw MIME preview in local SMTP mode).
          </div>
        </div>
      )}

      {loading ? (
        <div className="card">
          <LoadingState message="Loading sent emails..." />
        </div>
      ) : error ? (
        <div className="card">
          <ErrorState message={error} onRetry={() => void load()} />
        </div>
      ) : data?.mode === 'smtp' ? (
        !data.history || data.history.length === 0 ? (
          <div className="card">
            <EmptyState
              title="No sent emails recorded yet"
              description="Run an EMAIL-delivery report from Run Now (or wait for a schedule) to see delivered email history here."
            />
          </div>
        ) : (
          <div className="card" style={{ padding: 0, overflow: 'hidden' }}>
            <div className="table-wrap">
              <table>
                <thead>
                  <tr>
                    <th>Run</th>
                    <th>Report</th>
                    <th>Trigger</th>
                    <th>Format</th>
                    <th>Recipients</th>
                    <th>Rows</th>
                    <th>Sent At (UTC)</th>
                    <th style={{ textAlign: 'right' }}>Artifact</th>
                  </tr>
                </thead>
                <tbody>
                  {data.history.map((item) => (
                    <tr key={item.runId}>
                      <td className="mono" style={{ fontSize: 13 }}>#{item.runId}</td>
                      <td>
                        <div style={{ fontWeight: 600 }}>{item.reportName}</div>
                        <div style={{ fontSize: 11.5, color: '#60738b' }}>Report #{item.reportId}</div>
                      </td>
                      <td>
                        <span className="badge badge-neutral">{item.trigger}</span>
                      </td>
                      <td>
                        <span className="badge badge-active">{item.format}</span>
                      </td>
                      <td style={{ fontSize: 13 }}>{item.recipients.join(', ')}</td>
                      <td>{item.rowCount ?? '—'}</td>
                      <td className="mono" style={{ fontSize: 12.5, whiteSpace: 'nowrap' }}>
                        {item.emailSentAt.replace('T', ' ').slice(0, 19)}
                      </td>
                      <td style={{ textAlign: 'right' }}>
                        {item.downloadable ? (
                          <button
                            className="btn btn-secondary btn-sm"
                            onClick={() => void handleDownloadRun(item.runId)}
                          >
                            <Download size={13} /> {item.format}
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
          </div>
        )
      ) : !data || data.emails.length === 0 ? (
        <div className="card">
          <EmptyState
            title="No sent emails yet"
            description="Run an EMAIL-delivery report from Run Now (or wait for a schedule) to inspect the rendered email and attachment here."
          />
        </div>
      ) : (
        <div className="editor-grid">
          <div className="card" style={{ padding: 0, overflow: 'hidden' }}>
            <div style={{ padding: '14px 18px', borderBottom: '1px solid #e2e8f0', fontWeight: 700, fontSize: 13 }}>
              {data.emails.length} Delivered Message(s) · Local Mock Inbox
            </div>
            <div>
              {data.emails.map((email) => {
                const isActive = selected?.id === email.id;
                return (
                  <button
                    key={email.id}
                    type="button"
                    onClick={() => setSelected(email)}
                    style={{
                      width: '100%',
                      textAlign: 'left',
                      padding: '14px 18px',
                      border: 'none',
                      borderBottom: '1px solid #f1f5f9',
                      background: isActive ? '#f0fdfa' : '#fff',
                      cursor: 'pointer',
                      boxShadow: isActive ? 'inset 3px 0 0 #0d9488' : 'none',
                    }}
                  >
                    <div style={{ fontWeight: 600, fontSize: 13.5, color: '#0b223d' }}>
                      {email.subject}
                    </div>
                    <div style={{ fontSize: 12, color: '#60738b', marginTop: 4 }}>
                      To: {email.recipients.join(', ')}
                    </div>
                    <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 11, color: '#90a1b7', marginTop: 6 }}>
                      <span>{email.attachmentFilename}</span>
                      <span>{email.sentAt.replace('T', ' ').slice(0, 19)} UTC</span>
                    </div>
                  </button>
                );
              })}
            </div>
          </div>

          <div className="card" style={{ padding: 0, overflow: 'hidden' }}>
            {selected ? (
              <>
                <div style={{ padding: '16px 20px', borderBottom: '1px solid #e2e8f0', display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 12, flexWrap: 'wrap' }}>
                  <div>
                    <div style={{ fontWeight: 700, fontSize: 15, color: '#0b223d' }}>{selected.subject}</div>
                    <div style={{ fontSize: 12, color: '#60738b', marginTop: 3 }}>
                      To: <strong>{selected.recipients.join(', ')}</strong> · Attachment: <code>{selected.attachmentFilename}</code> ({(selected.attachmentSizeBytes / 1024).toFixed(1)} KB)
                    </div>
                  </div>
                  <button className="btn btn-primary btn-sm" onClick={() => void handleDownloadMock(selected)}>
                    <Download size={14} /> Download Attachment
                  </button>
                </div>
                <iframe
                  title={`Email preview ${selected.id}`}
                  sandbox=""
                  srcDoc={selected.htmlBody}
                  style={{ width: '100%', height: 540, border: 'none', background: '#f4f7fb' }}
                />
              </>
            ) : (
              <div className="state-box">Select an email to preview.</div>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
