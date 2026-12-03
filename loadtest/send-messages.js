// k6 load test for chat-service's send-message path.
//
//   k6 run loadtest/send-messages.js                              smoke test (default)
//   k6 run -e SCENARIO=baseline loadtest/send-messages.js         steady light load
//   k6 run -e SCENARIO=ramp loadtest/send-messages.js             increase the load step by step to find the limit
//   k6 run -e SCENARIO=ramp -e CHANNELS=1 loadtest/send-messages.js    same load, all into ONE channel
//   k6 run -e SCENARIO=stress loadtest/send-messages.js           climb to 2,000 per second
//
// chat-service must run with the dev profile (the script gets its tokens from /dev/token).

import http from 'k6/http';
import { check, fail } from 'k6';
import { Counter, Trend } from 'k6/metrics';

// Back-pressure: sends the service rejected with 503, and the latency of the sends it accepted.
const sendsShed = new Counter('sends_shed');
const sendAcceptedDuration = new Trend('send_accepted_duration', true);

const BASE = __ENV.BASE || 'http://localhost:8181';
const CHANNELS = parseInt(__ENV.CHANNELS || '50');      // how many channels the messages are spread over
const SCENARIO = __ENV.SCENARIO || 'smoke';
const JSON_HEADERS = { 'Content-Type': 'application/json' };

// "Arrival rate" scenarios send a fixed number of requests per second, whether or not chat-service keeps up.
// That is how real users behave, and it is what exposes the limit: when chat-service falls behind, latency climbs.
const scenarios = {
  smoke: {
    executor: 'constant-vus', vus: 1, duration: '30s',
  },
  baseline: {
    executor: 'constant-arrival-rate', rate: 20, timeUnit: '1s', duration: '2m',
    preAllocatedVUs: 20, maxVUs: 100,
  },
  ramp: {
    executor: 'ramping-arrival-rate', startRate: 20, timeUnit: '1s',
    preAllocatedVUs: 100, maxVUs: 1000,
    stages: [
      { target: 50, duration: '1m' },
      { target: 100, duration: '1m' },
      { target: 200, duration: '1m' },
      { target: 300, duration: '1m' },
      { target: 400, duration: '1m' },
    ],
  },
  // Keeps climbing far past 400/s, to find the point where latency or errors finally rise.
  stress: {
    executor: 'ramping-arrival-rate', startRate: 200, timeUnit: '1s',
    preAllocatedVUs: 300, maxVUs: 3000,
    stages: [
      { target: 400, duration: '30s' },
      { target: 800, duration: '1m' },
      { target: 1200, duration: '1m' },
      { target: 1600, duration: '1m' },
      { target: 2000, duration: '1m' },
    ],
  },
};

if (!scenarios[SCENARIO]) {
  throw new Error(`Unknown SCENARIO "${SCENARIO}". Use smoke, baseline, ramp or stress.`);
}

export const options = {
  scenarios: { [SCENARIO]: scenarios[SCENARIO] },
  // The run is marked as failed when these are not met.
  thresholds: {
    http_req_failed: ['rate<0.01'],                    // fewer than 1% errors (a 503 "shed" does not count)
    send_accepted_duration: ['p(95)<300'],             // 95% of ACCEPTED sends faster than 300 ms
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

function token(subject, roles) {
  const res = http.post(`${BASE}/dev/token`, JSON.stringify({ subject, roles }), { headers: JSON_HEADERS });
  if (res.status !== 200) {
    fail(`Could not get a token (${res.status}). Is chat-service running with --spring.profiles.active=dev?`);
  }
  return res.json('accessToken');
}

function uuidv4() {
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (c) => {
    const r = (Math.random() * 16) | 0;
    return (c === 'x' ? r : (r & 0x3) | 0x8).toString(16);
  });
}

// Runs once before the load: create the channels, each with the same test customer in it.
export function setup() {
  const service = token('k6-service', ['SERVICE']);
  const auth = { headers: { ...JSON_HEADERS, Authorization: `Bearer ${service}` } };
  const channels = [];
  for (let i = 0; i < CHANNELS; i++) {
    const res = http.post(`${BASE}/v1/channels`, JSON.stringify({
      experienceId: 'load-test',                      // an experience without a bot
      initialMembers: [{ participantId: 'k6-customer', role: 'CUSTOMER' }],
    }), auth);
    if (res.status !== 201) {
      fail(`Could not create channel ${i}: ${res.status} ${res.body}`);
    }
    channels.push(res.json('id'));
  }
  console.log(`setup: ${channels.length} channels created (ids ${channels[0]}..${channels[channels.length - 1]})`);
  return { channels, customer: token('k6-customer', []) };
}

// Runs for every simulated request: send one message; every tenth time also read the history.
export default function (data) {
  const channel = data.channels[Math.floor(Math.random() * data.channels.length)];
  const auth = { ...JSON_HEADERS, Authorization: `Bearer ${data.customer}` };

  const send = http.post(`${BASE}/v1/channels/${channel}/events`, JSON.stringify({
    eventId: uuidv4(),
    type: 'MESSAGE',
    payload: { text: 'load test message' },
  }), {
    headers: auth,
    tags: { name: 'send' },
    responseCallback: http.expectedStatuses(201, 503),   // 503 = shed by back-pressure, not an error
  });
  if (send.status === 503) {
    sendsShed.add(1);
    return;                                              // a real client would retry after Retry-After
  }
  sendAcceptedDuration.add(send.timings.duration);
  check(send, { 'send is 201': (r) => r.status === 201 });

  if (Math.random() < 0.1) {
    const history = http.get(`${BASE}/v1/channels/${channel}/events?limit=20`,
      { headers: auth, tags: { name: 'history' } });
    check(history, { 'history is 200': (r) => r.status === 200 });
  }
}
