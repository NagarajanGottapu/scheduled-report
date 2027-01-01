import React, { useEffect, useState } from 'react';
import { Navigate, Route, Routes } from 'react-router-dom';
import { authStorage, setUnauthorizedHandler } from './api/client';
import { Layout } from './components/Layout';
import { DashboardPage } from './pages/DashboardPage';
import { EmailInboxPage } from './pages/EmailInboxPage';
import { LoginPage } from './pages/LoginPage';
import { ReportEditorPage } from './pages/ReportEditorPage';
import { RunHistoryPage } from './pages/RunHistoryPage';
import { RunNowPage } from './pages/RunNowPage';
import type { UserProfile } from './types';

export default function App() {
  const [user, setUser] = useState<UserProfile | null>(() => {
    return authStorage.getToken() ? authStorage.getUser() : null;
  });

  useEffect(() => {
    setUnauthorizedHandler(() => {
      setUser(null);
    });
    return () => setUnauthorizedHandler(null);
  }, []);

  const handleLogout = () => {
    authStorage.clear();
    setUser(null);
  };

  if (!user) {
    return (
      <Routes>
        <Route path="/login" element={<LoginPage onLogin={setUser} />} />
        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes>
    );
  }

  return (
    <Routes>
      <Route element={<Layout user={user} onLogout={handleLogout} />}>
        <Route index element={<DashboardPage user={user} />} />
        <Route path="/reports/new" element={<ReportEditorPage />} />
        <Route path="/reports/:id/edit" element={<ReportEditorPage />} />
        <Route path="/run-now" element={<RunNowPage />} />
        <Route path="/run-now/:id" element={<RunNowPage />} />
        <Route path="/history" element={<RunHistoryPage user={user} />} />
        <Route path="/emails" element={<EmailInboxPage user={user} />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}
