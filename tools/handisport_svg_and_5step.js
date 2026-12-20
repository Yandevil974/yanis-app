/* ============================================================================
   YANIS HANDISPORT — SCHÉMAS PÉDAGOGIQUES SVG & SÉANCE GROUPE 5 ÉTAPES ILLUSTRÉE
   ============================================================================ */

const YH_EXO_SVG = {
  echauffement: {
    cap: "Mobilisations articulaires douces (fauteuil & debout) : cou, épaules, coudes, poignets, tronc",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma échauffement adapté">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <line x1="16" y1="150" x2="304" y2="150" stroke="#9bb0c7" stroke-width="2"/>
      <!-- Sportif assis fauteuil -->
      <circle cx="88" cy="126" r="22" fill="none" stroke="#1f4e79" stroke-width="4"/>
      <circle cx="88" cy="126" r="4" fill="#1f4e79"/>
      <path d="M74 104 L108 104 L116 128" fill="none" stroke="#1f4e79" stroke-width="3.5" stroke-linecap="round"/>
      <circle cx="92" cy="54" r="11" fill="#2e6da4"/>
      <line x1="92" y1="65" x2="92" y2="102" stroke="#2e6da4" stroke-width="5" stroke-linecap="round"/>
      <path d="M62 72 Q92 56 122 72" fill="none" stroke="#e67e22" stroke-width="4" stroke-linecap="round"/>
      <!-- Flèches rotation épaules -->
      <path d="M54 58 A16 16 0 1 1 54 84" fill="none" stroke="#e67e22" stroke-width="2.5" stroke-dasharray="3 2"/>
      <polygon points="54,87 49,80 58,80" fill="#e67e22"/>
      <path d="M130 58 A16 16 0 1 0 130 84" fill="none" stroke="#e67e22" stroke-width="2.5" stroke-dasharray="3 2"/>
      <polygon points="130,87 126,80 135,80" fill="#e67e22"/>
      <!-- Sportif debout -->
      <circle cx="226" cy="46" r="11" fill="#1f8a4c"/>
      <line x1="226" y1="57" x2="226" y2="104" stroke="#1f8a4c" stroke-width="5" stroke-linecap="round"/>
      <line x1="226" y1="104" x2="210" y2="148" stroke="#1f8a4c" stroke-width="4.5" stroke-linecap="round"/>
      <line x1="226" y1="104" x2="242" y2="148" stroke="#1f8a4c" stroke-width="4.5" stroke-linecap="round"/>
      <path d="M194 68 L226 72 L258 60" fill="none" stroke="#e67e22" stroke-width="4" stroke-linecap="round"/>
      <path d="M204 42 Q226 26 248 42" fill="none" stroke="#e67e22" stroke-width="2.5"/>
      <polygon points="250,43 242,43 246,36" fill="#e67e22"/>
      <text x="88" y="166" font-size="11" text-anchor="middle" fill="#1d2733" font-weight="700">Poste Fauteuil</text>
      <text x="226" y="166" font-size="11" text-anchor="middle" fill="#1d2733" font-weight="700">Poste Debout</text>
      <text x="160" y="20" font-size="11.5" text-anchor="middle" fill="#1f4e79" font-weight="700">Cercles épaules · coudes · poignets · respiration</text>
    </svg>`
  },
  boccia: {
    cap: " Terrain Boccia : zone de lancer, balle blanche (Jack) et zones cibles progressives (2 m à 5 m)",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Boccia">
      <rect width="320" height="175" rx="10" fill="#f6faf7"/>
      <rect x="18" y="28" width="284" height="122" rx="6" fill="#eaf4ee" stroke="#1f8a4c" stroke-width="2"/>
      <line x1="78" y1="28" x2="78" y2="150" stroke="#c02e2e" stroke-width="2.5" stroke-dasharray="5 3"/>
      <text x="48" y="44" font-size="10" text-anchor="middle" fill="#1f4e79" font-weight="700">Zone tir</text>
      <!-- Joueur assis / rampe -->
      <circle cx="44" cy="108" r="15" fill="none" stroke="#1f4e79" stroke-width="3.5"/>
      <circle cx="48" cy="68" r="9" fill="#1f4e79"/>
      <line x1="48" y1="77" x2="48" y2="98" stroke="#1f4e79" stroke-width="4.5"/>
      <line x1="48" y1="84" x2="72" y2="92" stroke="#2e6da4" stroke-width="3.5" stroke-linecap="round"/>
      <!-- Trajectoire courbe -->
      <path d="M76 92 Q150 58 224 88" fill="none" stroke="#2e6da4" stroke-width="2.5" stroke-dasharray="5 3"/>
      <polygon points="227,89 218,89 222,82" fill="#2e6da4"/>
      <!-- Cercles cibles autour du Jack -->
      <circle cx="238" cy="92" r="34" fill="none" stroke="#c97a12" stroke-width="1.8" stroke-dasharray="4 3"/>
      <circle cx="238" cy="92" r="18" fill="rgba(31,138,76,.14)" stroke="#1f8a4c" stroke-width="1.8"/>
      <circle cx="238" cy="92" r="6.5" fill="#ffffff" stroke="#1d2733" stroke-width="2"/>
      <circle cx="228" cy="85" r="6" fill="#c02e2e"/>
      <circle cx="249" cy="99" r="6" fill="#2e6da4"/>
      <circle cx="215" cy="104" r="6" fill="#c02e2e"/>
      <text x="238" y="48" font-size="10.5" text-anchor="middle" fill="#1d2733" font-weight="700">Jack blanc + Zone 30 cm</text>
      <text x="160" y="166" font-size="10.5" text-anchor="middle" fill="#425466" font-weight="700">Distances repères : 2 m (court) · 3,5 m (moyen) · 5 m (long)</text>
    </svg>`
  },
  sarbacane: {
    cap: "Poste Sarbacane à 2,5 m : alignement visuel, souffle franc régulier (libre SH1 ou sur potence SH2)",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Sarbacane">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <line x1="20" y1="146" x2="300" y2="146" stroke="#9bb0c7" stroke-width="2"/>
      <!-- Tireur fauteuil + potence -->
      <circle cx="52" cy="126" r="18" fill="none" stroke="#1f4e79" stroke-width="3.5"/>
      <circle cx="56" cy="68" r="10" fill="#1f4e79"/>
      <line x1="56" y1="78" x2="56" y2="112" stroke="#1f4e79" stroke-width="4.5"/>
      <!-- Tube sarbacane + support -->
      <line x1="66" y1="70" x2="148" y2="70" stroke="#1d2733" stroke-width="4" stroke-linecap="round"/>
      <line x1="112" y1="70" x2="112" y2="146" stroke="#8a9bb0" stroke-width="3"/>
      <line x1="98" y1="146" x2="126" y2="146" stroke="#8a9bb0" stroke-width="4"/>
      <!-- Trajectoire dard -->
      <line x1="152" y1="70" x2="254" y2="70" stroke="#c02e2e" stroke-width="2.5" stroke-dasharray="6 4"/>
      <polygon points="258,70 249,65 249,75" fill="#c02e2e"/>
      <!-- Blason cible -->
      <line x1="274" y1="36" x2="274" y2="146" stroke="#5b6b7d" stroke-width="4"/>
      <circle cx="274" cy="70" r="30" fill="#2e6da4"/>
      <circle cx="274" cy="70" r="20" fill="#c02e2e"/>
      <circle cx="274" cy="70" r="10" fill="#f4c430"/>
      <circle cx="274" cy="70" r="3.5" fill="#1d2733"/>
      <!-- Cote 2,5 m -->
      <line x1="74" y1="132" x2="270" y2="132" stroke="#1f8a4c" stroke-width="2"/>
      <text x="172" y="127" font-size="11" text-anchor="middle" fill="#1f8a4c" font-weight="700">Ligne de tir réglementaire : 2,50 m</text>
      <text x="160" y="20" font-size="11" text-anchor="middle" fill="#1f4e79" font-weight="700">Inspiration calme → Expiration brève et tonique (5 volées)</text>
    </svg>`
  },
  developpeCouche: {
    cap: "Développé couché Para-Powerlifting (JNAH) : pareur obligatoire, descente contrôlée poitrine → bras tendus",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Développé couché JNAH">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <line x1="20" y1="148" x2="300" y2="148" stroke="#9bb0c7" stroke-width="2"/>
      <!-- Banc -->
      <rect x="74" y="106" width="166" height="10" rx="4" fill="#1f4e79"/>
      <line x1="94" y1="116" x2="94" y2="148" stroke="#1f4e79" stroke-width="5"/>
      <line x1="216" y1="116" x2="216" y2="148" stroke="#1f4e79" stroke-width="5"/>
      <!-- Chandelles sécurité -->
      <line x1="112" y1="54" x2="112" y2="148" stroke="#5b6b7d" stroke-width="4"/>
      <!-- Pareur derrière la tête -->
      <circle cx="60" cy="54" r="9" fill="#1f8a4c"/>
      <line x1="60" y1="63" x2="60" y2="108" stroke="#1f8a4c" stroke-width="4.5"/>
      <line x1="60" y1="108" x2="50" y2="148" stroke="#1f8a4c" stroke-width="4"/>
      <line x1="60" y1="108" x2="70" y2="148" stroke="#1f8a4c" stroke-width="4"/>
      <line x1="60" y1="74" x2="98" y2="66" stroke="#1f8a4c" stroke-width="3.5"/>
      <!-- Athlète allongé + barre -->
      <circle cx="96" cy="96" r="9" fill="#2e6da4"/>
      <line x1="106" y1="98" x2="222" y2="98" stroke="#2e6da4" stroke-width="7" stroke-linecap="round"/>
      <line x1="126" y1="96" x2="126" y2="60" stroke="#2e6da4" stroke-width="4.5"/>
      <!-- Barre + disques -->
      <line x1="98" y1="60" x2="156" y2="60" stroke="#1d2733" stroke-width="4"/>
      <rect x="102" y="46" width="7" height="28" rx="2" fill="#c02e2e"/>
      <rect x="145" y="46" width="7" height="28" rx="2" fill="#c02e2e"/>
      <!-- Flèche montée verticale -->
      <line x1="172" y1="92" x2="172" y2="54" stroke="#e67e22" stroke-width="3"/>
      <polygon points="172,48 167,57 177,57" fill="#e67e22"/>
      <text x="236" y="68" font-size="10.5" fill="#1d2733" font-weight="700">Note JNAH / 4 :</text>
      <text x="236" y="82" font-size="9.5" fill="#425466">• Contrôle descente</text>
      <text x="236" y="95" font-size="9.5" fill="#425466">• Arrêt poitrine</text>
      <text x="236" y="108" font-size="9.5" fill="#425466">• Poussée symétrique</text>
      <text x="60" y="38" font-size="10" text-anchor="middle" fill="#1f8a4c" font-weight="700">Pareur</text>
    </svg>`
  },
  vortex: {
    cap: "Lancer de Vortex (assis ou debout) : coude haut, angle 35°–40° vers l'avant-haut, couloir gradué",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Lancer Vortex">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <line x1="18" y1="146" x2="302" y2="146" stroke="#1f8a4c" stroke-width="2.5"/>
      <line x1="78" y1="120" x2="78" y2="152" stroke="#c02e2e" stroke-width="3"/>
      <!-- Lanceur -->
      <circle cx="52" cy="76" r="10" fill="#1f4e79"/>
      <line x1="52" y1="86" x2="52" y2="120" stroke="#1f4e79" stroke-width="5"/>
      <line x1="52" y1="120" x2="38" y2="146" stroke="#1f4e79" stroke-width="4"/>
      <line x1="52" y1="120" x2="66" y2="146" stroke="#1f4e79" stroke-width="4"/>
      <path d="M34 94 L52 88 L76 68" fill="none" stroke="#e67e22" stroke-width="4" stroke-linecap="round"/>
      <!-- Parabolique -->
      <path d="M82 64 Q175 8 274 142" fill="none" stroke="#2e6da4" stroke-width="3" stroke-dasharray="6 4"/>
      <!-- Vortex en vol -->
      <ellipse cx="172" cy="40" rx="13" ry="6" transform="rotate(-14 172 40)" fill="#e67e22"/>
      <polygon points="154,38 161,34 160,44" fill="#1f4e79"/>
      <!-- Plots distances -->
      <polygon points="140,146 145,134 150,146" fill="#e67e22"/>
      <polygon points="205,146 210,134 215,146" fill="#e67e22"/>
      <polygon points="270,146 275,134 280,146" fill="#1f8a4c"/>
      <text x="78" y="164" font-size="10" text-anchor="middle" fill="#c02e2e" font-weight="700">Ligne</text>
      <text x="145" y="164" font-size="10" text-anchor="middle" fill="#425466">5 m</text>
      <text x="210" y="164" font-size="10" text-anchor="middle" fill="#425466">10 m</text>
      <text x="275" y="164" font-size="10" text-anchor="middle" fill="#1f8a4c" font-weight="700">15 m+</text>
      <text x="122" y="88" font-size="11" fill="#1f4e79" font-weight="700">Angle 35°–40°</text>
    </svg>`
  },
  balleLestee: {
    cap: "Lancer de Balle lestée : poussée haute depuis la poitrine ou l'épaule (fauteuil ancré ou debout)",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Balle lestée">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <line x1="18" y1="146" x2="302" y2="146" stroke="#1f8a4c" stroke-width="2.5"/>
      <line x1="84" y1="120" x2="84" y2="152" stroke="#c02e2e" stroke-width="3"/>
      <!-- Chaise de lancer ancrée -->
      <circle cx="52" cy="126" r="18" fill="none" stroke="#1f4e79" stroke-width="3.5"/>
      <circle cx="56" cy="74" r="10" fill="#1f4e79"/>
      <line x1="56" y1="84" x2="56" y2="112" stroke="#1f4e79" stroke-width="5"/>
      <line x1="56" y1="90" x2="82" y2="74" stroke="#2e6da4" stroke-width="4.5" stroke-linecap="round"/>
      <circle cx="88" cy="70" r="8" fill="#6d3cc4"/>
      <path d="M96 68 Q170 28 248 142" fill="none" stroke="#6d3cc4" stroke-width="3" stroke-dasharray="5 3"/>
      <circle cx="250" cy="140" r="7" fill="#6d3cc4"/>
      <text x="145" y="164" font-size="10" text-anchor="middle" fill="#425466">3 m</text>
      <text x="200" y="164" font-size="10" text-anchor="middle" fill="#425466">5 m</text>
      <text x="252" y="164" font-size="10" text-anchor="middle" fill="#1f8a4c" font-weight="700">8 m+</text>
      <text x="172" y="22" font-size="11" text-anchor="middle" fill="#1f4e79" font-weight="700">Poussée explosive vers le haut-avant · zone dégagée</text>
    </svg>`
  },
  javelotFusee: {
    cap: "Javelot mousse / fusée : placement de profil, bras armé haut, lancer dans l'axe du secteur",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Javelot fusée">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <line x1="18" y1="146" x2="302" y2="146" stroke="#1f8a4c" stroke-width="2.5"/>
      <line x1="80" y1="118" x2="80" y2="152" stroke="#c02e2e" stroke-width="3"/>
      <circle cx="52" cy="74" r="10" fill="#1f4e79"/>
      <line x1="52" y1="84" x2="52" y2="118" stroke="#1f4e79" stroke-width="5"/>
      <line x1="52" y1="118" x2="38" y2="146" stroke="#1f4e79" stroke-width="4"/>
      <line x1="52" y1="118" x2="68" y2="146" stroke="#1f4e79" stroke-width="4"/>
      <line x1="32" y1="88" x2="76" y2="68" stroke="#2e6da4" stroke-width="4" stroke-linecap="round"/>
      <!-- Javelot mousse -->
      <line x1="62" y1="62" x2="122" y2="42" stroke="#c02e2e" stroke-width="4" stroke-linecap="round"/>
      <polygon points="126,40 116,39 119,47" fill="#c02e2e"/>
      <path d="M128 40 Q204 20 280 142" fill="none" stroke="#c02e2e" stroke-width="2.5" stroke-dasharray="6 4"/>
      <text x="170" y="22" font-size="11" text-anchor="middle" fill="#1f4e79" font-weight="700">Épaule orientée · coude au-dessus de l'épaule · finition devant</text>
      <text x="188" y="164" font-size="10.5" text-anchor="middle" fill="#425466">Couloir sécurisé — récupération au signal uniquement</text>
    </svg>`
  },
  courseFauteuil50: {
    cap: "Course 50 m Fauteuil : couloir rectiligne balisé, poussée symétrique ample sur mains courantes",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Course 50 m fauteuil">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <rect x="18" y="64" width="284" height="62" rx="6" fill="#e8eff7" stroke="#2e6da4" stroke-width="2"/>
      <line x1="52" y1="64" x2="52" y2="126" stroke="#1f8a4c" stroke-width="3"/>
      <line x1="272" y1="64" x2="272" y2="126" stroke="#c02e2e" stroke-width="3" stroke-dasharray="4 3"/>
      <!-- Fauteuil en mouvement -->
      <circle cx="118" cy="104" r="16" fill="none" stroke="#1f4e79" stroke-width="3.5"/>
      <circle cx="144" cy="112" r="7" fill="none" stroke="#1f4e79" stroke-width="2.5"/>
      <circle cx="128" cy="78" r="8" fill="#e67e22"/>
      <line x1="116" y1="92" x2="132" y2="82" stroke="#1f4e79" stroke-width="4.5" stroke-linecap="round"/>
      <!-- Flèche vitesse -->
      <line x1="162" y1="95" x2="254" y2="95" stroke="#1f8a4c" stroke-width="3.5"/>
      <polygon points="262,95 251,89 251,101" fill="#1f8a4c"/>
      <text x="52" y="56" font-size="10.5" text-anchor="middle" fill="#1f8a4c" font-weight="700">DÉPART 0 m</text>
      <text x="272" y="56" font-size="10.5" text-anchor="middle" fill="#c02e2e" font-weight="700">ARRIVÉE 50 m</text>
      <text x="160" y="24" font-size="11" text-anchor="middle" fill="#1f4e79" font-weight="700">Buste engagé · poussée 11h → 2h · garder le cap jusqu'après la ligne</text>
      <text x="160" y="154" font-size="10.5" text-anchor="middle" fill="#425466">Plots repères à 10 m (réaction) · 25 m (relance) · 50 m (chrono)</text>
    </svg>`
  },
  courseMarchee50: {
    cap: "Course 50 m debout : posture haute, bras actifs dans l'axe, franchir la ligne sans ralentir",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Course 50 m">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <rect x="18" y="68" width="284" height="56" rx="6" fill="#edf6f0" stroke="#1f8a4c" stroke-width="2"/>
      <line x1="50" y1="68" x2="50" y2="124" stroke="#1f8a4c" stroke-width="3"/>
      <line x1="272" y1="68" x2="272" y2="124" stroke="#c02e2e" stroke-width="3" stroke-dasharray="4 3"/>
      <circle cx="122" cy="76" r="8.5" fill="#1f4e79"/>
      <line x1="122" y1="84" x2="118" y2="104" stroke="#1f4e79" stroke-width="4.5"/>
      <line x1="118" y1="104" x2="106" y2="120" stroke="#1f4e79" stroke-width="4"/>
      <line x1="118" y1="104" x2="132" y2="118" stroke="#1f4e79" stroke-width="4"/>
      <line x1="108" y1="92" x2="134" y2="88" stroke="#e67e22" stroke-width="3.5" stroke-linecap="round"/>
      <line x1="152" y1="96" x2="256" y2="96" stroke="#2e6da4" stroke-width="3" stroke-dasharray="6 4"/>
      <polygon points="264,96 254,90 254,102" fill="#2e6da4"/>
      <text x="50" y="58" font-size="10.5" text-anchor="middle" fill="#1f8a4c" font-weight="700">0 m</text>
      <text x="160" y="58" font-size="10.5" text-anchor="middle" fill="#2e6da4" font-weight="700">25 m rythme</text>
      <text x="272" y="58" font-size="10.5" text-anchor="middle" fill="#c02e2e" font-weight="700">50 m</text>
      <text x="160" y="24" font-size="11" text-anchor="middle" fill="#1f4e79" font-weight="700">Regard loin devant · appuis dynamiques · traverser la ligne à pleine allure</text>
    </svg>`
  },
  course100: {
    cap: "Sprint 100 m en 3 zones : Départ explosif (0–20 m) → Accélération (20–60 m) → Maintien relâché (60–100 m)",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Course 100 m">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <rect x="18" y="64" width="66" height="58" fill="#fbeed7" stroke="#c97a12"/>
      <rect x="84" y="64" width="110" height="58" fill="#e7f0f9" stroke="#2e6da4"/>
      <rect x="194" y="64" width="108" height="58" fill="#e4f5ea" stroke="#1f8a4c"/>
      <text x="51" y="90" font-size="10" text-anchor="middle" fill="#c97a12" font-weight="700">1. Départ</text>
      <text x="51" y="106" font-size="9.5" text-anchor="middle" fill="#1d2733">0 – 20 m</text>
      <text x="139" y="90" font-size="10" text-anchor="middle" fill="#1f4e79" font-weight="700">2. Vitesse max</text>
      <text x="139" y="106" font-size="9.5" text-anchor="middle" fill="#1d2733">20 – 60 m</text>
      <text x="248" y="90" font-size="10" text-anchor="middle" fill="#1f8a4c" font-weight="700">3. Maintien</text>
      <text x="248" y="106" font-size="9.5" text-anchor="middle" fill="#1d2733">60 – 100 m</text>
      <line x1="28" y1="42" x2="290" y2="42" stroke="#1f4e79" stroke-width="3"/>
      <polygon points="296,42 286,36 286,48" fill="#1f4e79"/>
      <text x="160" y="24" font-size="11" text-anchor="middle" fill="#1f4e79" font-weight="700">Épaules basses relâchées · amplitude régulière jusqu'à 102 m</text>
      <text x="160" y="148" font-size="10.5" text-anchor="middle" fill="#425466">Chronométrage précis au signal visuel + sonore</text>
    </svg>`
  },
  sautLongueur: {
    cap: "Saut en longueur : élan étalonné (6–10 foulées), impulsion franche dans la zone d'appel, réception stable",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Saut en longueur">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <line x1="16" y1="138" x2="162" y2="138" stroke="#1f4e79" stroke-width="4"/>
      <rect x="142" y="132" width="22" height="10" fill="#c02e2e"/>
      <rect x="168" y="128" width="134" height="20" rx="4" fill="#f3dfb6" stroke="#c97a12" stroke-width="2"/>
      <!-- Trajectoire saut -->
      <path d="M32 126 L146 126" stroke="#2e6da4" stroke-width="2.5" stroke-dasharray="5 3"/>
      <path d="M152 128 Q206 54 256 128" fill="none" stroke="#1f8a4c" stroke-width="3.5"/>
      <circle cx="204" cy="74" r="8" fill="#1f4e79"/>
      <line x1="204" y1="82" x2="198" y2="102" stroke="#1f4e79" stroke-width="4.5"/>
      <line x1="198" y1="102" x2="214" y2="112" stroke="#1f4e79" stroke-width="4"/>
      <text x="84" y="114" font-size="10.5" text-anchor="middle" fill="#1f4e79" font-weight="700">Course d'élan régulière</text>
      <text x="153" y="160" font-size="10" text-anchor="middle" fill="#c02e2e" font-weight="700">Appel</text>
      <text x="235" y="160" font-size="10" text-anchor="middle" fill="#9c6210" font-weight="700">Fosse / Tapis de réception</text>
      <text x="160" y="24" font-size="11" text-anchor="middle" fill="#1f4e79" font-weight="700">Regard haut à l'impulsion · ramener les deux pieds vers l'avant</text>
    </svg>`
  },
  cyclisme200: {
    cap: "Para-cyclisme 200 m Sprint : prise de vitesse progressive puis sprint chronométré sur 200 m",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Cyclisme 200 m">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <line x1="16" y1="138" x2="304" y2="138" stroke="#5b6b7d" stroke-width="3"/>
      <line x1="92" y1="90" x2="92" y2="144" stroke="#1f8a4c" stroke-width="2.5" stroke-dasharray="4 3"/>
      <line x1="282" y1="90" x2="282" y2="144" stroke="#c02e2e" stroke-width="2.5" stroke-dasharray="4 3"/>
      <!-- Vélo -->
      <circle cx="148" cy="122" r="15" fill="none" stroke="#1f4e79" stroke-width="3.5"/>
      <circle cx="194" cy="122" r="15" fill="none" stroke="#1f4e79" stroke-width="3.5"/>
      <polygon points="148,122 168,100 190,102 170,122" fill="none" stroke="#2e6da4" stroke-width="3"/>
      <circle cx="172" cy="78" r="8" fill="#e67e22"/>
      <line x1="172" y1="86" x2="166" y2="104" stroke="#e67e22" stroke-width="4.5"/>
      <line x1="214" y1="108" x2="270" y2="108" stroke="#1f8a4c" stroke-width="3.5"/>
      <polygon points="276,108 267,103 267,113" fill="#1f8a4c"/>
      <text x="52" y="84" font-size="10" text-anchor="middle" fill="#5b6b7d" font-weight="700">Lancement</text>
      <text x="187" y="62" font-size="11" text-anchor="middle" fill="#1f8a4c" font-weight="700">Zone chronométrée : 200 m à cadence max</text>
      <text x="160" y="24" font-size="11" text-anchor="middle" fill="#1f4e79" font-weight="700">Casque attaché · braquet adapté · trajectoire tendue</text>
    </svg>`
  },
  cyclisme2400: {
    cap: "Para-cyclisme 2400 m Endurance : régularité au tour, anticipation des virages et relance souple",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Cyclisme 2400 m">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <rect x="34" y="42" width="252" height="96" rx="48" fill="none" stroke="#2e6da4" stroke-width="12" opacity=".22"/>
      <rect x="34" y="42" width="252" height="96" rx="48" fill="none" stroke="#1f4e79" stroke-width="2.5" stroke-dasharray="6 4"/>
      <circle cx="160" cy="42" r="6" fill="#1f8a4c"/>
      <polygon points="205,42 195,37 195,47" fill="#1f8a4c"/>
      <polygon points="115,138 125,133 125,143" fill="#1f8a4c"/>
      <text x="160" y="86" font-size="12" text-anchor="middle" fill="#1f4e79" font-weight="800">Boucle 2 400 m</text>
      <text x="160" y="103" font-size="10.5" text-anchor="middle" fill="#425466">Allure régulière + relances en sortie de virage</text>
      <text x="160" y="22" font-size="11" text-anchor="middle" fill="#1f8a4c" font-weight="700">Pointage temps par tour · hydratation avant / après</text>
    </svg>`
  },
  tricycle200: {
    cap: "Tricycle 200 m Sprint : stabilité sur 3 roues, maintien du cap entre les cônes à haute fréquence",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Tricycle 200 m">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <rect x="20" y="66" width="280" height="64" rx="6" fill="#eef4fa" stroke="#2e6da4" stroke-width="2"/>
      <!-- Tricycle (2 roues arrière décalées + 1 avant) -->
      <circle cx="102" cy="112" r="13" fill="none" stroke="#1f4e79" stroke-width="3"/>
      <circle cx="112" cy="102" r="13" fill="none" stroke="#2e6da4" stroke-width="3"/>
      <circle cx="154" cy="110" r="13" fill="none" stroke="#1f4e79" stroke-width="3"/>
      <line x1="108" y1="108" x2="148" y2="96" stroke="#1f4e79" stroke-width="3.5"/>
      <circle cx="126" cy="78" r="8" fill="#e67e22"/>
      <line x1="176" y1="102" x2="274" y2="102" stroke="#1f8a4c" stroke-width="3.5"/>
      <polygon points="282,102 271,96 271,108" fill="#1f8a4c"/>
      <text x="160" y="24" font-size="11" text-anchor="middle" fill="#1f4e79" font-weight="700">Tricycle 200 m : couloir large sécurisé · pédalage circulaire rapide</text>
      <text x="160" y="152" font-size="10.5" text-anchor="middle" fill="#425466">Casque jugulaire fermée · freinage progressif après l'arrivée</text>
    </svg>`
  },
  tricycle2400: {
    cap: "Tricycle 2400 m Endurance : trajectoire large sécurisée en virage (anti-bascule) et cadence régulière",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Tricycle 2400 m">
      <rect width="320" height="175" rx="10" fill="#f8fbff"/>
      <rect x="34" y="42" width="252" height="96" rx="48" fill="none" stroke="#1f8a4c" stroke-width="12" opacity=".18"/>
      <rect x="34" y="42" width="252" height="96" rx="48" fill="none" stroke="#1f8a4c" stroke-width="2.5" stroke-dasharray="6 4"/>
      <polygon points="48,58 55,46 62,58" fill="#e67e22"/>
      <polygon points="258,58 265,46 272,58" fill="#e67e22"/>
      <text x="160" y="86" font-size="12" text-anchor="middle" fill="#1f4e79" font-weight="800">Parcours Tricycle 2 400 m</text>
      <text x="160" y="104" font-size="10.5" text-anchor="middle" fill="#425466">Virages larges balisés · cadence souple continue</text>
      <text x="160" y="22" font-size="11" text-anchor="middle" fill="#1f8a4c" font-weight="700">Gestion de l'effort longue durée · repères visuels à chaque tour</text>
    </svg>`
  },
  pauseGouter: {
    cap: "Pause goûter & hydratation : lavage des mains, eau fraîche, collation équilibrée et échange calme",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Pause goûter et hydratation">
      <rect width="320" height="175" rx="10" fill="#f2fbf5"/>
      <!-- Table conviviale -->
      <rect x="78" y="96" width="164" height="10" rx="4" fill="#1f8a4c"/>
      <line x1="100" y1="106" x2="100" y2="146" stroke="#1f8a4c" stroke-width="5"/>
      <line x1="220" y1="106" x2="220" y2="146" stroke="#1f8a4c" stroke-width="5"/>
      <!-- Gourde d'eau -->
      <rect x="112" y="60" width="24" height="36" rx="6" fill="#2e6da4"/>
      <rect x="118" y="52" width="12" height="8" rx="2" fill="#1f4e79"/>
      <text x="124" y="82" font-size="10" text-anchor="middle" fill="#fff" font-weight="700">EAU</text>
      <!-- Pomme / fruit -->
      <circle cx="172" cy="80" r="15" fill="#e64a3b"/>
      <path d="M172 64 Q178 55 184 60" fill="none" stroke="#1f8a4c" stroke-width="3" stroke-linecap="round"/>
      <!-- Compote / biscuit céréales -->
      <rect x="202" y="72" width="26" height="24" rx="5" fill="#e69a28"/>
      <text x="160" y="26" font-size="11.5" text-anchor="middle" fill="#1f8a4c" font-weight="800">1. Mains propres · 2. Boire · 3. Goûter calme assis</text>
      <text x="160" y="163" font-size="10.5" text-anchor="middle" fill="#2b543a" font-weight="700">Temps convivial d'échange avant la reprise sur le 2e atelier</text>
    </svg>`
  },
  retourCalme: {
    cap: "Fin de séance & retour au calme : respiration lente (4s / 6s), étirements doux sans douleur et ressenti",
    svg: `<svg viewBox="0 0 320 175" xmlns="http://www.w3.org/2000/svg" role="img" aria-label="Schéma Fin de séance et retour au calme">
      <rect width="320" height="175" rx="10" fill="#f6f3fc"/>
      <!-- Cercle du groupe -->
      <ellipse cx="160" cy="102" rx="106" ry="38" fill="#ece6fa" stroke="#6d3cc4" stroke-width="2" stroke-dasharray="5 3"/>
      <circle cx="82" cy="96" r="10" fill="#1f4e79"/>
      <circle cx="128" cy="74" r="10" fill="#2e6da4"/>
      <circle cx="192" cy="74" r="10" fill="#2e6da4"/>
      <circle cx="238" cy="96" r="10" fill="#1f4e79"/>
      <circle cx="160" cy="126" r="10" fill="#1f8a4c"/>
      <circle cx="106" cy="122" r="10" fill="#6d3cc4"/>
      <!-- Onde respiration centrale -->
      <circle cx="160" cy="98" r="18" fill="rgba(109,60,196,.15)" stroke="#6d3cc4" stroke-width="2"/>
      <text x="160" y="102" font-size="10" text-anchor="middle" fill="#6d3cc4" font-weight="800">4s / 6s</text>
      <text x="160" y="24" font-size="11.5" text-anchor="middle" fill="#4f2994" font-weight="800">Respiration calme · étirements doux haut du corps · météo du jour</text>
      <text x="160" y="162" font-size="11" text-anchor="middle" fill="#425466" font-weight="700">Tour de parole rapide : 😊 Super · 😐 Ça va · 😓 Fatigué</text>
    </svg>`
  }
};

