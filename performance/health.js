import http from 'k6/http';
import exec from 'k6/execution';

const { url } = JSON.parse(open('./plan.json'));
export const options = { vus: 1, iterations: 1, maxRedirects: 0 };

export default function () {
    const response = http.get(url, { timeout: '5s', redirects: 0 });
    if (response.status !== 200) {
        exec.test.abort('Health probe failed: ' + (response.status || 'connection error'));
    }
    let status;
    try {
        status = response.json('status');
    } catch (_) {
        exec.test.abort('Expected a JSON health response.');
    }
    if (status !== 'UP') exec.test.abort('Application health is not UP.');
}
