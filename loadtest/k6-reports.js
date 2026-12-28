import http from 'k6/http';
import { check, sleep } from 'k6';

// k6 load test targeting /api/reports and filtered /api/runs over 100k+ seeded rows.
// Usage:
//   BASE_URL=http://localhost:8080 USERNAME=admin PASSWORD=change_me_admin_pass k6 run loadtest/k6-reports.js

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const USERNAME = __ENV.USERNAME || 'admin';
const PASSWORD = __ENV.PASSWORD || 'change_me_admin_pass';

export const options = {
  stages: [
    { duration: '15s', target: 10 },
    { duration: '30s', target: 25 },
    { duration: '15s', target: 0 },
  ],
  thresholds: {
    http_req_failed: ['rate<0.01'],
    'http_req_duration{endpoint:runs_filtered}': ['p(95)<200'],
    'http_req_duration{endpoint:reports_list}': ['p(95)<150'],
  },
};

export function setup() {
  const res = http.post(
    `${BASE_URL}/api/auth/login`,
    JSON.stringify({ username: USERNAME, password: PASSWORD }),
    { headers: { 'Content-Type': 'application/json' } },
  );
  check(res, { 'login succeeded': (r) => r.status === 200 });
  return { token: res.json('token') };
}

export default function (data) {
  const headers = { Authorization: `Bearer ${data.token}` };

  const reportsRes = http.get(`${BASE_URL}/api/reports?page=0&size=20`, {
    headers,
    tags: { endpoint: 'reports_list' },
  });
  check(reportsRes, { 'reports 200': (r) => r.status === 200 });

  const runsRes = http.get(
    `${BASE_URL}/api/runs?trigger=SCHEDULED&status=DONE&page=0&size=20`,
    { headers, tags: { endpoint: 'runs_filtered' } },
  );
  check(runsRes, { 'runs filtered 200': (r) => r.status === 200 });

  sleep(0.3);
}