function yhGetExoDiagram(key){
  if(YH_EXO_SVG[key]) return YH_EXO_SVG[key];
  return YH_EXO_SVG.echauffement;
}

/* Fiches-jeux : idées à choisir et adapter par l'éducateur, sans prescription individuelle. */
const YH_GAMES = {
  boccia:{nom:"Le défi du Jack",objectif:"Approche et précision",materiel:"Balles de boccia, Jack, plots ou cerceaux",regle:"Lancer à tour de rôle pour rapprocher sa balle du Jack ou d'une zone repère.",evolution:"Déplacer progressivement la cible ou ajouter un obstacle si l'éducateur le juge pertinent.",variante:"Individuel : comparer ses propres essais. Collectif : additionner les réussites de l'équipe."},
  sarbacane:{nom:"Les zones à points",objectif:"Visée et régularité",materiel:"Sarbacane, embouts individuels, cible et ligne de tir",regle:"Viser une zone choisie ; compter les touches seulement au signal de l'éducateur.",evolution:"Changer la taille ou la position de la zone cible.",variante:"Individuel : viser des zones successives. Collectif : cumuler les touches, avec récupération des dards au signal."},
  vortex:{nom:"Les couloirs du vortex",objectif:"Visée et trajectoire",materiel:"Vortex mousse, plots et repères de zones",regle:"Lancer vers un couloir ou une zone libre balisée, puis récupérer les engins uniquement au signal.",evolution:"Varier la largeur de la zone ou la distance des repères.",variante:"Individuel : essayer plusieurs zones. Collectif : marquer des points communs à tour de rôle."},
  balleLestee:{nom:"Les zones de poussée",objectif:"Diriger sa poussée",materiel:"Balles adaptées, plots et repères de zones",regle:"Pousser une balle vers une zone libre ; récupération collective au signal.",evolution:"Changer la zone cible ou comparer la régularité des essais.",variante:"Individuel : améliorer sa régularité. Collectif : additionner les réussites sans comparer les charges."},
  javelotFusee:{nom:"La fusée dans le couloir",objectif:"Trajectoire dirigée",materiel:"Javelots mousse, plots, repères au sol",regle:"Lancer dans un secteur libre balisé ; personne dans la zone de réception.",evolution:"Modifier les zones cibles ou leur largeur.",variante:"Individuel : viser plusieurs zones. Collectif : défi coopératif, récupération au signal."},
  developpeCouche:{nom:"Les repères du geste",objectif:"Régularité technique, sans compétition de charge",materiel:"Banc sécurisé, barre adaptée, supports, pareur",regle:"Effectuer un geste contrôlé avec les repères expliqués par l'éducateur et un pareur présent.",evolution:"Faire évoluer le nombre de gestes ou les repères uniquement sous supervision.",variante:"Individuel : observer sa régularité. Collectif : chacun passe à tour de rôle ; les autres observent les repères."},
  courseFauteuil50:{nom:"Les portes de trajectoire",objectif:"Tenue de ligne et départ",materiel:"Fauteuil adapté, plots et repères",regle:"Franchir les portes de plots dans un couloir dégagé avec zone de freinage.",evolution:"Modifier l'espacement des portes ou le signal de départ.",variante:"Individuel : parcours de régularité. Collectif : relais à passages espacés."},
  courseMarchee50:{nom:"Les portes de course",objectif:"Rythme et trajectoire",materiel:"Plots, repères de départ et d'arrivée",regle:"Courir à travers les portes jusqu'à la zone d'arrivée dégagée.",evolution:"Varier l'espacement des plots ou ajouter un signal de départ.",variante:"Individuel : régularité sur plusieurs passages. Collectif : relais à tour de rôle."},
  course100:{nom:"Le relais des couleurs",objectif:"Départ et maintien de trajectoire",materiel:"Plots colorés et piste dégagée",regle:"Rejoindre les repères colorés sur un parcours balisé.",evolution:"Modifier le nombre de repères ou le rythme demandé.",variante:"Individuel : refaire le parcours à son rythme. Collectif : relais à passages espacés."},
  sautLongueur:{nom:"Les zones de réception",objectif:"Impulsion et repérage",materiel:"Zone d'appel, fosse ou réception adaptée, plots",regle:"Effectuer un saut vers une zone de réception préparée sous supervision.",evolution:"Modifier les repères d'appel ou de réception.",variante:"Individuel : retrouver une zone cible. Collectif : cumul des zones atteintes."},
  cyclisme200:{nom:"Le couloir précis",objectif:"Trajectoire et freinage",materiel:"Vélo adapté, casque, plots, piste",regle:"Parcourir un couloir balisé et freiner dans une zone dégagée.",evolution:"Ajuster la largeur du couloir ou les repères de départ.",variante:"Individuel : améliorer sa régularité. Collectif : passages espacés à tour de rôle."},
  cyclisme2400:{nom:"Les tours réguliers",objectif:"Gestion de l'allure",materiel:"Vélo adapté, casque, plots et compte-tours",regle:"Suivre un circuit fermé balisé à allure régulière.",evolution:"Faire évoluer le nombre de tours ou les repères de rythme.",variante:"Individuel : suivre ses tours. Collectif : objectif commun de tours avec départs organisés."},
  tricycle200:{nom:"Le couloir tricycle",objectif:"Trajectoire et freinage",materiel:"Tricycle adapté, casque, plots, piste",regle:"Rouler dans un couloir large, puis ralentir dans la zone dégagée.",evolution:"Faire varier les repères ou la largeur du couloir.",variante:"Individuel : chercher une trajectoire régulière. Collectif : passages espacés."},
  tricycle2400:{nom:"Le circuit régulier",objectif:"Allure et virages",materiel:"Tricycle adapté, casque, plots et compte-tours",regle:"Suivre un circuit fermé à virages larges, à allure régulière.",evolution:"Faire évoluer les repères de tours ou la durée.",variante:"Individuel : suivre sa régularité. Collectif : objectif commun de tours."}
};
function yhGameForDiscipline(d){ return YH_GAMES[d] || null; }
function yhGamePoints(d){ const g=yhGameForDiscipline(d); return g ? [`🎲 Jeu : ${g.nom} — ${g.regle}`,`📈 Évolution : ${g.evolution}`,`🔀 Variante : ${g.variante}`] : []; }

