/** Relais séparé, non déployé : ne reçoit jamais l'audio ni les conversations. */
const GOOGLE_TOKEN_URL = 'https://generativelanguage.googleapis.com/v1beta/auth_tokens';
const headers = { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff' };
const json = (body, status = 200) => new Response(JSON.stringify(body), { status, headers });

async function equalSecret(a, b) {
  const encoder = new TextEncoder();
  const [left, right] = await Promise.all([
    crypto.subtle.digest('SHA-256', encoder.encode(a)),
    crypto.subtle.digest('SHA-256', encoder.encode(b))
  ]);
  const x = new Uint8Array(left), y = new Uint8Array(right);
  let difference = 0;
  for (let i = 0; i < x.length; i++) difference |= x[i] ^ y[i];
  return difference === 0;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname !== '/v1/live-token' || request.method !== 'POST') return json({ error: 'Route inconnue.' }, 404);
    // Ces deux valeurs doivent être des secrets du fournisseur, jamais dans le dépôt.
    if (typeof env.DEVICE_TOKEN !== 'string' || env.DEVICE_TOKEN.length < 32 ||
        typeof env.GEMINI_API_KEY !== 'string' || !env.GEMINI_API_KEY) {
      return json({ error: 'Service non configuré.' }, 503);
    }
    const authorization = request.headers.get('authorization') || '';
    const presented = authorization.startsWith('Bearer ') ? authorization.slice(7) : '';
    if (presented.length > 512 || !await equalSecret(presented, env.DEVICE_TOKEN)) {
      return json({ error: 'Accès refusé.' }, 401);
    }

    const now = Date.now();
    const payload = {
      uses: 1,
      expireTime: new Date(now + 30 * 60_000).toISOString(),
      newSessionExpireTime: new Date(now + 60_000).toISOString()
    };
    try {
      const upstream = await fetch(GOOGLE_TOKEN_URL, {
        method: 'POST', redirect: 'error',
        headers: { 'Content-Type': 'application/json', 'x-goog-api-key': env.GEMINI_API_KEY },
        body: JSON.stringify(payload)
      });
      if (!upstream.ok) return json({ error: 'Création du jeton refusée par Google.' }, 502);
      const result = await upstream.json();
      if (typeof result.name !== 'string' || !result.name.startsWith('auth_tokens/') || result.name.length > 4096) {
        return json({ error: 'Réponse Google non reconnue.' }, 502);
      }
      return json({ token: result.name, expiresAt: payload.expireTime, newSessionExpiresAt: payload.newSessionExpireTime });
    } catch {
      // Ne pas renvoyer l'exception ou le corps fournisseur : ils peuvent contenir des secrets.
      return json({ error: 'Service Gemini momentanément inaccessible.' }, 502);
    }
  }
};
