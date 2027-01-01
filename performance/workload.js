import http from 'k6/http';
import exec from 'k6/execution';
import { Counter, Rate, Trend } from 'k6/metrics';

// The runner mounts only this run's inputs, never the credential store.
const plan = JSON.parse(open('./plan.json'));
const { mode, vus, duration, capacity, event, url } = plan;
const smoke = mode === 'smoke';
const race = mode === 'capacity';
const registering = smoke || race || mode === 'register';
const once = race || smoke;
const scenario = once
    ? { executor: 'per-vu-iterations', vus, iterations: 1, maxDuration: duration }
    : { executor: 'constant-vus', vus, duration };

const failures = new Rate('unexpected_responses');
const latency = new Trend('workload_latency', true);
const requests = new Counter('workload_requests');
const successes = new Counter('registration_successes');
const conflicts = new Counter('capacity_rejections');
const successRate = new Rate('registration_success_rate');
const rejectionRate = new Rate('expected_rejection_rate');
const registerLatency = new Trend('registration_latency', true);
const created = http.expectedStatuses(201);
const limited = http.expectedStatuses(201, 409);
const ok = http.expectedStatuses(200);
const removed = http.expectedStatuses(204);

const thresholds = {
    http_req_failed: ['rate==0'],
    unexpected_responses: ['rate==0'],
    workload_requests: ['count>0'],
    workload_latency: ['p(95)<1000'],
};
if (once) {
    thresholds.registration_successes = ['count==' + capacity];
    thresholds.capacity_rejections = ['count==' + (vus - capacity)];
    thresholds.iterations = ['count==' + vus];
} else if (registering) {
    thresholds.registration_successes = ['count>0'];
    thresholds.registration_latency = ['p(95)<1000'];
}

export const options = {
    scenarios: { workload: { ...scenario, gracefulStop: '25s' } },
    thresholds,
    maxRedirects: 0,
    systemTags: ['name', 'method', 'status', 'scenario', 'expected_response'],
    summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)'],
};

function params(actor, name, responseCallback) {
    if (!actor || actor.exp <= Date.now() / 1000 + 10) {
        exec.test.abort('Access token missing or near expiry. Refresh the credentials.');
    }
    return {
        headers: { Authorization: 'Bearer ' + actor.token, 'Content-Type': 'application/json' },
        tags: { name },
        timeout: '10s',
        responseCallback,
    };
}

function field(response, key) {
    try {
        return response.json(key);
    } catch (_) {
        return undefined;
    }
}

function record(response, valid) {
    failures.add(!valid);
    requests.add(1);
    latency.add(response.timings.duration);
    if (response.status === 401 || response.status === 403) {
        exec.test.abort('Authentication or authorization failed. Check access tokens and roles.');
    }
}

export default function () {
    if (!registering || smoke) {
        const read = http.get(url, params(plan.reader, 'event.details', ok));
        record(read, read.status === 200 && field(read, 'id') === event && field(read, 'status') === 'OPEN');
        if (!registering) return;
    }

    const actor = plan.participants[exec.vu.idInTest - 1];
    const response = http.post(url + '/registrations', JSON.stringify({ participantId: actor.sub }),
        params(actor, 'registration.create', race ? limited : created));
    const id = field(response, 'id');
    const success = response.status === 201 && typeof id === 'string'
        && /^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(id);
    const rejected = race && response.status === 409 && field(response, 'reason') === 'CAPACITY_REACHED';
    successes.add(success ? 1 : 0);
    conflicts.add(rejected ? 1 : 0);
    successRate.add(success);
    rejectionRate.add(rejected);
    registerLatency.add(response.timings.duration);
    record(response, success || rejected);

    // Only cancel the registration made by this iteration. Keep history intact.
    if (!once) {
        if (!success) exec.test.abort('Unexpected registration result. Stopping the cycle.');
        const reset = http.del(url + '/registrations/' + id, null,
            params(actor, 'registration.cancel', removed));
        record(reset, reset.status === 204);
        if (reset.status !== 204) exec.test.abort('Unable to release the registered seat.');
    }
}
