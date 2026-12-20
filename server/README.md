# Relais YANIS — garder la clé d'API hors du téléphone

Sans relais, la clé du fournisseur est stockée chiffrée sur le téléphone
(Keystore Android). C'est acceptable, mais un relais est **plus sûr** : la clé
ne quitte jamais le serveur, et tu peux changer de fournisseur sans réinstaller
l'application.

---

## Déploiement en 6 clics (Cloudflare Workers, offre gratuite)

1. Crée un compte sur **dash.cloudflare.com**.
2. **Workers & Pages** → **Create** → **Worker** → nomme-le `yanis`.
3. Remplace le code par défaut par le contenu de `worker.js`.
4. **Deploy**.
5. Onglet **Settings** → **Variables and Secrets**, ajoute :

   | Nom | Type | Valeur |
   |---|---|---|
   | `PROVIDER_URL` | Text | `https://api.openai.com/v1` (ou Mistral, Groq…) |
   | `PROVIDER_KEY` | **Secret** | ta clé d'API du fournisseur |
   | `DEVICE_TOKEN` | **Secret** | un mot de passe long, ex. 48 caractères aléatoires |
   | `ALLOWED_MODELS` | Text | `gpt-4o-mini` (ou `mistral-small-latest`, etc.) |

6. Ton relais est à l'adresse `https://yanis.<ton-compte>.workers.dev`.

## Configuration dans l'application

Dans YANIS → ⚙ → **1 · MOTEUR D'INTELLIGENCE** :

- **Adresse de base** : `https://yanis.<ton-compte>.workers.dev/v1`
- **Modèle** : le même que dans `ALLOWED_MODELS`
- **Clé d'API** : le `DEVICE_TOKEN` (ce n'est pas la clé du fournisseur)
- **ENREGISTRER** puis **TESTER**

## Vérifications

```bash
curl https://yanis.<ton-compte>.workers.dev/health
# {"ok":true,"service":"yanis-relay"}
```

Une requête sans jeton doit répondre `401`, et un modèle absent de la liste
blanche `403`.

## Ce que ce relais ne fait pas

- Il ne stocke rien : aucune conversation, aucun journal.
- Il ne relaie que `/chat/completions` et refuse tout le reste.
- Il borne `max_tokens` pour éviter une facture surprise.

## Variante Vercel / Node

Le même code se transpose en quelques lignes avec une fonction serverless
`api/chat/completions.js` : lire `process.env.PROVIDER_KEY`, vérifier le
`DEVICE_TOKEN`, relayer avec `fetch`. L'essentiel est identique : **la clé du
fournisseur ne doit jamais être livrée dans l'APK**.