/* Fiche pédagogique concrète par discipline pour un groupe de N jeunes */
function yhAtelierPedago(discKey, nbJeunes, numAtelier){
  const n = Math.max(1, parseInt(nbJeunes)||5);
  const gA = Math.ceil(n/2), gB = Math.floor(n/2);
  const repGrp = n<=3 ? `Les ${n} jeunes passent à tour de rôle sur le poste avec rôle actif (1 lanceur/tireur · ${Math.max(1,n-1)} observateur(s)/scoreur).`
                      : `Répartition fluide des ${n} jeunes : Poste A (${gA} jeunes) + Poste B (${gB} jeunes), inversion des postes à mi-atelier.`;
  const specs = {
    boccia: {
      titre: "Boccia — Précision d'approche sur le Jack",
      installation: `${repGrp} 2 couloirs tracés au sol, cibles cerceaux + balle blanche (Jack) à 2 m, 3,5 m puis 5 m.`,
      consignes: [
        "1re manche : déposer 3 balles le plus près possible du Jack à distance courte (2,5 m) puis moyenne (4 m).",
        "2e manche : petit match coopératif en équipes (approcher ou déloger la balle adverse, comptage des points ensemble).",
        "Adaptation fauteuil / BC3 : stabiliser les freins du fauteuil ou ajuster l'inclinaison de la rampe avant chaque lâcher."
      ],
      materiel: "2 jeux complets de Boccia (6 rouges, 6 bleues, 2 Jacks blancs), 4 cerceaux plats, ruban de marquage sol, rampe si besoin.",
      critere: "Placer au moins 2 balles sur 3 dans la zone cible (rayon 40 cm autour du Jack)."
    },
    sarbacane: {
      titre: "Sarbacane — Souffle, visée et total des points",
      installation: `${repGrp} Pas de tir face aux cibles ; personne devant les tubes et récupération uniquement au signal.`,
      consignes: [
        "Effectuer les tirs de réglage décidés par l'encadrant, avec un embout individuel.",
        "Réaliser autant de tirs ou séries que prévu : noter les points et additionner toutes les valeurs comptées pour obtenir le résultat final.",
        "L'encadrant choisit le nombre d'essais, la distance et le matériel selon le groupe."
      ],
      materiel: "Sarbacanes, embouts individuels, dards, cibles et repères de sécurité.",
      critere: "Noter le total des points et la régularité des tirs."
    },
    developpeCouche: {
      titre: "Développé couché adapté (JNAH) — Technique & sécurité",
      installation: `1 banc sécurisé avec pareur obligatoire derrière la barre + 1 poste annexe gainage/élastique pour la rotation des ${n} jeunes.`,
      consignes: [
        "Série 1 à barre légère / PVC : valider les 4 repères techniques JNAH (prise symétrique, descente contrôlée poitrine, poussée complète).",
        "Séries 2 et 3 : 3 essais propres à charge adaptée à chaque jeune, notés sur /4 pour le calcul JNAH.",
        "Sécurité stricte : pareur systématique en tête de banc, sangles de maintien jambes/bassin si besoin."
      ],
      materiel: "Banc de développé couché, barre éducative légère + petits disques + colliers stop-disques, élastiques, balance pèse-personne.",
      critere: "Obtenir une note technique ≥ 3 / 4 sur ses 3 essais en maîtrise complète."
    },
    vortex: {
      titre: "Lancer de Vortex — Amplitude & angle haut (35°–40°)",
      installation: `${repGrp} Ligne de lancer matérialisée + couloir gradué par plots à 5 m, 10 m, 15 m et 20 m.`,
      consignes: [
        "Éducatif (3 lancers) : profil orienté, coude au-dessus de l'épaule, viser au-dessus d'un fil/repère haut pour faire « siffler » le vortex.",
        "Mesure (3 essais officiels par jeune) : lancer fort vers le haut-avant sans mordre la ligne ; ramassage uniquement au coup de sifflet.",
        "Adaptation fauteuil / debout : fauteuil freins bloqués (ou chaise de lancer) ; debout avec 2 pas d'élan rythmés."
      ],
      materiel: "5 à 6 vortex, décamètre, 8 plots de couleurs (zones 5 m / 10 m / 15 m / 20 m), chaises/ancrages si assis.",
      critere: "Faire voler le vortex pointe en avant dans le secteur sur au moins 2 essais sur 3."
    },
    balleLestee: {
      titre: "Lancer de Balle lestée — Poussée explosive haut du corps",
      installation: `${repGrp} Ligne de lancer + zones cibles colorées au sol tous les 2 mètres.`,
      consignes: [
        "3 lancers d'apprentissage : départ balle contre poitrine (2 mains) ou épaule (1 main), poussée vers le haut-avant.",
        "3 essais mesurés par jeune avec annonce immédiate de la zone atteinte.",
        "Adaptation : adapter le grammage de la balle (200 g, 500 g ou 1 kg) à la force fonctionnelle de chaque jeune."
      ],
      materiel: "Balles lestées de grammages variés (200 g à 1 kg), plots de zones, décamètre, chaise de lancer sécurisée.",
      critere: "Améliorer sa régularité ou battre sa zone repère sur le meilleur des 3 essais."
    },
    javelotFusee: {
      titre: "Javelot mousse / fusée — Placement d'épaule & trajectoire tendue",
      installation: `${repGrp} Pas de lancer large sécurisé + secteur balisé par coupelles.`,
      consignes: [
        "Mise en place : se placer de profil, main libre pointant la cible à 40°, coude lanceur haut.",
        "Réaliser 2 séries de 3 lancers mesurés ; récupération collective des engins uniquement au signal de l'éducateur.",
        "Adaptation : lancer assis roues bloquées (tronc gainé) ou debout sur élan marché/trottiné de 3 pas."
      ],
      materiel: "5 javelots mousse / fusées, coupelles de couloir, décamètre.",
      critere: "Planter/poser l'engin dans l'axe du couloir avec le coude haut sur 2 essais minimum."
    },
    courseFauteuil50: {
      titre: "Course 50 m Fauteuil — Démarrage & poussée symétrique",
      installation: `2 couloirs parallèles de 50 m balisés (plots à 0 m, 10 m, 25 m, 50 m + 10 m de freinage sécurisé). Passage par vagues de 2 jeunes.`,
      consignes: [
        "2 départs sur 15 m au signal « À vos marques — Prêts — Partez ! » : 3 premières poussées courtes et dynamiques.",
        "2 passages chronométrés sur 50 m complet avec récupération complète en retour calme.",
        "Sécurité : gants si utilisés, freinage progressif uniquement après les plots des 50 m."
      ],
      materiel: "Plots de couloir, décamètre 50 m, chronomètre terrain, gants de propulsion si utilisés.",
      critere: "Tenir son couloir sans dévier et maintenir la poussée jusqu'après la ligne des 50 m."
    },
    courseMarchee50: {
      titre: "Course 50 m — Rythme & franchissement d'arrivée",
      installation: `2 couloirs de 50 m jalonnés tous les 10 m + plots de ralentissement à 58 m. Passage par binômes/trinômes adaptés.`,
      consignes: [
        "2 gammes d'activation sur 20 m : réaction au signal sonore/visuel et mise en rythme rapide.",
        "2 à 3 essais chronométrés sur 50 m avec objectif de traverser la ligne d'arrivée sans couper son effort avant le plot rouge.",
        "Adaptation : départ debout pieds décalés, aide de marche ou guide latéral selon le profil du jeune."
      ],
      materiel: "Coupelles/plots 50 m, chronomètre, chasubles repères.",
      critere: "Réaliser 2 passages réguliers (écart < 1,5 s) en franchissant franchement la ligne."
    },
    course100: {
      titre: "Course 100 m — Mise en action & maintien de vitesse",
      installation: `Ligne droite 100 m découpée par plots de couleur : 0–20 m (départ), 20–60 m (vitesse), 60–100 m (relâchement).`,
      consignes: [
        "2 mises en action toniques sur 30 m avec retour marché complet.",
        "1 à 2 passages chronométrés sur 100 m (ou relais/duo adapté selon niveau d'endurance) avec consigne épaules basses entre 60 et 100 m.",
        "Récupération complète (2 à 3 min) entre les passages."
      ],
      materiel: "Plots 3 couleurs sur 100 m, chronomètre.",
      critere: "Courir relâché dans la dernière zone 60–100 m sans crisper les épaules."
    },
    sautLongueur: {
      titre: "Saut en longueur — Élan étalonné & impulsion dans la zone",
      installation: `${repGrp} Couloir d'élan court (6 à 10 appuis) + zone d'appel large colorée (tapis plat/craie) devant fosse ou tapis.`,
      consignes: [
        "3 passages d'étalonnage : trouver sa marque de départ pour poser le pied d'appel en pleine zone sans piétiner.",
        "3 essais mesurés depuis le pied d'appel réel : regarder haut devant soi et amortir jambes fléchies à deux pieds.",
        "Adaptation : saut sans élan ou élan réduit 4 foulées avec repère visuel contraste fort pour déficience visuelle/motrice."
      ],
      materiel: "Tapis de réception sécurisé ou fosse à sable + râteau, ruban/zone d'appel large, décamètre, plots marques.",
      critere: "Valider 3 impulsions franches dans la zone sans ralentir avant l'appel."
    },
    cyclisme200: {
      titre: "Para-cyclisme 200 m Sprint — Vélocité & tenue de ligne",
      installation: `Couloir sécurisé sans circulation : 40 m de lancement + 200 m chronométrés + 40 m de décélération. Passage individuel sécurisé.`,
      consignes: [
        "Vérification casque attaché, freins et hauteur de selle avant montée.",
        "1 passage à 80 % pour repérer la porte de déclenchement chrono, puis 2 sprints chronométrés sur 200 m.",
        "Récupération active souple en revenant au départ par la voie extérieure."
      ],
      materiel: "Vélos adaptés / handbikes vérifiés, casques obligatoires, cônes de couloir, chronomètre.",
      critere: "Accélérer avant la porte 0 m et tenir une trajectoire parfaitement droite sur les 200 m."
    },
    cyclisme2400: {
      titre: "Para-cyclisme 2 400 m — Régularité d'allure & virages",
      installation: `Boucle fermée balisée (ex. 6 tours de 400 m ou 8 tours de 300 m) avec zone de dépassement large.`,
      consignes: [
        "1 tour de reconnaissance groupé pour repérer les points de freinage/relance en virage.",
        "Effort continu géré sur 2 400 m (ou fractionné 2 × 1 200 m selon profil) avec annonce du temps à chaque tour.",
        "Consigne clé : partir sans sur-régime au 1er tour pour pouvoir relancer au dernier tour."
      ],
      materiel: "Vélos / handbikes, casques, cônes de virage, fiche compte-tours + chronomètre.",
      critere: "Terminer la distance complète sans arrêt avec un écart régulier entre les tours."
    },
    tricycle200: {
      titre: "Tricycle 200 m Sprint — Fréquence de pédalage & cap droit",
      installation: `Couloir large (≥ 2,5 m) rectiligne sur 200 m + zone de freinage dégagée. Départs espacés sécurisés.`,
      consignes: [
        "Contrôle casque, sangles cale-pieds éventuelles et posture du buste.",
        "2 à 3 sprints chronométrés sur 200 m : regard porté loin au bout du couloir pour éviter tout zigzag.",
        "Freinage progressif des deux mains une fois les cônes rouges franchis."
      ],
      materiel: "Tricycles adaptés réglés, casques, cônes hauts, chronomètre.",
      critere: "Franchir les 200 m sans toucher les limites de couloir sur ses 2 meilleurs essais."
    },
    tricycle2400: {
      titre: "Tricycle 2 400 m — Endurance & virages larges sécurisés",
      installation: `Circuit en boucle à virages larges adoucis par coupelles (zéro épingle serrée).`,
      consignes: [
        "Rappel sécurité tricycle : ralentir légèrement avant l'entrée du virage, pencher légèrement le buste vers l'intérieur, relancer roues droites.",
        "Réaliser les tours à cadence souple et régulière avec encouragement et décompte visuel des tours restants."
      ],
      materiel: "Tricycles adaptés, casques, coupelles de trajectoire, tableau compte-tours, chronomètre.",
      critere: "Maintenir un pédalage continu fluide et négocier tous les virages en sécurité."
    }
  };
  return specs[discKey] || specs.boccia;
}

