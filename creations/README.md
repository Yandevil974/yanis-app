# creations

Une appli = un dossier, copié depuis `modele/`. Nom du dossier : minuscules et chiffres seulement (il devient l'identifiant `app.yanis.<dossier>`, à ne plus jamais changer).

- `src/main/assets/index.html` : toute l'appli (HTML, CSS, JavaScript), hors ligne. Les données vont dans `localStorage`.
- `src/main/res/values/strings.xml` : le nom affiché.
- `src/main/res/drawable/ic_fond.xml` et `ic_dessin.xml` : l'icône.
- `src/main/AndroidManifest.xml` : aucune autorisation par défaut. N'en ajouter que si la demande l'exige.

Compilation : `.github/workflows/creations.yml`, à chaque envoi sur une branche `claude/**`.
