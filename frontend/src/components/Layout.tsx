import React, { useState } from 'react';
import { NavLink, Outlet } from 'react-router-dom';
import {
  CalendarClock,
  History,
  LayoutDashboard,
  LogOut,
  Mail,
  Menu,
  Play,
  PlusCircle,
  X,
} from 'lucide-react';
import type { UserProfile } from '../types';

interface LayoutProps {
  user: UserProfile;
  onLogout: () => void;
}

export function Layout({ user, onLogout }: LayoutProps) {
  const [drawerOpen, setDrawerOpen] = useState(false);
  const canEdit = user.role === 'ADMIN' || user.role === 'MANAGER';
  const initials = (user.displayName || user.username)
    .split(' ')
    .map((s) => s[0])
    .join('')
    .slice(0, 2)
    .toUpperCase();

  const navItems = [
    { to: '/', label: 'Dashboard', icon: LayoutDashboard, end: true },
    ...(canEdit ? [{ to: '/reports/new', label: 'Report Editor', icon: PlusCircle, end: false }] : []),
    ...(canEdit ? [{ to: '/run-now', label: 'Run Now', icon: Play, end: false }] : []),
    { to: '/history', label: 'Run History & DLQ', icon: History, end: false },
    ...(canEdit ? [{ to: '/emails', label: 'Sent Emails', icon: Mail, end: false }] : []),
  ];

  return (
    <div className="app-shell">
      <header className="mobile-header">
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <CalendarClock size={20} color="#5eead4" />
          <strong>Scheduled Report</strong>
        </div>
        <button
          className="btn btn-sm"
          style={{ background: 'transparent', color: '#fff' }}
          aria-label="Toggle menu"
          onClick={() => setDrawerOpen((v) => !v)}
        >
          {drawerOpen ? <X size={20} /> : <Menu size={20} />}
        </button>
      </header>

      {drawerOpen && (
        <div className="sidebar-backdrop" onClick={() => setDrawerOpen(false)} />
      )}

      <aside className={`sidebar ${drawerOpen ? 'open' : ''}`}>
        <div className="brand">
          <div className="brand-mark">
            <CalendarClock size={20} />
          </div>
          <div>
            <div className="brand-title">Scheduled Report</div>
            <div className="brand-sub">Growfin Capstone 05</div>
          </div>
        </div>

        <div className="nav-section-label">Workspace</div>
        <nav className="nav-list">
          {navItems.map(({ to, label, icon: Icon, end }) => (
            <NavLink
              key={to}
              to={to}
              end={end}
              className={({ isActive }) => `nav-link ${isActive ? 'active' : ''}`}
              onClick={() => setDrawerOpen(false)}
            >
              <Icon size={17} />
              <span>{label}</span>
            </NavLink>
          ))}
        </nav>

        <div className="sidebar-footer">
          <div className="user-card">
            <div className="user-avatar">{initials}</div>
            <div style={{ minWidth: 0 }}>
              <div className="user-name">{user.displayName}</div>
              <div className="user-meta">
                {user.role} · {user.timezone}
              </div>
            </div>
          </div>
          <button className="logout-btn" onClick={onLogout}>
            <LogOut size={15} />
            Sign out
          </button>
        </div>
      </aside>

      <main className="main-area">
        <div className="content">
          <Outlet />
        </div>
      </main>
    </div>
  );
}