/* Construit une vraie séance 5 étapes illustrée et l'enregistre dans prepa().seances */
function yhCreate5StepSession(opts){
  opts = opts || {};
  const nbJeunes = Math.max(1, parseInt(opts.nbJeunes) || (opts.sportifIds && opts.sportifIds.length) || 5);
  const sportifIds = Array.isArray(opts.sportifIds)
    ? opts.sportifIds.slice()
    : state.athletes.slice(0, nbJeunes).map(a=>a.id);
  let discs = (opts.disciplines && opts.disciplines.length) ? opts.disciplines.filter(d=>DISCIPLINES[d]) : [];
  if(!discs.length) discs = ["boccia", "vortex"];
  const disc1 = discs[0];
  const disc2 = discs[1] || discs[0];

  const dEch = parseInt(opts.dureeEch)||10;
  const dAt1 = parseInt(opts.dureeAt1)||20;
  const dGouter = parseInt(opts.dureeGouter)||15;
  const dAt2 = parseInt(opts.dureeAt2)||20;
  const dCalme = parseInt(opts.dureeCalme)||10;
  let totalMin = dEch + dAt1 + dGouter + dAt2 + dCalme;
  const dateStr = opts.date || todayISO();
  const dtObj = new Date(dateStr+"T12:00:00");
  const jour = opts.jour || JOURS_FR[(dtObj.getDay()+6)%7] || "Mercredi";

  const p1 = yhAtelierPedago(disc1, nbJeunes, 1);
  const p2 = (disc2 === disc1)
    ? {
        titre: DISCIPLINES[disc1].name + " — Situation défi & jeu collectif",
        installation: `Les ${nbJeunes} jeunes réunis en défi coopératif / tournoi amical adapté sur ${DISCIPLINES[disc1].name}.`,
        consignes: [
          "Mise en situation ludique par équipes équilibrées : chaque jeune marque des points pour le score commun du groupe.",
          "Valoriser la régularité et l'entraide (annonce des scores, arbitrage partagé, encouragements).",
          "Dernière série « Essai Record du jour » notée sur la fiche de suivi."
        ],
        materiel: p1.materiel,
        critere: "Appliquer la consigne technique de l'Atelier 1 en situation de défi collectif."
      }
    : yhAtelierPedago(disc2, nbJeunes, 2);

  const nomsJeunes = sportifIds.length
    ? sportifIds.map(id=>{ const a=getAthlete(id); return a?((a.prenom||"")+" "+(a.nom||"")).trim():""; }).filter(Boolean)
    : [];
  const labelGroupe = nomsJeunes.length === nbJeunes && nomsJeunes.length > 0
    ? `${nbJeunes} jeunes (${nomsJeunes.join(", ")})`
    : `Groupe de ${nbJeunes} jeune${nbJeunes>1?"s":""}${nomsJeunes.length?" ("+nomsJeunes.join(", ")+")":""}`;

  let plan5Etapes = [
    {
      num: 1, cls: "step-warmup", icone: "🔥",
      titre: "1. Échauffement collectif adapté",
      dureeMin: dEch, svgKey: "echauffement",
      organisation: `Les ${nbJeunes} jeunes en demi-cercle face à l'éducateur (fauteuils freins mis et jeunes debout espacés d'1,5 m).`,
      points: [
        "Mobilisations douces de haut en bas (4 min) : enroulements lents de nuque, 10 cercles d'épaules avant/arrière, coudes, poignets et doigts.",
        "Activation du tronc & cardio léger (4 min) : rotations buste avec ballon mousse / foulard + passes dynamiques appelées par prénom.",
        "Mise en éveil spécifique (2 min) : 3 gestes à vide de la discipline du jour + rappel simple des règles de sécurité."
      ],
      materiel: "1 ballon mousse léger ou foulards de couleur, plots de placement.",
      critere: "Chacun est échauffé, attentif et prêt sans essoufflement excessif."
    },
    {
      num: 2, cls: "step-atelier1", icone: DISCIPLINES[disc1].icon || "🎯",
      titre: "2. Atelier 1 — " + p1.titre,
      dureeMin: dAt1, svgKey: disc1, disc: disc1,
      organisation: p1.installation,
      points: [...p1.consignes],
      materiel: p1.materiel,
      critere: p1.critere
    },
    {
      num: 3, cls: "step-snack", icone: "🍎",
      titre: "3. Pause goûter & hydratation",
      dureeMin: dGouter, svgKey: "pauseGouter",
      organisation: `Regroupement calme des ${nbJeunes} jeunes à l'espace repos / bancs (ombre ou intérieur).`,
      points: [
        "Hygiène & retour au calme (3 min) : rangement sécurisé du matériel du 1er atelier et lavage / désinfection des mains.",
        "Hydratation & goûter assis (8 min) : chacun boit 150 à 250 ml d'eau + collation légère adaptée (fruit/compote/biscuit sec).",
        "Transition positive (4 min) : retour rapide sur une réussite de chaque jeune à l'Atelier 1 et présentation visuelle du 2e atelier."
      ],
      materiel: "Gourdes individuelles d'eau fraîche, goûters adaptés (allergies/textures vérifiées), savon/gel hydroalcoolique, serviettes.",
      critere: "Tous les jeunes se sont hydratés et repartent reposés et disponibles."
    },
    {
      num: 4, cls: "step-atelier2", icone: DISCIPLINES[disc2].icon || "🚀",
      titre: "4. Atelier 2 — " + p2.titre,
      dureeMin: dAt2, svgKey: disc2, disc: disc2,
      organisation: p2.installation,
      points: [...p2.consignes],
      materiel: p2.materiel,
      critere: p2.critere
    },
    {
      num: 5, cls: "step-cooldown", icone: "🧘",
      titre: "5. Fin de séance & retour au calme",
      dureeMin: dCalme, svgKey: "retourCalme",
      organisation: `Cercle calme au calme avec les ${nbJeunes} jeunes (assis fauteuil ou sur tapis).`,
      points: [
        "Respiration guidée (3 min) : 6 cycles lents — inspirer 4 s par le nez, souffler 6 s doucement par la bouche.",
        "Étirements doux sans douleur (4 min) : ouverture thoracique, relâchement épaules, bras, avant-bras et dos (20 s maintenus sans à-coups).",
        "Bilan & météo des jeunes (3 min) : chacun donne son ressenti de la séance (😊 / 😐 / 😓) + félicitations collectives."
      ],
      materiel: "Tapis de sol si besoin, fiche de présence / ressenti.",
      critere: "Retour à une respiration calme et verbalisation positive de fin de séance."
    }
  ];

  // Un atelier par activité : les cinq temps pédagogiques restent présents, sans limiter la liste à deux activités.
  if(discs.length>2 || (opts.start && opts.end && opts.snack)){
    const beforeCount=Math.ceil(discs.length/2);
    const ateliers=discs.map((disc,i)=>{
      const ped=yhAtelierPedago(disc,nbJeunes,i+1);
      return {cls:i<beforeCount?"step-atelier1":"step-atelier2",icone:DISCIPLINES[disc].icon||"🎯",
        titre:`Atelier ${i+1} — ${ped.titre}`,dureeMin:i<beforeCount?dAt1:dAt2,svgKey:disc,disc,
        organisation:ped.installation,points:[...ped.consignes],materiel:ped.materiel,critere:ped.critere};
    });
    const warm=plan5Etapes[0], pause=plan5Etapes[2], cool=plan5Etapes[4];
    if(opts.start && opts.end && opts.snack){
      const toMin=t=>{const [h,m]=t.split(":").map(Number);return h*60+m;};
      const start=toMin(opts.start), end=toMin(opts.end), snack=toMin(opts.snack);
      const before=snack-start-dEch, after=end-snack-dGouter-dCalme;
      const afterCount=discs.length-beforeCount;
      if(before<beforeCount || after<afterCount || after<0) return null;
      const distribute=(available,count,index)=>Math.floor(available/count)+(index<available%count?1:0);
      ateliers.forEach((a,i)=>{a.dureeMin=i<beforeCount?distribute(before,beforeCount,i):distribute(after,afterCount,i-beforeCount);});
      // Si un seul atelier, tout le temps après le goûter est consacré au retour au calme.
      if(!afterCount) cool.dureeMin+=after;
      totalMin=end-start;
    } else totalMin=dEch+dGouter+dCalme+ateliers.reduce((n,a)=>n+a.dureeMin,0);
    warm.titre=warm.titre.replace(/^1\. /, ""); pause.titre=pause.titre.replace(/^3\. /, ""); cool.titre=cool.titre.replace(/^5\. /, "");
    plan5Etapes=[warm,...ateliers.slice(0,beforeCount),pause,...ateliers.slice(beforeCount),cool];
  }
  if(opts.start && opts.end && opts.snack){
    let clock=Number(opts.start.slice(0,2))*60+Number(opts.start.slice(3,5));
    const fmt=n=>String(Math.floor(n/60)).padStart(2,"0")+":"+String(n%60).padStart(2,"0");
    plan5Etapes.forEach(st=>{st.heureDebut=fmt(clock);clock+=st.dureeMin;st.heureFin=fmt(clock);});
  }
  // Construit aussi la séance standard compatible avec tout le reste de l'application
  const baseParams = {
    mode: nbJeunes === 1 ? "indiv" : "collectif",
    sportifIds: sportifIds,
    objectifs: opts.objectifs && opts.objectifs.length ? opts.objectifs : ["technique", "precision"],
    disciplines: discs,
    discipline: disc1,
    date: dateStr,
    jour: jour,
    dureeCible: totalMin,
    cycle: opts.cycle || "Séance Groupe 5 étapes",
    numSeance: (prepa().seances.length || 0) + 1,
    recupExoMin: 1, recupSerieS: 60, transitionS: 60
  };
  const s = buildSession(baseParams);
  s.nbJeunes = nbJeunes;
  s.labelGroupe = (opts.group ? (opts.group === "matin" ? "Groupe du matin — " : "Groupe de l’après-midi — ") : "") + labelGroupe;
  s.groupePeriode = opts.group || "";
  s.heureDebut = opts.start || ""; s.heureFin = opts.end || ""; s.heureGouter = opts.snack || "";
  s.dureeCible = totalMin;
  s.dureeEstimee = totalMin;
  s.disciplineNom = discs.map(d=>DISCIPLINES[d].name).join(" + ") + ` (${nbJeunes} jeunes)`;
  s.plan5Etapes = plan5Etapes;
  s.notes = opts.notes || "";
  yhAssignSessionGames(s);
  prepa().seances.push(s);
  saveState();
  return s;
}

