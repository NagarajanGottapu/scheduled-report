import React, { useEffect, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ArrowLeft, CalendarClock, Save } from 'lucide-react';
import { api, ApiError } from '../api/client';
import { ErrorState, LoadingState } from '../components/StateViews';
import type {
  DeliveryType,
  NextRunOccurrence,
  ReportCadence,
  ReportFormat,
  ReportType,
} from '../types';

const WEEKDAYS = ['MON', 'TUE', 'WED', 'THU', 'FRI', 'SAT', 'SUN'];
const TIMEZONES = [
  'Asia/Kolkata',
  'Europe/London',
  'America/New_York',
  'America/Los_Angeles',
  'UTC',
  'Asia/Singapore',
  'Australia/Sydney',
];

export function ReportEditorPage() {
  const { id } = useParams();
  const isEdit = Boolean(id);
  const navigate = useNavigate();

  const [loading, setLoading] = useState(isEdit);
  const [saving, setSaving] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [formError, setFormError] = useState('');
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});

  const [name, setName] = useState('');
  const [type, setType] = useState<ReportType>('SALES_BY_REGION');
  const [lastDays, setLastDays] = useState(7);
  const [limit, setLimit] = useState(50);
  const [region, setRegion] = useState('');
  const [cadence, setCadence] = useState<ReportCadence>('WEEKLY');
  const [days, setDays] = useState<string[]>(['MON']);
  const [dayOfMonth, setDayOfMonth] = useState(1);
  const [runTime, setRunTime] = useState('09:00');
  const [timezone, setTimezone] = useState('Asia/Kolkata');
  const [delivery, setDelivery] = useState<DeliveryType>('EMAIL');
  const [format, setFormat] = useState<ReportFormat>('CSV');
  const [recipientsText, setRecipientsText] = useState('');
  const [active, setActive] = useState(true);

  const [nextRuns, setNextRuns] = useState<NextRunOccurrence[]>([]);
  const [previewError, setPreviewError] = useState('');

  useEffect(() => {
    if (!id) return;
    setLoading(true);
    api
      .getReport(Number(id))
      .then((r) => {
        setName(r.name);
        setType(r.type);
        setLastDays(r.params.lastDays ?? 7);
        setLimit(r.params.limit ?? 50);
        setRegion(r.params.region ?? '');
        setCadence(r.cadence);
        setDays(r.days.length ? r.days : ['MON']);
        setDayOfMonth(r.dayOfMonth ?? 1);
        setRunTime(r.runTime);
        setTimezone(r.timezone);
        setDelivery(r.delivery);
        setFormat(r.format ?? 'CSV');
        setRecipientsText(r.recipients.join(', '));
        setActive(r.active);
      })
      .catch((err) => setLoadError(err instanceof ApiError ? err.message : 'Failed to load report'))
      .finally(() => setLoading(false));
  }, [id]);

  // Live next 5 run times computed by the real backend ScheduleCalculator
  useEffect(() => {
    if (loading) return;
    if (cadence === 'WEEKLY' && days.length === 0) {
      setNextRuns([]);
      setPreviewError('Select at least one weekday to preview occurrences.');
      return;
    }
    const timer = window.setTimeout(() => {
      setPreviewError('');
      api
        .previewNextRuns({
          cadence,
          days: cadence === 'WEEKLY' ? days : undefined,
          dayOfMonth: cadence === 'MONTHLY' ? dayOfMonth : null,
          runTime,
          timezone,
        })
        .then(setNextRuns)
        .catch((err) => {
          setNextRuns([]);
          setPreviewError(err instanceof ApiError ? err.message : 'Invalid schedule settings');
        });
    }, 200);
    return () => window.clearTimeout(timer);
  }, [cadence, days, dayOfMonth, runTime, timezone, loading]);

  const toggleDay = (day: string) => {
    setDays((prev) =>
      prev.includes(day) ? prev.filter((d) => d !== day) : [...prev, day],
    );
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setFormError('');
    setFieldErrors({});
    setSaving(true);

    const recipients = recipientsText
      .split(/[,\n]/)
      .map((s) => s.trim())
      .filter(Boolean);

    const payload = {
      name,
      type,
      params: {
        lastDays: Number(lastDays),
        ...(type === 'TOP_CUSTOMERS' ? { limit: Number(limit) } : {}),
        ...(region.trim() ? { region: region.trim() } : {}),
      },
      cadence,
      days: cadence === 'WEEKLY' ? days : undefined,
      dayOfMonth: cadence === 'MONTHLY' ? Number(dayOfMonth) : null,
      runTime,
      timezone,
      delivery,
      format,
      recipients: delivery === 'EMAIL' ? recipients : undefined,
      active,
    };

    try {
      if (isEdit && id) {
        await api.updateReport(Number(id), payload);
      } else {
        await api.createReport(payload);
      }
      navigate('/');
    } catch (err) {
      if (err instanceof ApiError) {
        setFormError(err.message);
        setFieldErrors(err.fieldErrors);
      } else {
        setFormError('Failed to save report');
      }
    } finally {
      setSaving(false);
    }
  };

  if (loading) return <LoadingState message="Loading report configuration..." />;
  if (loadError) return <ErrorState message={loadError} />;

  return (
    <div>
      <div className="page-header">
        <div>
          <Link to="/" style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 13, color: '#64748b', marginBottom: 6 }}>
            <ArrowLeft size={14} /> Back to Dashboard
          </Link>
          <h1 className="page-title">{isEdit ? 'Edit Report Schedule' : 'New Scheduled Report'}</h1>
          <p className="page-subtitle">
            Configure report parameters, local-timezone cadence, and delivery destination.
          </p>
        </div>
      </div>

      {formError && (
        <div className="alert alert-error" role="alert">
          {formError}
        </div>
      )}

      <div className="editor-grid">
        <form className="card" onSubmit={handleSubmit}>
          <div className="form-grid">
            <div className="form-field full">
              <label htmlFor="report-name">Report Name</label>
              <input
                id="report-name"
                type="text"
                placeholder="e.g., Weekly sales by region"
                value={name}
                onChange={(e) => setName(e.target.value)}
                required
              />
              {fieldErrors.name && <span className="field-error">{fieldErrors.name}</span>}
            </div>

            <div className="form-field">
              <label htmlFor="report-type">Report Type</label>
              <select
                id="report-type"
                value={type}
                onChange={(e) => setType(e.target.value as ReportType)}
              >
                <option value="SALES_BY_REGION">SALES_BY_REGION</option>
                <option value="SALES_BY_PRODUCT">SALES_BY_PRODUCT</option>
                <option value="TOP_CUSTOMERS">TOP_CUSTOMERS</option>
              </select>
            </div>

            <div className="form-field">
              <label htmlFor="last-days">Lookback Window (lastDays)</label>
              <input
                id="last-days"
                type="number"
                min={1}
                max={366}
                value={lastDays}
                onChange={(e) => setLastDays(Number(e.target.value))}
              />
              {fieldErrors['params.lastDays'] && (
                <span className="field-error">{fieldErrors['params.lastDays']}</span>
              )}
            </div>

            {type === 'TOP_CUSTOMERS' && (
              <div className="form-field">
                <label htmlFor="limit">Top N Customers</label>
                <input
                  id="limit"
                  type="number"
                  min={1}
                  max={1000}
                  value={limit}
                  onChange={(e) => setLimit(Number(e.target.value))}
                />
                {fieldErrors['params.limit'] && (
                  <span className="field-error">{fieldErrors['params.limit']}</span>
                )}
              </div>
            )}

            <div className="form-field">
              <label htmlFor="region-filter">Region Filter (optional)</label>
              <select
                id="region-filter"
                value={region}
                onChange={(e) => setRegion(e.target.value)}
              >
                <option value="">All regions</option>
                <option value="APAC">APAC</option>
                <option value="EMEA">EMEA</option>
                <option value="NA">NA</option>
                <option value="LATAM">LATAM</option>
              </select>
            </div>

            <div className="form-field">
              <label htmlFor="cadence">Cadence</label>
              <select
                id="cadence"
                value={cadence}
                onChange={(e) => setCadence(e.target.value as ReportCadence)}
              >
                <option value="DAILY">DAILY</option>
                <option value="WEEKLY">WEEKLY</option>
                <option value="MONTHLY">MONTHLY</option>
              </select>
            </div>

            <div className="form-field">
              <label htmlFor="run-time">Run Time (HH:mm)</label>
              <input
                id="run-time"
                type="time"
                value={runTime}
                onChange={(e) => setRunTime(e.target.value)}
                required
              />
              {fieldErrors.runTime && <span className="field-error">{fieldErrors.runTime}</span>}
            </div>

            {cadence === 'WEEKLY' && (
              <div className="form-field full">
                <label>Days of Week</label>
                <div className="day-chips">
                  {WEEKDAYS.map((d) => (
                    <button
                      type="button"
                      key={d}
                      className={`day-chip ${days.includes(d) ? 'selected' : ''}`}
                      onClick={() => toggleDay(d)}
                    >
                      {d}
                    </button>
                  ))}
                </div>
                {fieldErrors.days && <span className="field-error">{fieldErrors.days}</span>}
              </div>
            )}

            {cadence === 'MONTHLY' && (
              <div className="form-field">
                <label htmlFor="day-of-month">Day of Month (1–28)</label>
                <input
                  id="day-of-month"
                  type="number"
                  min={1}
                  max={28}
                  value={dayOfMonth}
                  onChange={(e) => setDayOfMonth(Number(e.target.value))}
                />
                {fieldErrors.dayOfMonth && (
                  <span className="field-error">{fieldErrors.dayOfMonth}</span>
                )}
              </div>
            )}

            <div className="form-field">
              <label htmlFor="timezone">Timezone (IANA)</label>
              <select
                id="timezone"
                value={timezone}
                onChange={(e) => setTimezone(e.target.value)}
              >
                {TIMEZONES.map((tz) => (
                  <option key={tz} value={tz}>
                    {tz}
                  </option>
                ))}
              </select>
              {fieldErrors.timezone && <span className="field-error">{fieldErrors.timezone}</span>}
            </div>

            <div className="form-field">
              <label htmlFor="delivery">Delivery Mode</label>
              <select
                id="delivery"
                value={delivery}
                onChange={(e) => setDelivery(e.target.value as DeliveryType)}
              >
                <option value="EMAIL">EMAIL (Mailpit / Local Inbox + attachment)</option>
                <option value="STORE">STORE (MinIO / Downloadable artifact)</option>
              </select>
            </div>

            <div className="form-field">
              <label htmlFor="format">Output Format</label>
              <select
                id="format"
                value={format}
                onChange={(e) => setFormat(e.target.value as ReportFormat)}
              >
                <option value="CSV">CSV Spreadsheet (.csv)</option>
                <option value="SVG_CHART">Bar Chart / Graph (.svg + inline in email)</option>
                <option value="HTML_TABLE">Formatted HTML Table (.html)</option>
                <option value="JSON">Structured JSON (.json)</option>
              </select>
            </div>

            {delivery === 'EMAIL' && (
              <div className="form-field full">
                <label htmlFor="recipients">Email Recipients (comma-separated)</label>
                <textarea
                  id="recipients"
                  rows={2}
                  placeholder="lead@example.com, finance@example.com"
                  value={recipientsText}
                  onChange={(e) => setRecipientsText(e.target.value)}
                />
                {fieldErrors.recipients && (
                  <span className="field-error">{fieldErrors.recipients}</span>
                )}
              </div>
            )}

            <div className="form-field full">
              <label style={{ display: 'flex', alignItems: 'center', gap: 10, cursor: 'pointer' }}>
                <input
                  type="checkbox"
                  checked={active}
                  onChange={(e) => setActive(e.target.checked)}
                />
                <span>Active schedule (paused reports never run on schedule, but still allow Run now)</span>
              </label>
            </div>
          </div>

          <div style={{ display: 'flex', gap: 10, marginTop: 22 }}>
            <button type="submit" className="btn btn-primary" disabled={saving}>
              <Save size={16} />
              {saving ? 'Saving...' : isEdit ? 'Save Changes' : 'Create Report'}
            </button>
            <Link to="/" className="btn btn-secondary">
              Cancel
            </Link>
          </div>
        </form>

        <aside className="card editor-preview">
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <CalendarClock size={18} color="#0d9488" />
            <h2 style={{ margin: 0, fontSize: 16 }}>Next 5 Run Times (Live)</h2>
          </div>
          <p style={{ fontSize: 13, color: '#60738b', marginTop: 6 }}>
            Calculated DST-aware on the backend using <code>{timezone}</code> and stored in UTC.
          </p>

          {previewError ? (
            <div className="alert alert-error">{previewError}</div>
          ) : nextRuns.length === 0 ? (
            <div style={{ fontSize: 13, color: '#90a1b7', padding: '14px 0' }}>
              Adjust schedule fields to see upcoming runs.
            </div>
          ) : (
            <div className="next-run-list">
              {nextRuns.map((occ, idx) => (
                <div className="next-run-item" key={occ.utc}>
                  <div className="next-run-index">{idx + 1}</div>
                  <div>
                    <div className="next-run-local">{occ.local}</div>
                    <div className="next-run-utc">{occ.utc}</div>
                  </div>
                </div>
              ))}
            </div>
          )}
        </aside>
      </div>
    </div>
  );
}
