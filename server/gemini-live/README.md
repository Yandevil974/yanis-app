# Relais expérimental Gemini Live

Service séparé de `server/worker.js`, non déployé et non encore raccordé à YANIS.
Il authentifie l'appareil avec un secret distinct, puis demande à Google un
jeton Live à usage unique. La clé Gemini reste côté serveur ; le flux audio
passe ensuite directement entre le téléphone et Google, pas par ce relais.

## Sécurité et limites

- Configurer `GEMINI_API_KEY` et `DEVICE_TOKEN` comme **secrets** dans le service
  d'hébergement. `DEVICE_TOKEN` doit être aléatoire et long (au moins 32
  caractères), différent de la clé Google et de tout autre mot de passe.
- HTTPS et authentification du téléphone sont indispensables. Ne pas inscrire
  ces secrets dans GitHub, un journal, un fichier versionné ou une conversation.
- Le jeton permet une seule ouverture, pendant une minute, et expire au bout
  de 30 minutes. Il n'est pas lié à un modèle particulier. Un jeton dérobé reste
  utilisable pendant sa durée de validité ; le secret d'appareil doit être
  protégé et renouvelé s'il est compromis.
- **Pas de limite de débit globale intégrée.** Avant toute mise en ligne,
  configurer une protection contre les abus et une limite de débit côté
  hébergeur, ainsi que des limites/alertes de consommation Google ; sinon un
  secret volé peut servir à obtenir de nombreux jetons. Les quotas et la
  facturation dépendent du compte et ne sont pas garantis gratuits.
- Le code ne journalise volontairement pas les secrets ; désactiver également
  les journaux d'en-têtes ou de corps côté hébergement et les traces de requêtes
  pouvant contenir des jetons. Les jetons ne doivent pas être mis en cache.
- La clé et le jeton d'appareil ne sont pas interchangeables. L'application
  n'a pas encore d'écran de configuration ni de stockage pour ce relais.
- Déploiement, compatibilité exacte du compte et accès Google **non testés**.
  Ne pas utiliser ce prototype comme service public sans audit.

## Test local sans compte Google

`node --test server/gemini-live/worker.test.mjs`

Ces tests remplacent Google par une réponse fictive ; aucun appel réel n'est
réalisé et ils ne valident pas la configuration du compte utilisateur.