/* Rendu HTML A4 illustré propre (écran + impression papier + export Ordi autonome) */
function yhIllustrated5StepHTML(s){
  if(!s) return "";
  // Si c'est une ancienne séance sans plan5Etapes, on synthétise les 5 étapes à la volée sans rien casser !
  let steps = s.plan5Etapes;
  if(!steps || !steps.length){
    const dList = (s.disciplines && s.disciplines.length) ? s.disciplines : [s.discipline || "boccia"];
    const d1 = dList[0] || "boccia", d2 = dList[1] || d1;
    const nJ = s.nbJeunes || (s.sportifIds && s.sportifIds.length) || 5;
    const p1 = yhAtelierPedago(d1, nJ, 1), p2 = yhAtelierPedago(d2, nJ, 2);
    steps = [
      { num:1, cls:"step-warmup", icone:"🔥", titre:"1. Échauffement collectif adapté", dureeMin:(s.echauffement&&s.echauffement.duree)||10, svgKey:"echauffement", organisation:`Groupe de ${nJ} jeunes en demi-cercle.`, points:(s.echauffement&&s.echauffement.items||[]).map(i=>`${i.nom} (${i.reps||""}) — ${i.consignes||""}`), materiel:"Plots, ballon mousse.", critere:"Articulations mobilisées sans douleur." },
      { num:2, cls:"step-atelier1", icone:(DISCIPLINES[d1]||{}).icon||"🎯", titre:"2. Atelier 1 — "+p1.titre, dureeMin:20, svgKey:d1, organisation:p1.installation, points:p1.consignes, materiel:p1.materiel, critere:p1.critere },
      { num:3, cls:"step-snack", icone:"🍎", titre:"3. Pause goûter & hydratation", dureeMin:15, svgKey:"pauseGouter", organisation:`Pause calme assise pour les ${nJ} jeunes.`, points:["Lavage des mains et rangement du 1er poste.","Hydratation (eau fraîche) + goûter adapté.","Échange convivial et présentation de la rotation vers l'Atelier 2."], materiel:"Eau, goûters adaptés, gel/savon.", critere:"Hydratation complète et reprise calme." },
      { num:4, cls:"step-atelier2", icone:(DISCIPLINES[d2]||{}).icon||"🚀", titre:"4. Atelier 2 — "+p2.titre, dureeMin:20, svgKey:d2, organisation:p2.installation, points:p2.consignes, materiel:p2.materiel, critere:p2.critere },
      { num:5, cls:"step-cooldown", icone:"🧘", titre:"5. Fin de séance & retour au calme", dureeMin:(s.retourCalme&&s.retourCalme.duree)||10, svgKey:"retourCalme", organisation:"Cercle calme fauteuil / tapis.", points:["6 respirations lentes guidées (4 s inspiration / 6 s expiration).","Étirements doux haut du corps (épaules, bras, tronc) sans douleur.","Météo du ressenti des jeunes (😊 / 😐 / 😓)."], materiel:"Tapis si besoin.", critere:"Retour au calme complet." }
    ];
  }
  const nbJ = s.nbJeunes || (s.sportifIds && s.sportifIds.length) || 5;
  const grpTxt = s.labelGroupe || (s.sportifIds && s.sportifIds.length ? athNames(s.sportifIds) : `${nbJ} jeunes`);
  const totalDur = steps.reduce((acc,st)=>acc+(parseInt(st.dureeMin)||0), 0);
  const allMat = [...new Set(steps.map(st=>st.materiel).filter(Boolean))].join(" • ");

  let h = printHeader(s.mode === 'indiv' ? "Séance individuelle — ateliers illustrés" : "Séance d'entraînement Groupe — ateliers illustrés");
  h += `<div class="yh-5step-summary">
    <div><span class="muted" style="font-size:12px">📅 DATE &amp; JOUR</span><br><b>${fmtDate(s.date)} (${escapeHtml(s.jour||"")})</b></div>
    <div><span class="muted" style="font-size:12px">👥 EFFECTIF PRÉVU</span><br><b>${escapeHtml(grpTxt)}</b></div>
    <div><span class="muted" style="font-size:12px">🏅 CONTENU</span><br><b>${escapeHtml(s.disciplineNom||"Multi-ateliers")}</b></div>
    <div><span class="muted" style="font-size:12px">⏱️ DURÉE TOTALE</span><br><b>${totalDur} min${s.heureDebut && s.heureFin ? " · " + escapeHtml(s.heureDebut) + "–" + escapeHtml(s.heureFin) : ""}</b></div>
    <div style="grid-column:1 / -1"><span class="muted" style="font-size:12px">🧰 MATÉRIEL À PRÉPARER EN UN COUP D'ŒIL</span><br><span style="font-size:13px">${escapeHtml(allMat)}</span></div>
  </div>`;

  steps.forEach(st=>{
    const diag = yhGetExoDiagram(st.svgKey);
    const fractionne = st.aiKind==='fractionne';
    // Les images de groupe ne décrivent pas les autres étapes d'une fiche individuelle.
    const individualKey = s.mode==='indiv' && st.disc ? 'individuel-'+st.disc : '';
    const individualAvailable = individualKey && typeof YH_ILLUSTRATIONS !== 'undefined' && YH_ILLUSTRATIONS[individualKey];
    // Les anciennes images de discipline représentent souvent un seul jeune en action.
    // Ne pas les présenter automatiquement comme une activité collective ; les images
    // choisies explicitement dans les séances existantes restent conservées ci-dessous.
    const groupeNonVerifie = !!(s.mode!=='indiv' && st.disc);
    const nonVerifiee = groupeNonVerifie || !!(s.tabata && s.mode==='indiv' && !fractionne && !individualAvailable);
    const illustration = !nonVerifiee && typeof YH_ILLUSTRATIONS !== "undefined" && YH_ILLUSTRATIONS[individualAvailable ? individualKey : st.svgKey];
    const visual = nonVerifiee ? `<div class="muted">Illustration ${groupeNonVerifie?'collective':'individuelle'} correspondante à ajouter.</div>` : illustration
      ? `<img src="${illustration}" alt="${fractionne ? 'Exemple de fractionné : cible colorée' : 'Illustration de l’atelier'}" loading="eager">`
      : diag.svg;
    const caption = nonVerifiee ? "Les consignes écrites restent la référence." : fractionne && illustration ? "Exemple illustré : cible colorée. Les autres propositions peuvent avoir leur propre image ci-dessous." : individualAvailable ? "Exemple individuel de la discipline : vérifier sa correspondance avec l'exercice choisi." : illustration ? "Illustration indicative : suivre les consignes de l'encadrant." : diag.cap;
    h += `<div class="yh-step5-card ${st.cls||''}">
      <div>
        <div class="yh-step5-head">
          <span class="yh-step5-num">${st.icone||"•"} ${escapeHtml(st.titre)}</span>
          <span class="yh-step5-dur">⏱️ ${st.heureDebut ? escapeHtml(st.heureDebut) + "–" + escapeHtml(st.heureFin) + " · " : ""}${st.dureeMin} min</span>
        </div>
        <div style="font-size:13px;margin-bottom:4px"><b>📍 Organisation :</b> ${escapeHtml(st.organisation||"")}</div>
        <ul class="yh-step5-list">
          ${(st.points||[]).map((pt,i)=>{
            const attached=(st.aiIllustrations||[]).find(a=>a && a.pointIndex===i);
            const img=attached && typeof YH_ILLUSTRATIONS!=='undefined' && Object.prototype.hasOwnProperty.call(YH_ILLUSTRATIONS,attached.key) ? YH_ILLUSTRATIONS[attached.key] : '';
            return `<li>${escapeHtml(pt)}${img?`<div><img src="${img}" alt="Illustration choisie pour la proposition" style="max-width:240px;width:100%;height:auto"><div class="muted">Image choisie par l'encadrant pour cette proposition.</div></div>`:''}</li>`;
          }).join("")}
        </ul>
        ${st.yhGame ? yhGameCardHTML(st.yhGame,s.mode) : ''}
        <div style="font-size:12.5px;color:var(--muted)"><b>🧰 Matériel :</b> ${escapeHtml(st.materiel||"—")}</div>
        <div style="font-size:12.5px;color:var(--success);font-weight:700;margin-top:2px">✅ Réussite : ${escapeHtml(st.critere||"—")}</div>
      </div>
      ${st.yhGame ? '' : `<div class="yh-svg-box">${visual}<div class="yh-svg-cap">${escapeHtml(caption)}</div></div>`}
    </div>`;
  });

  if(s.yhBilan && [s.yhBilan.success,s.yhBilan.difficulty,s.yhBilan.next].some(Boolean)){
    h += `<div class="card" style="break-inside:avoid"><h4>📋 Bilan de séance</h4><p><b>Réussites :</b> ${escapeHtml(s.yhBilan.success||'—')}<br><b>Difficultés :</b> ${escapeHtml(s.yhBilan.difficulty||'—')}<br><b>Prochaine fois :</b> ${escapeHtml(s.yhBilan.next||'—')}</p></div>`;
  }

  // Tableaux par paquets de quatre pour garder toutes les activités lisibles à l'impression.
  const rowsN = Math.min(12, Math.max(nbJ, (s.sportifIds&&s.sportifIds.length)||0));
  const activities=steps.filter(st=>st.disc).map((st,i)=>({name:(DISCIPLINES[st.disc]||{}).name || st.titre, num:i+1}));
  if(!activities.length) activities.push({name:"Atelier",num:1});
  for(let offset=0;offset<activities.length;offset+=4){
    const batch=activities.slice(offset,offset+4);
    h += `<div style="break-inside:avoid;margin-top:10px"><h4 style="margin:6px 0 4px">✍️ Pointage rapide — activités ${offset+1} à ${offset+batch.length}</h4>
      <table class="cote-table"><thead><tr><th>#</th><th>Prénom / Nom</th>${batch.map(a=>`<th>Atelier ${a.num} : ${escapeHtml(a.name)}</th>`).join("")}<th>Goûter / Hydrat.</th><th>Ressenti</th></tr></thead><tbody>
      ${Array.from({length:rowsN},(_,i)=>{
        const a=(s.sportifIds && s.sportifIds[i])?getAthlete(s.sportifIds[i]):null;
        const nm=a?((a.prenom||"")+" "+(a.nom||"")).trim():"";
        return `<tr><td><b>${i+1}</b></td><td style="text-align:left;padding-left:6px">${escapeHtml(nm)}</td>${batch.map(()=>"<td></td>").join("")}<td>☐ Eau ☐ Goûter</td><td></td></tr>`;
      }).join("")}</tbody></table></div>`;
  }
  h += printFooter();
  return h;
}

