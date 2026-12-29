import http from 'k6/http';
import exec from 'k6/execution';
import { Counter } from 'k6/metrics';

export const options = {
  scenarios: {
    seckill: { executor: 'shared-iterations', vus: 100, iterations: 1000, maxDuration: '5m' },
  },
  thresholds: {
    'http_req_duration{flow:seckill}': ['p(95)<60000', 'p(99)<60000'],
  },
};

const statusCount = new Counter('seckill_status');
const created = new Counter('seckill_created');
const conflict = new Counter('seckill_conflict');
const other = new Counter('seckill_other');
const loginFailures = new Counter('login_failures');
const base = __ENV.API_BASE;

export default function () {
  const index = exec.scenario.iterationInTest;
  const username = `${__ENV.BUYER_PREFIX}${index}`;
  const login = http.post(`${base}/api/auth/login`,
    JSON.stringify({ username, password: __ENV.BUYER_PASSWORD }),
    { headers: { 'Content-Type': 'application/json' }, tags: { flow: 'login' } });
  if (login.status !== 200) {
    loginFailures.add(1);
    return;
  }

  const order = http.post(`${base}/api/orders/seckill`,
    JSON.stringify({ productId: Number(__ENV.PRODUCT_ID) }),
    {
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${login.json('accessToken')}`,
      },
      tags: { flow: 'seckill' },
    });
  statusCount.add(1, { status: String(order.status) });
  if (order.status === 201) created.add(1);
  else if (order.status === 409) conflict.add(1);
  else other.add(1);
}
