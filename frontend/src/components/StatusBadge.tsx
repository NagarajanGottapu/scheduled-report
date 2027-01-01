import React from 'react';
import type { RunStatus } from '../types';

export function StatusBadge({ status }: { status: RunStatus }) {
  const cls =
    status === 'DONE'
      ? 'badge-done'
      : status === 'FAILED'
        ? 'badge-failed'
        : status === 'RUNNING'
          ? 'badge-running'
          : 'badge-queued';

  const pulse = status === 'RUNNING' || status === 'QUEUED';

  return (
    <span className={`badge ${cls}`}>
      <span className={`badge-dot ${pulse ? 'pulse' : ''}`} />
      {status}
    </span>
  );
}

export function ActiveBadge({ active }: { active: boolean }) {
  return (
    <span className={`badge ${active ? 'badge-active' : 'badge-neutral'}`}>
      <span className="badge-dot" />
      {active ? 'Active' : 'Paused'}
    </span>
  );
}
