import React, { useState } from 'react';
import { useNavigate } from 'react-router-dom';
import {
  CalendarClock,
  Globe2,
  Lock,
  MailCheck,
  ShieldCheck,
} from 'lucide-react';
import { api, ApiError } from '../api/client';
import type { UserProfile } from '../types';

export function LoginPage({ onLogin }: { onLogin: (user: UserProfile) => void }) {
  const navigate = useNavigate();
  const [username, setUsername] = useState('admin');
  const [password, setPassword] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      const session = await api.login(username, password);
      onLogin(session.user);
      navigate('/', { replace: true });
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Unable to sign in');
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="login-page">
      <section className="login-hero">
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <div className="brand-mark">
            <CalendarClock size={20} />
          </div>
          <div>
            <div style={{ fontWeight: 700, fontSize: 16 }}>Growfin · Scheduled Report</div>
            <div style={{ fontSize: 12, color: '#8ba3c1' }}>Automated Revenue Reporting</div>
          </div>
        </div>

        <div>
          <h1 className="login-hero-title">
            Reports delivered on time, in every timezone.
          </h1>
          <p className="login-hero-sub">
            Schedule daily, weekly, or monthly sales summaries across India, the UK, and the US
            with DST-aware accuracy, multi-instance locking, and instant on-demand execution.
          </p>

          <div className="hero-features">
            <div className="hero-feature">
              <Globe2 size={18} color="#5eead4" />
              <span>DST-aware schedules for IST, GMT/BST, and EST/EDT</span>
            </div>
            <div className="hero-feature">
              <MailCheck size={18} color="#5eead4" />
              <span>Streamed CSV artifacts to MinIO &amp; HTML summaries via Mailpit</span>
            </div>
            <div className="hero-feature">
              <ShieldCheck size={18} color="#5eead4" />
              <span>Outbox-backed RabbitMQ delivery with DLQ replay</span>
            </div>
          </div>
        </div>

        <div style={{ fontSize: 12, color: '#708aa8' }}>
          Intern Capstone · Project 05 · Spring Boot 3 + React 18
        </div>
      </section>

      <section className="login-panel">
        <div className="login-card">
          <div style={{ marginBottom: 24 }}>
            <h2 style={{ margin: 0, fontSize: 24, color: '#061426', letterSpacing: '-0.02em' }}>
              Welcome back
            </h2>
            <p style={{ margin: '6px 0 0', fontSize: 14, color: '#60738b' }}>
              Sign in to manage schedules and inspect run history.
            </p>
          </div>

          {error && (
            <div className="alert alert-error" role="alert">
              <Lock size={16} />
              <span>{error}</span>
            </div>
          )}

          <form onSubmit={handleSubmit} style={{ display: 'flex', flexDirection: 'column', gap: 16 }}>
            <div className="form-field">
              <label htmlFor="username">Username</label>
              <input
                id="username"
                type="text"
                autoComplete="username"
                value={username}
                onChange={(e) => setUsername(e.target.value)}
                required
              />
            </div>

            <div className="form-field">
              <label htmlFor="password">Password</label>
              <input
                id="password"
                type="password"
                autoComplete="current-password"
                placeholder="Enter your password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
              />
            </div>

            <button
              type="submit"
              className="btn btn-primary"
              disabled={loading}
              style={{ width: '100%', padding: '11px 16px', marginTop: 4 }}
            >
              {loading ? 'Signing in...' : 'Sign in to workspace'}
            </button>
          </form>

          <div
            style={{
              marginTop: 22,
              paddingTop: 16,
              borderTop: '1px solid #e9eff7',
              fontSize: 12,
              color: '#60738b',
              lineHeight: 1.55,
            }}
          >
            Demo accounts: <code>admin</code>, <code>manager</code>, <code>viewer</code>.
            Configure passwords via <code>.env</code> (see <code>.env.example</code>).
          </div>
        </div>
      </section>
    </div>
  );
}