/* Exporte une fiche A4 autonome HTML prête à ouvrir et imprimer sur n'importe quel PC */
function yhExportSeanceOrdi(seanceId){
  const s = getSeance(seanceId) || (prepa().seances.slice(-1)[0]);
  if(!s){ toast("Aucune séance sélectionnée.","warning"); return; }
  const styles = [...document.querySelectorAll("style")].map(el=>el.innerHTML).join("\n");
  const bodyHtml = yhIllustrated5StepHTML(s);
  const full = `<!DOCTYPE html><html lang="fr"><head><meta charset="UTF-8"><meta name="viewport" content="width=device-width,initial-scale=1">
  <title>Séance Handisport — ${escapeHtml(fmtDate(s.date))}</title>
  <style>${styles}
    body{background:#eef2f7;padding:18px}
    .ordi-bar{max-width:860px;margin:0 auto 14px;background:#1f4e79;color:#fff;padding:12px 18px;border-radius:12px;display:flex;justify-content:space-between;align-items:center;gap:12px;flex-wrap:wrap}
    .ordi-sheet{max-width:860px;margin:0 auto;background:#fff;padding:24px;border-radius:12px;box-shadow:0 4px 20px rgba(0,0,0,.1)}
    @media print{.ordi-bar{display:none !important} body{background:#fff;padding:0} .ordi-sheet{box-shadow:none;padding:0;max-width:none} body > *:not(#printArea){display:block !important}}
  </style></head><body>
  <div class="ordi-bar no-print">
    <div><b>🖨️ Fiche Séance Prête à Imprimer (Ordinateur A4)</b><br><span style="font-size:13px;opacity:.9">${escapeHtml(s.disciplineNom||"")} — ${fmtDate(s.date)}</span></div>
    <button class="btn" style="background:#fff;color:#1f4e79" onclick="window.print()">🖨️ IMPRIMER SUR L'ORDINATEUR / PDF</button>
  </div>
  <div id="printArea" class="ordi-sheet" style="display:block">${bodyHtml}</div>
  </body></html>`;
  const fn = `seance-handisport-${s.date||todayISO()}.html`;
  if(window.YanisNative && window.YanisNative.shareFile){
    window.YanisNative.saveToDownloads && window.YanisNative.saveToDownloads(fn, full, "text/html");
    window.YanisNative.shareFile(fn, full, "text/html");
    toast("Fiche A4 enregistrée et prête à envoyer vers l'ordinateur ✔","success");
  } else {
    download(fn, full, "text/html;charset=utf-8");
    toast("Fiche A4 téléchargée ("+fn+") ✔","success");
  }
}

