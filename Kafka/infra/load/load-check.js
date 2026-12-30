import http from 'k6/http';
import exec from 'k6/execution';
import { check } from 'k6';

export const options = {
  scenarios: {
    burst: {
      executor: 'constant-arrival-rate',
      rate: 500,
      timeUnit: '1s',
      duration: '2s',
      preAllocatedVUs: 1000,
      maxVUs: 1000,
    },
  },
};

export default function () {
  const runId = (__ENV.LOAD_RUN_ID || '0001').padStart(4, '0');
  const sequence = runId + exec.scenario.iterationInTest.toString(16).padStart(8, '0');
  const orderId = `d981bf72-1d83-48f9-8000-${sequence}`;
  const port = exec.scenario.iterationInTest % 2 === 0 ? 8080 : 8081;
  const response = http.post(`http://host.docker.internal:${port}/orders`, JSON.stringify({
    orderId,
    customerId: __ENV.LOAD_LABEL || 'load-check',
    amount: 1,
    currency: 'USD',
  }), { headers: { 'Content-Type': 'application/json' } });

  check(response, { 'accepted': (result) => result.status === 202 });
}
