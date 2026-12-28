import React from 'react';
import { AlertCircle, Inbox } from 'lucide-react';

export function LoadingState({ message = 'Loading...' }: { message?: string }) {
  return (
    <div className="state-box" role="status">
      <div className="spinner" aria-hidden="true" />
      <div>{message}</div>
    </div>
  );
}

export function ErrorState({
  message,
  onRetry,
}: {
  message: string;
  onRetry?: () => void;
}) {
  return (
    <div className="state-box" role="alert">
      <AlertCircle size={28} color="#dc2626" />
      <div style={{ color: '#b91c1c', fontWeight: 600 }}>{message}</div>
      {onRetry && (
        <button className="btn btn-secondary btn-sm" onClick={onRetry}>
          Try again
        </button>
      )}
    </div>
  );
}

export function EmptyState({
  title,
  description,
  action,
}: {
  title: string;
  description: string;
  action?: React.ReactNode;
}) {
  return (
    <div className="state-box">
      <Inbox size={28} color="#94a3b8" />
      <div style={{ fontWeight: 600, color: '#334155' }}>{title}</div>
      <div style={{ fontSize: 13 }}>{description}</div>
      {action}
    </div>
  );
}