function yhShowOrdiWifiLink(seanceId){
  let info = { running:false, url:"" };
  try{
    if(window.YanisNative && window.YanisNative.startWifiSyncServer){
      info = JSON.parse(window.YanisNative.startWifiSyncServer() || "{}");
    }
  }catch(e){}
  const s = getSeance(seanceId) || (prepa().seances.slice(-1)[0]);
  const sid = s ? s.id : "latest";
  const linkSeance = info.url ? `${info.url}/seance/${sid}` : "";
  const linkApp = info.url ? `${info.url}/` : "";
  openModal(`<header><h3>💻 Voir &amp; Imprimer sur l'Ordinateur</h3><button class="close" onclick="closeModal()">×</button></header>
    ${linkSeance ? `
      <div class="card" style="background:var(--success-soft);border-color:var(--success)">
        <h4 style="color:var(--success)">📡 Option 1 — Direct en Wi-Fi (téléphone et ordi sur la même box / partage)</h4>
        <p style="margin:6px 0">Tapez cette adresse dans le navigateur de l'ordinateur pour afficher et imprimer directement la séance en A4 illustré :</p>
        <div style="font-size:20px;font-weight:800;padding:10px 12px;background:#fff;border-radius:8px;border:1px solid var(--success);color:#1f4e79;word-break:break-all">${escapeHtml(linkSeance)}</div>
        <p class="muted" style="font-size:12.5px;margin-top:8px">💡 Pour ouvrir toute l'application en direct sur l'ordinateur : <b>${escapeHtml(linkApp)}</b></p>
      </div>` : `
      <div class="card" style="background:var(--warning-soft);border-color:var(--warning)">
        <p style="margin:0"><b>ℹ️ Mode Wi-Fi direct :</b> disponible depuis l'application Android <b>Yanis Handisport</b> connectée au Wi-Fi ou partage de connexion.</p>
      </div>`}
    <div class="card">
      <h4>📤 Option 2 — Sans même Wi-Fi (USB, Mail, Drive, Quick Share)</h4>
      <p class="muted" style="margin:4px 0 10px">Génère une fiche A4 illustrée autonome qui s'ouvre d'un double-clic sur n'importe quel PC avec un gros bouton « Imprimer » :</p>
      <button class="btn" onclick="yhExportSeanceOrdi('${sid}')">📤 Envoyer / Télécharger la fiche A4 pour l'ordi</button>
    </div>`);
}
