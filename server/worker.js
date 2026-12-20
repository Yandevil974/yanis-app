/**
 * YANIS — relais d'intelligence (Cloudflare Worker)
 * -------------------------------------------------
 * Rôle : garder la clé d'API du modèle sur le serveur, jamais sur le téléphone.
 *
 * Le téléphone appelle  POST https://<ton-worker>/v1/chat/completions
 * avec l'en-tête       Authorization: Bearer <YANIS_DEVICE_TOKEN>
 * et le Worker ajoute la vraie clé avant de transmettre au fournisseur.
 *
 * Variables à définir (Cloudflare > Settings > Variables and Secrets) :
 *   PROVIDER_URL   ex. https://api.openai.com/v1
 *   PROVIDER_KEY   la clé secrète (en "Secret", pas en clair)
 *   DEVICE_TOKEN   un mot de passe long généré par toi (ex. 40 caractères)
 *   ALLOWED_MODELS facultatif : "gpt-4o-mini,mistral-small-latest"
 *
 * Ce relais ne journalise ni les messages ni la clé.
 */

export default {
  async fetch(request, env) {
    const url = new URL(request.url)

    if (request.method === "GET" && url.pathname === "/health") {
      return json({ ok: true, service: "yanis-relay" })
    }

    if (request.method !== "POST" || !url.pathname.endsWith("/chat/completions")) {
      return json({ error: { message: "Route inconnue. Utilise /v1/chat/completions." } }, 404)
    }

    // 1. Authentification de l'appareil (pas la clé du fournisseur)
    const auth = request.headers.get("Authorization") || ""
    const presented = auth.startsWith("Bearer ") ? auth.slice(7).trim() : ""
    if (!env.DEVICE_TOKEN || !timingSafeEqual(presented, env.DEVICE_TOKEN)) {
      return json({ error: { message: "Jeton d'appareil invalide." } }, 401)
    }

    // 2. Lecture et contrôle de la requête
    let body
    try {
      body = await request.json()
    } catch {
      return json({ error: { message: "Corps JSON invalide." } }, 400)
    }

    if (!body || typeof body.model !== "string" || !Array.isArray(body.messages)) {
      return json({ error: { message: "Requête incomplète (model, messages)." } }, 400)
    }

    // 3. Liste blanche de modèles (facultative mais recommandée)
    if (env.ALLOWED_MODELS) {
      const allowed = env.ALLOWED_MODELS.split(",").map((m) => m.trim()).filter(Boolean)
      if (!allowed.includes(body.model)) {
        return json({
          error: { message: "Modèle non autorisé par ce relais : " + body.model }
        }, 403)
      }
    }

    // 4. Bornes de sécurité (coût)
    if (typeof body.max_tokens === "number" && body.max_tokens > 1200) {
      body.max_tokens = 1200
    }

    // 5. Transmission au fournisseur
    const target = (env.PROVIDER_URL || "https://api.openai.com/v1").replace(/\/$/, "") +
      "/chat/completions"

    const upstream = await fetch(target, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "Authorization": "Bearer " + env.PROVIDER_KEY
      },
      body: JSON.stringify(body)
    })

    // 6. Réponse renvoyée telle quelle (statut compris), sans journalisation
    const text = await upstream.text()
    return new Response(text, {
      status: upstream.status,
      headers: {
        "Content-Type": upstream.headers.get("Content-Type") || "application/json",
        "Cache-Control": "no-store"
      }
    })
  }
}

function json(obj, status = 200) {
  return new Response(JSON.stringify(obj), {
    status,
    headers: { "Content-Type": "application/json", "Cache-Control": "no-store" }
  })
}

/** Comparaison à durée constante, pour ne pas fuiter le jeton par timing. */
function timingSafeEqual(a, b) {
  if (typeof a !== "string" || typeof b !== "string" || a.length !== b.length) return false
  let diff = 0
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i)
  return diff === 0
}
