import { test, afterEach } from 'node:test';
import assert from 'node:assert/strict';
import worker from './worker.mjs';

const originalFetch = globalThis.fetch;
afterEach(() => { globalThis.fetch = originalFetch; });
const env = { DEVICE_TOKEN: 'd'.repeat(40), GEMINI_API_KEY: 'secret-fictif' };
const request = (auth = env.DEVICE_TOKEN, path = '/v1/live-token', method = 'POST') =>
  new Request('https://relay.example' + path, { method, headers: { Authorization: `Bearer ${auth}` } });

test('refuse sans secret configuré et sans authentification', async () => {
  assert.equal((await worker.fetch(request(), {})).status, 503);
  assert.equal((await worker.fetch(request('incorrect'), env)).status, 401);
  assert.equal((await worker.fetch(request('', '/v1/live-token', 'GET'), env)).status, 404);
});

test('délivre un jeton à usage unique sans transmettre la clé au téléphone', async () => {
  let calls = 0;
  globalThis.fetch = async (url, options) => {
    calls++;
    assert.equal(url, 'https://generativelanguage.googleapis.com/v1beta/auth_tokens');
    assert.equal(options.headers['x-goog-api-key'], env.GEMINI_API_KEY);
    assert.equal(options.redirect, 'error');
    const payload = JSON.parse(options.body);
    assert.equal(payload.uses, 1);
    assert.ok(Date.parse(payload.newSessionExpireTime) - Date.now() <= 60_000);
    return Response.json({ name: 'auth_tokens/exemple' });
  };
  const response = await worker.fetch(request(), env);
  assert.equal(calls, 1);
  assert.equal(response.status, 200);
  assert.equal(response.headers.get('cache-control'), 'no-store');
  const text = await response.text();
  assert.equal(JSON.parse(text).token, 'auth_tokens/exemple');
  assert.ok(!text.includes(env.GEMINI_API_KEY));
});

test('ne divulgue ni contenu fournisseur ni exception', async () => {
  globalThis.fetch = async () => new Response('secret-fictif', { status: 403 });
  let response = await worker.fetch(request(), env);
  assert.equal(response.status, 502);
  assert.ok(!(await response.text()).includes('secret-fictif'));
  globalThis.fetch = async () => { throw new Error('secret-fictif'); };
  response = await worker.fetch(request(), env);
  assert.equal(response.status, 502);
  assert.ok(!(await response.text()).includes('secret-fictif'));
});

test('refuse un jeton fournisseur mal formé', async () => {
  globalThis.fetch = async () => Response.json({ name: 'non-valide' });
  assert.equal((await worker.fetch(request(), env)).status, 502);
});
