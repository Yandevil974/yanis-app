/* ============================================================================
   YANIS HANDISPORT — SAISIE YANIS (ORALE/ÉCRITE), PLATEAU, CHRONO TERRAIN,
   FUSION INTELLIGENTE TÉLÉPHONE ↔ ORDI, PONT NATIF ANDROID & WI-FI SYNC
   ============================================================================ */

let yhYanisSubTab = "dictee";
let yhParsedDrafts = [];
let yhPlateauDisc = "boccia";
let yhPlateauGroupe = "";

function yhNorm(s){
  return String(s||"").toLowerCase()
    .normalize("NFD").replace(/[\u0300-\u036f]/g,"")
    .replace(/['’`\-_/]/g," ")
    .replace(/\s+/g," ").trim();
}

function yhAthleteDisplayName(a){
  if(!a) return "";
  return ((a.prenom||"")+" "+(a.nom||"")).trim() || a.nom || a.prenom || "Sans nom";
}

/* Clé phonétique française tolérante à la dictée vocale (Noham <-> Noam, Noah <-> Noa, Mathéo <-> Matteo <-> Mateo, Kylian <-> Kilian, Raphaël <-> Rafael…) */
function yhPhoneticKey(word){
  let s = yhNorm(word).replace(/\s+/g,"");
  if(!s) return "";
  s = s.replace(/ph/g, "f")
       .replace(/qu/g, "k")
       .replace(/ck/g, "k")
       .replace(/c([aoulr])/g, "k$1")
       .replace(/c([eiy])/g, "s$1")
       .replace(/gu([eiy])/g, "g$1")
       .replace(/ch([lrmn])/g, "k$1")
       .replace(/ch/g, "\x01")
       .replace(/h/g, "")
       .replace(/\x01/g, "ch")
       .replace(/y/g, "i")
       .replace(/eau/g, "o")
       .replace(/au/g, "o")
       .replace(/(.)\1+/g, "$1");
  return s;
}

function yhEditDistLeq1(a, b){
  if(a === b) return true;
  const la = a.length, lb = b.length;
  if(Math.abs(la - lb) > 1) return false;
  let i = 0, j = 0, diffs = 0;
  while(i < la && j < lb){
    if(a[i] === b[j]){ i++; j++; }
    else {
      diffs++;
      if(diffs > 1) return false;
      if(la > lb) i++;
      else if(lb > la) j++;
      else { i++; j++; }
    }
  }
  if(i < la || j < lb) diffs++;
  return diffs <= 1;
}

const YH_SPOKEN_STOPWORDS = new Set([
  "enregistre","note","notes","ajoute","saisis","mets","met","rentre","inscris","pour","dans","avec","chez","par",
  "lance","lancer","lancers","lances","tir","tirs","vortex","boccia","bocia","botia","sarbacane","sarbacanes",
  "course","fauteuil","marche","marchee","debout","plat","sprint","endurance","saut","longueur",
  "balle","lestee","leste","medecine","medicine","ball","javelot","fusee","mousse","developpe","couche","jnah","powerlifting",
  "cyclisme","tricycle","velo","handbike","handisport",
  "metre","metres","centimetre","centimetres","point","points","seconde","secondes","minute","minutes","kilo","kilos",
  "poids","corps","charge","cotation","essai","essais","record","meilleur","score","temps","distance","resultat","performance",
  "date","hier","avant","aujourd","hui","aujourdhui","lundi","mardi","mercredi","jeudi","vendredi","samedi","dimanche",
  "janvier","janv","fevrier","fevr","fev","mars","avril","avr","mai","juin","juillet","juil","aout","septembre","sept","octobre","oct","novembre","nov","decembre","dec",
  "entrainement","competition","championnat","officiel","tournoi","test","evaluation","bilan",
  "gymnase","stade","piste","salle","dojo","terrain","exterieur","club","sessad","iem","lieu","jeune","jeunes","groupe",
  "virgule","demi","demie","sur","premier"
]);

function yhAthleteNameTokens(a){
  const rawParts = [yhNorm(a.prenom), yhNorm(a.nom)].filter(Boolean);
  const tokens = new Set();
  for(const part of rawParts){
    tokens.add(part);
    for(const w of part.split(" ")){
      if(w.length >= 2) tokens.add(w);
    }
  }
  return [...tokens];
}

/* Recherche un jeune sans jamais confondre deux homonymes, avec tolérance vocale (Noham/Noam, Noah/Noa, Mathéo/Matteo…) */
function yhMatchAthlete(query){
  const q = yhNorm(query);
  if(!q) return { status:"unknown", athlete:null, candidates:[] };
  const aths = state.athletes || [];
  // 1) Correspondance exacte prénom+nom ou nom+prénom
  const fullExact = aths.filter(a=>{
    const pn = yhNorm((a.prenom||"")+" "+(a.nom||""));
    const np = yhNorm((a.nom||"")+" "+(a.prenom||""));
    return q === pn || q === np;
  });
  if(fullExact.length === 1) return { status:"exact", athlete:fullExact[0], candidates:fullExact };
  if(fullExact.length > 1) return { status:"ambiguous", athlete:null, candidates:fullExact };

  // 2) Correspondance exacte sur prénom, nom ou sous-mot
  const partExact = aths.filter(a=> yhAthleteNameTokens(a).includes(q));
  if(partExact.length === 1) return { status:"exact", athlete:partExact[0], candidates:partExact };
  if(partExact.length > 1) return { status:"ambiguous", athlete:null, candidates:partExact };

  // 3) Correspondance phonétique française (ex: Noham <-> Noam)
  const qPh = yhPhoneticKey(q);
  if(qPh.length >= 3){
    const phHits = aths.filter(a=>{
      const pnPh = yhPhoneticKey((a.prenom||"")+" "+(a.nom||""));
      const npPh = yhPhoneticKey((a.nom||"")+" "+(a.prenom||""));
      if(qPh === pnPh || qPh === npPh) return true;
      return yhAthleteNameTokens(a).some(t => t.length >= 3 && yhPhoneticKey(t) === qPh);
    });
    if(phHits.length === 1) return { status:"exact", athlete:phHits[0], candidates:phHits };
    if(phHits.length > 1) return { status:"ambiguous", athlete:null, candidates:phHits };
  }

  // 4) Préfixe ou proximité orthographique (distance <= 1 sur >= 4 lettres)
  if(q.length >= 3){
    const pref = aths.filter(a=>{
      const pn = yhNorm((a.prenom||"")+" "+(a.nom||""));
      const np = yhNorm((a.nom||"")+" "+(a.prenom||""));
      if(pn.startsWith(q) || np.startsWith(q)) return true;
      return yhAthleteNameTokens(a).some(t =>
        t.startsWith(q) || (q.length >= 4 && t.length >= 4 && (yhEditDistLeq1(q, t) || (qPh.length >= 4 && yhEditDistLeq1(qPh, yhPhoneticKey(t)))))
      );
    });
    if(pref.length === 1) return { status:"exact", athlete:pref[0], candidates:pref };
    if(pref.length > 1) return { status:"ambiguous", athlete:null, candidates:pref };
  }
  return { status:"unknown", athlete:null, candidates:[] };
}

/* Table ordonnée des alias disciplines (les plus spécifiques d'abord, y compris "lancé de vortex", "tir à la sarbacane"…) */
const YH_DISC_PATTERNS = [
  { disc:"courseFauteuil50", re:/\b(course\s*fauteuil\s*50\s*(?:m|metres?)?|(?:course\s*)?50\s*(?:m|metres?)?\s*fauteuil|fauteuil\s*50\s*(?:m|metres?)?|sprint\s*fauteuil)\b/i },
  { disc:"courseMarchee50", re:/\b(course\s*marchee?\s*50\s*m?|marche\s*50\s*m?|50\s*m?\s*marchee?|50\s*m?\s*debout|course\s*debout\s*50\s*m?|course\s*50\s*(?:metres?|m)\b(?!\s*fauteuil))\b/i },
  { disc:"course100", re:/\b(course\s*100\s*m?|100\s*m\s*plat|sprint\s*100\s*m?|100\s*metres?|100m)\b/i },
  { disc:"tricycle2400", re:/\b(tricycle\s*2\s*400\s*m?|2\s*400\s*m?\s*tricycle|tricycle\s*endurance)\b/i },
  { disc:"tricycle200", re:/\b(tricycle\s*200\s*m?|200\s*m?\s*tricycle|tricycle\s*sprint|tricycle)\b/i },
  { disc:"cyclisme2400", re:/\b(cyclisme\s*2\s*400\s*m?|velo\s*2\s*400\s*m?|handbike\s*2\s*400\s*m?|2\s*400\s*m?\s*(?:cyclisme|velo|handbike))\b/i },
  { disc:"cyclisme200", re:/\b(cyclisme\s*200\s*m?|velo\s*200\s*m?|handbike\s*200\s*m?|200\s*m?\s*(?:cyclisme|velo|handbike)|cyclisme|handbike)\b/i },
  { disc:"developpeCouche", re:/\b(developpe\s*couche|dev\s*couche|powerlifting|para\s*powerlifting|banc\s*jnah|jnah|\bdc\b)\b/i },
  { disc:"balleLestee", re:/\b((?:lancers?|lances?)\s*(?:de\s*)?balle\s*lestee?|balle\s*lestee?|medecine\s*ball|medicine\s*ball|(?:lancers?|lances?)\s*(?:de\s*)?balle)\b/i },
  { disc:"javelotFusee", re:/\b((?:lancers?|lances?)\s*(?:de\s*)?javelot(?:\s*fusee?|\s*mousse)?|javelot\s*fusee?|javelot\s*mousse|javelot|fusee)\b/i },
  { disc:"sautLongueur", re:/\b(saut\s*(?:en\s*)?longueur|longueur)\b/i },
  { disc:"sarbacane", re:/\b((?:tirs?\s*(?:a\s*la\s*|de\s*)?)?sarbacanes?)\b/i },
  { disc:"boccia", re:/\b(boccia|bocia|botia)\b/i },
  { disc:"vortex", re:/\b((?:lancers?|lances?)\s*(?:de\s*)?vortex|vortex)\b/i }
];

const YH_FR_MONTHS = {
  janvier:1, janv:1,
  fevrier:2, fevr:2, fev:2,
  mars:3,
  avril:4, avr:4,
  mai:5,
  juin:6,
  juillet:7, juil:7,
  aout:8,
  septembre:9, sept:9,
  octobre:10, oct:10,
  novembre:11, nov:11,
  decembre:12, dec:12
};

function yhBuildValidDateISO(year, month, day){
  if(month < 1 || month > 12 || day < 1 || day > 31) return null;
  const iso = `${year}-${String(month).padStart(2,"0")}-${String(day).padStart(2,"0")}`;
  const dt = new Date(`${iso}T12:00:00`);
  if(isNaN(dt.getTime()) || dt.getMonth() + 1 !== month || dt.getDate() !== day) return null;
  return iso;
}

/* Extrait et retire la date parlée ou écrite ("le 12 octobre", "1er octobre", "mardi 12/10", "12/10/2026", "hier"…) AVANT les performances ! */
function yhExtractAndStripDate(work){
  let dateISO = todayISO();
  let txt = String(work || "");
  const now = new Date();

  // 1) "avant-hier" / "hier" / "aujourd'hui"
  if(/\bavant[\s\-]hier\b/i.test(txt)){
    const d = new Date(now); d.setDate(d.getDate() - 2);
    dateISO = d.toISOString().slice(0,10);
    txt = txt.replace(/\bavant[\s\-]hier\b/ig, " ");
    return { dateISO, text: txt };
  }
  if(/\bhier\b/i.test(txt)){
    const d = new Date(now); d.setDate(d.getDate() - 1);
    dateISO = d.toISOString().slice(0,10);
    txt = txt.replace(/\bhier\b/ig, " ");
    return { dateISO, text: txt };
  }
  if(/\baujourd\s*['’]?\s*hui\b/i.test(txt)){
    txt = txt.replace(/\baujourd\s*['’]?\s*hui\b/ig, " ");
    return { dateISO, text: txt };
  }

  // 2) Date parlée en français avec nom de mois : "le 12 octobre", "lundi 1er octobre 2026", "premier octobre"…
  const monthRe = /(?:(?:\ble|\bdu|\ben\s+date\s+du|\bdate\s*:?)\s+)?(?:(?:lundi|mardi|mercredi|jeudi|vendredi|samedi|dimanche)\s+)?(?:\ble\s+)?(\b1er\b|\bpremier\b|\b[0-3]?\d)\s+(janvier|janv\.?|f[eé]vrier|f[eé]vr?\.?|mars|avril|avr\.?|mai|juin|juillet|juil\.?|ao[uû]t|septembre|sept\.?|octobre|oct\.?|novembre|nov\.?|d[eé]cembre|d[eé]c\.?)(?:\s+(20\d{2}))?\b/i;
  const mMonth = txt.match(monthRe);
  if(mMonth){
    const rawDay = yhNorm(mMonth[1]);
    const day = (rawDay === "1er" || rawDay === "premier") ? 1 : parseInt(rawDay, 10);
    const mKey = yhNorm(mMonth[2].replace(/\.$/,""));
    const month = YH_FR_MONTHS[mKey] || 0;
    let year = mMonth[3] ? parseInt(mMonth[3], 10) : now.getFullYear();
    if(!mMonth[3]){
      const candidate = new Date(year, month - 1, day, 12, 0, 0);
      if(candidate.getTime() - now.getTime() > 60 * 86400 * 1000) year -= 1;
    }
    const built = yhBuildValidDateISO(year, month, day);
    if(built){
      dateISO = built;
      txt = txt.replace(mMonth[0], " ");
      return { dateISO, text: txt };
    }
  }

  // 3) Date numérique ISO "2026-10-12"
  const mIso = txt.match(/(?:(?:\ble|\bdu|\bdate\s*:?)\s+)?\b(20\d{2})-(\d{1,2})-(\d{1,2})\b/i);
  if(mIso){
    const built = yhBuildValidDateISO(parseInt(mIso[1],10), parseInt(mIso[2],10), parseInt(mIso[3],10));
    if(built){
      dateISO = built;
      txt = txt.replace(mIso[0], " ");
      return { dateISO, text: txt };
    }
  }

  // 4) Date numérique française "12/10/2026" ou "12/10/26"
  const mSlashYear = txt.match(/(?:(?:\ble|\bdu|\bdate\s*:?)\s+)?\b(\d{1,2})[\/\-](\d{1,2})[\/\-](20\d{2}|\d{2})\b/i);
  if(mSlashYear){
    const yrRaw = parseInt(mSlashYear[3], 10);
    const yr = yrRaw < 100 ? 2000 + yrRaw : yrRaw;
    const built = yhBuildValidDateISO(yr, parseInt(mSlashYear[2],10), parseInt(mSlashYear[1],10));
    if(built){
      dateISO = built;
      txt = txt.replace(mSlashYear[0], " ");
      return { dateISO, text: txt };
    }
  }

  // 5) Date courte précédée de "le" / "du" / "date" ("le 12/10") — sans confondre "8/10" ou "3,5/4"
  const mShortDate = txt.match(/\b(?:le|du|date\s*:?)\s*(\d{1,2})[\/\-](\d{1,2})\b/i);
  if(mShortDate){
    const built = yhBuildValidDateISO(now.getFullYear(), parseInt(mShortDate[2],10), parseInt(mShortDate[1],10));
    if(built){
      dateISO = built;
      txt = txt.replace(mShortDate[0], " ");
      return { dateISO, text: txt };
    }
  }

  return { dateISO, text: txt };
}

/* Convertit les mesures parlées ("7m60", "7 m 60", "7 mètres 60", "13s40", "1 min 24", "28kg5", "3 et demi", "7 virgule 60") en décimaux propres */
function yhNormalizeSpokenMeasurements(raw, disc){
  let s = String(raw || "");
  // "7 virgule 60" -> "7.60"
  s = s.replace(/(\d+)\s+virgule\s+(\d+)/gi, "$1.$2");
  // "3 et demi" / "7 mètres et demi" -> "3.5" / "7.5"
  s = s.replace(/(\d+)\s*(?:m|m[eè]tres?|kg|kilos?|pts?|points?|s|sec|secondes?)?\s+et\s+demie?\b/gi, "$1.5");

  // Minutes + secondes pour les disciplines chronométrées : "1 min 24" -> "84 s"
  if(disc && typeof dirOf === "function" && dirOf(disc) === "down"){
    s = s.replace(/(?<![.,\d])(\d+)\s*(?:min|minutes?|mn)\s*(\d{1,2})(?:[.,](\d+))?\s*(?:s|sec|secondes?)?\b/gi, (_, m, sec, dec)=>{
      const total = parseInt(m,10) * 60 + parseInt(sec,10) + (dec ? parseFloat("0."+dec) : 0);
      return total + " s";
    });
  }

  // Mètres + centimètres explicites : "7 m 5 cm" / "7m60cm" -> "7.05 m" / "7.60 m"
  s = s.replace(/(?<![.,\d])(\d+)\s*(?:m|m[eè]tres?)\s*(\d{1,2})\s*(?:cm|centim[eè]tres?)\b/gi, (_, m, cm)=>`${m}.${String(cm).padStart(2,"0")} m`);
  // Mètres collés : "7m60" -> "7.60 m", "7m5" -> "7.5 m"
  s = s.replace(/(?<![.,\d])(\d+)m(\d{1,2})\b/gi, (_, m, cm)=>`${m}.${cm} m`);
  // Mètres parlés espacés : "7 m 60" / "7 mètres 60" -> "7.60 m" (sans toucher à "14,50 m, 15,20 m" ni à "14 m, 15 m")
  s = s.replace(/(?<![.,\d])(\d+)\s+(?:m|m[eè]tres?)\s+(\d{1,2})\b(?!\s*(?:m\b|m[eè]tres?\b|[.,]\d))/gi, (_, m, cm)=>{
    const frac = cm.length === 1 ? ("0" + cm) : cm;
    return `${m}.${frac} m`;
  });

  // Secondes + centièmes/dixièmes : "13s40", "13 s 40", "13 secondes 4" -> "13.40 s"
  s = s.replace(/(?<![.,\d])(\d+)\s*(?:s|sec|secondes?)\s*(\d{1,2})\b(?!\s*(?:s\b|sec\b|secondes?\b|[.,]\d))/gi, "$1.$2 s");

  // Kilos + grammes/demi : "28kg5", "28 kilos 5", "28 kg 500" -> "28.5 kg" (sans toucher à "28 kg note 3,5")
  s = s.replace(/(?<![.,\d])(\d+)\s*(?:kg|kilos?)\s*(\d{1,3})\b(?!\s*(?:kg\b|kilos?\b|note\b|cotation\b|sur\b|\/|x\b|\*|[.,]\d))/gi, (_, kg, g)=>{
    const frac = g.length === 3 ? g.replace(/0+$/,"") || "0" : g;
    return `${kg}.${frac} kg`;
  });

  return s;
}

function yhTitleCaseWords(str){
  return String(str||"").trim().split(/\s+/).filter(Boolean)
    .map(w => w.charAt(0).toUpperCase() + w.slice(1).toLowerCase()).join(" ");
}

/* Recherche dans une phrase complète le sportif (exact -> mot -> phonétique Noham/Noam -> distance <= 1) */
function yhFindAthleteInLine(origLine, norm, aths){
  // 1) Prénom+Nom ou Nom+Prénom exact
  const fullHits = [];
  for(const a of aths){
    const pn = yhNorm((a.prenom||"")+" "+(a.nom||""));
    const np = yhNorm((a.nom||"")+" "+(a.prenom||""));
    if(pn.length >= 3 && new RegExp(`\\b${pn.replace(/[.*+?^${}()|[\]\\]/g,'\\$&')}\\b`).test(norm)){
      fullHits.push(a); continue;
    }
    if(np.length >= 3 && new RegExp(`\\b${np.replace(/[.*+?^${}()|[\]\\]/g,'\\$&')}\\b`).test(norm)){
      fullHits.push(a);
    }
  }
  if(fullHits.length === 1) return { matchedAth: fullHits[0], athStatus: "exact", athCandidates: fullHits };
  if(fullHits.length > 1) return { matchedAth: null, athStatus: "ambiguous", athCandidates: fullHits };

  // 2) Prénom seul, Nom seul ou sous-mot exact (>= 2 lettres)
  const partHits = [];
  for(const a of aths){
    const toks = yhAthleteNameTokens(a);
    if(toks.some(t => t.length >= 2 && new RegExp(`\\b${t.replace(/[.*+?^${}()|[\]\\]/g,'\\$&')}\\b`).test(norm))){
      partHits.push(a);
    }
  }
  if(partHits.length === 1) return { matchedAth: partHits[0], athStatus: "exact", athCandidates: partHits };
  if(partHits.length > 1) return { matchedAth: null, athStatus: "ambiguous", athCandidates: partHits };

  // Jetons candidats de la phrase (hors mots-clés sportifs/dates/nombres)
  const lineWords = norm.split(" ").filter(w => w.length >= 3 && !/^\d/.test(w) && !YH_SPOKEN_STOPWORDS.has(w));

  // 3) Correspondance phonétique française (ex: "Noham" dicté "Noam" ou inversement, "Noah"/"Noa", "Mathéo"/"Matteo")
  const phHits = [];
  for(const a of aths){
    const athPhs = yhAthleteNameTokens(a).filter(t => t.length >= 3).map(yhPhoneticKey).filter(k => k.length >= 3);
    if(lineWords.some(lw => {
      const lwPh = yhPhoneticKey(lw);
      return lwPh.length >= 3 && athPhs.includes(lwPh);
    })){
      phHits.push(a);
    }
  }
  if(phHits.length === 1) return { matchedAth: phHits[0], athStatus: "exact", athCandidates: phHits };
  if(phHits.length > 1) return { matchedAth: null, athStatus: "ambiguous", athCandidates: phHits };

  // 4) Proximité orthographique légère (distance d'édition <= 1 sur mots >= 4 lettres, ex: "Noame" <-> "Noham")
  const fuzzyHits = [];
  for(const a of aths){
    const athToks = yhAthleteNameTokens(a).filter(t => t.length >= 4);
    if(lineWords.some(lw => lw.length >= 4 && athToks.some(at =>
      (lw[0] === at[0] && yhEditDistLeq1(lw, at)) ||
      (yhPhoneticKey(lw)[0] === yhPhoneticKey(at)[0] && yhPhoneticKey(lw).length >= 4 && yhPhoneticKey(at).length >= 4 && yhEditDistLeq1(yhPhoneticKey(lw), yhPhoneticKey(at)))
    ))){
      fuzzyHits.push(a);
    }
  }
  if(fuzzyHits.length === 1) return { matchedAth: fuzzyHits[0], athStatus: "exact", athCandidates: fuzzyHits };
  if(fuzzyHits.length > 1) return { matchedAth: null, athStatus: "ambiguous", athCandidates: fuzzyHits };

  return { matchedAth: null, athStatus: "unknown", athCandidates: [] };
}

function yhExtractSuggestedName(origLine){
  const cleaned = String(origLine||"")
    .replace(/^(?:enregistre|note|notes|ajoute|saisis|mets|met|rentre|inscris|r[eé]sultat\s+(?:de|pour)|performance\s+(?:de|pour)|pour)\s+/i, "")
    .trim();
  const rawWords = cleaned.split(/\s+/);
  const picked = [];
  for(const rw of rawWords){
    const nw = yhNorm(rw);
    if(!nw || /^\d/.test(nw)) break;
    if(YH_SPOKEN_STOPWORDS.has(nw) || ["de","du","des","au","aux","a","en","le","la","les","sur","et"].includes(nw)) break;
    picked.push(rw.replace(/[,:;!?]+$/,""));
    if(picked.length >= 2) break;
  }
  return picked.length ? yhTitleCaseWords(picked.join(" ")) : "";
}

function yhDetectDiscipline(normLine, athlete){
  for(const item of YH_DISC_PATTERNS){
    const m = normLine.match(item.re);
    if(m) return { disc:item.disc, matchedSpan:m[0], ambiguous:false };
  }
  // Cas abrégé "50 m" / "200 m" / "2400 m" -> on regarde les disciplines actives du jeune !
  const act = athlete ? enabledDiscs(athlete) : [];
  if(/\b50\s*(?:m|metres?)\b/.test(normLine)){
    const cands = ["courseFauteuil50","courseMarchee50"].filter(d=>act.includes(d));
    if(cands.length === 1) return { disc:cands[0], matchedSpan:normLine.match(/\b50\s*(?:m|metres?)\b/)[0], ambiguous:false };
    return { disc:"courseFauteuil50", matchedSpan:normLine.match(/\b50\s*(?:m|metres?)\b/)[0], ambiguous:true, choices:["courseFauteuil50","courseMarchee50"] };
  }
  if(/\b2\s*400\s*(?:m|metres?)\b/.test(normLine)){
    const cands = ["cyclisme2400","tricycle2400"].filter(d=>act.includes(d));
    if(cands.length === 1) return { disc:cands[0], matchedSpan:normLine.match(/\b2\s*400\s*(?:m|metres?)\b/)[0], ambiguous:false };
    return { disc:"cyclisme2400", matchedSpan:normLine.match(/\b2\s*400\s*(?:m|metres?)\b/)[0], ambiguous:true, choices:["cyclisme2400","tricycle2400"] };
  }
  if(/\b200\s*(?:m|metres?)\b/.test(normLine)){
    const cands = ["cyclisme200","tricycle200"].filter(d=>act.includes(d));
    if(cands.length === 1) return { disc:cands[0], matchedSpan:normLine.match(/\b200\s*(?:m|metres?)\b/)[0], ambiguous:false };
    return { disc:"cyclisme200", matchedSpan:normLine.match(/\b200\s*(?:m|metres?)\b/)[0], ambiguous:true, choices:["cyclisme200","tricycle200"] };
  }
  return { disc:"", matchedSpan:"", ambiguous:false };
}

/* Analyse une ou plusieurs lignes dictées / écrites en cartes prêtes à vérifier */
function yhParseSmartLines(rawText){
  const lines = String(rawText||"").split(/\n+|;/).map(l=>l.trim()).filter(Boolean);
  const aths = state.athletes || [];
  return lines.map(origLine=>{
    let norm = yhNorm(origLine);
    // 1) Recherche d'un sportif connu dans la phrase (exact, sous-mot, phonétique Noham/Noam, proximité <= 1)
    const found = yhFindAthleteInLine(origLine, norm, aths);
    const matchedAth = found.matchedAth;
    const athStatus = found.athStatus;
    const athCandidates = found.athCandidates;

    // Extrait un prénom/nom potentiel si pas encore créé dans Sportifs (même en minuscules dictées : "noham lancé de vortex…")
    const suggestedNewName = athStatus === "unknown" ? yhExtractSuggestedName(origLine) : "";

    // 2) Discipline (retirée de la chaîne de travail avant extraction des nombres pour ne jamais capter "50" de "50m")
    const dInfo = yhDetectDiscipline(norm, matchedAth);
    const activeDisc = dInfo.disc || (matchedAth && enabledDiscs(matchedAth)[0]) || "boccia";
    let work = origLine;
    if(dInfo.matchedSpan){
      const reSpan = new RegExp(dInfo.matchedSpan.trim().split(/\s+/).join("\\s*"), "ig");
      work = work.replace(reSpan, " ");
    }
    // Retire aussi les intitulés avec accents de la discipline ("lancé de vortex", "tir à la sarbacane", etc.)
    work = work.replace(/\b(course\s*fauteuil\s*50\s*m?|course\s*march[eé]e?\s*50\s*m?|50\s*m\s*(?:fauteuil|march[eé]e?|debout)|course\s*100\s*m?|100\s*m|cyclisme\s*(?:200|2\s*400)\s*m?|tricycle\s*(?:200|2\s*400)\s*m?|d[eé]velopp[eé]\s*couch[eé]|(?:lancers?|lanc[eé]s?)\s*(?:de\s*)?balle\s*lest[eé]e?|balle\s*lest[eé]e?|(?:lancers?|lanc[eé]s?)\s*(?:de\s*)?javelot(?:\s*fus[eé]e?|\s*mousse)?|javelot\s*(?:fus[eé]e?|mousse)|saut\s*(?:en\s*)?longueur|(?:tirs?\s*(?:[aà]\s*la\s*|de\s*)?)?sarbacanes?|boccia|bocia|botia|(?:lancers?|lanc[eé]s?)\s*(?:de\s*)?vortex|vortex)\b/ig, " ");

    // 3) Date parlée ou écrite ("le 12 octobre", "1er octobre", "hier", "12/10/2026", "le 12/10"…) EXTRAITE AVANT LES VALEURS !
    const dtRes = yhExtractAndStripDate(work);
    const dateISO = dtRes.dateISO;
    work = dtRes.text;

    // 4) Normalisation des mesures parlées ("7m60" -> "7.60 m", "7 m 60" -> "7.60 m", "13s40" -> "13.40 s", "1 min 24" -> "84 s", "28kg5" -> "28.5 kg", "7 virgule 60" -> "7.60")
    work = yhNormalizeSpokenMeasurements(work, activeDisc);

    // 5) Type de séance
    let type = "Entraînement";
    if(/\b(comp[eé]tition|championnat|officiel|tournoi)\b/i.test(work)) type = "Compétition";
    else if(/\b(test|[eé]valuation|bilan)\b/i.test(work)) type = "Test";

    // 6) Lieu courant
    let lieu = "";
    const mLieu = work.match(/\b(?:au|à la|a la|lieu\s*:?)\s*(gymnase|stade|piste|salle|dojo|terrain|extérieur|exterieur|club|sessad|iem)\b/i)
               || work.match(/\b(gymnase|stade|piste|salle)\b/i);
    if(mLieu) lieu = mLieu[1].charAt(0).toUpperCase() + mLieu[1].slice(1);

    // 7) Extraction des valeurs selon discipline (Développé couché JNAH vs Standard 1..5 essais)
    let essais = [], dcEssais = [], poidsCorps = null;
    if(activeDisc === "developpeCouche" && dInfo.disc === "developpeCouche"){
      const mPoids = work.match(/\bpoids(?:\s*de\s*corps)?\s*:?\s*(\d+(?:[.,]\d+)?)\s*(?:kg|kilos?)?/i);
      if(mPoids){
        poidsCorps = parseFloat(mPoids[1].replace(",","."));
        work = work.replace(mPoids[0], " ");
      }
      // Cherche les couples "28 kg note 3,5" ou "28x3.5"
      const pairRe = /(\d+(?:[.,]\d+)?)\s*(?:kg|kilos?)?\s*(?:note|cotation|sur\s*4|\/4|x|\*|,|:)?\s*(?:note\s*)?([0-4](?:[.,]\d+)?)(?:\s*\/\s*4)?/ig;
      let mp;
      while((mp = pairRe.exec(work)) !== null && dcEssais.length < 3){
        const ch = parseFloat(mp[1].replace(",","."));
        const nt = parseFloat(mp[2].replace(",","."));
        if(ch > 0 && nt >= 0 && nt <= 4){
          dcEssais.push({ chargeKg: ch, note: nt });
        }
      }
      // Si seule une charge a été donnée sans note (ex: "Léa développé couché 28 kg")
      if(!dcEssais.length){
        const mCh = work.match(/(\d+(?:[.,]\d+)?)\s*(?:kg|kilos?)/i) || work.match(/(\d+(?:[.,]\d+)?)/);
        if(mCh){
          dcEssais.push({ chargeKg: parseFloat(mCh[1].replace(",",".")), note: null });
        }
      }
    } else {
      // Retire "sur 10", "/10", "essai 1" pour éviter de capter les numéros d'essais
      const cleanNums = work
        .replace(/\bessai\s*\d+\b/ig, " ")
        .replace(/\/\s*(?:10|20|4)\b/g, " ");
      const numRe = /\d+(?:[.,]\d+)?/g;
      let mn;
      while((mn = numRe.exec(cleanNums)) !== null){
        const v = parseFloat(mn[0].replace(",","."));
        if(!isNaN(v)) essais.push(v);
      }
    }

    // 8) Commentaire restant nettoyé
    let comm = work
      .replace(/\b(enregistre|note|notes|ajoute|saisis|mets|met|rentre|inscris|pour|au|aux|a|à|de|du|des|en|la|le|les|lancers?|lanc[eé]s?|tirs?|pts?|points?|m[eè]tres?|centim[eè]tres?|cm|m|secondes?|sec|s|minutes?|min|mn|kg|kilos?|entrainement|entraînement|competition|compétition|test|gymnase|stade|piste|salle|aujourd'hui|aujourdhui)\b/ig, " ")
      .replace(/\d+(?:[.,]\d+)?/g, " ")
      .replace(/[,:;—–\-]+/g, " ")
      .replace(/\s+/g, " ").trim();
    if(matchedAth){
      for(const tok of yhAthleteNameTokens(matchedAth)){
        if(tok.length >= 2){
          const reTok = new RegExp(`\\b${tok.replace(/[.*+?^${}()|[\]\\]/g,'\\$&')}\\b`, "ig");
          comm = comm.replace(reTok, " ");
        }
      }
      // Retire aussi une éventuelle variante phonétique parlée du prénom dans la phrase (ex: "Noam" quand la fiche est "Noham")
      const athPhSet = new Set(yhAthleteNameTokens(matchedAth).filter(t=>t.length>=3).map(yhPhoneticKey));
      comm = comm.split(/\s+/).filter(w => {
        const wPh = yhPhoneticKey(w);
        return !(wPh.length >= 3 && athPhSet.has(wPh));
      }).join(" ").trim();
    } else if(suggestedNewName){
      for(const sw of suggestedNewName.split(/\s+/)){
        const reSw = new RegExp(`\\b${sw.replace(/[.*+?^${}()|[\]\\]/g,'\\$&')}\\b`, "ig");
        comm = comm.replace(reSw, " ");
      }
      comm = comm.replace(/\s+/g, " ").trim();
    }

    return {
      id: uid(),
      raw: origLine,
      athleteId: matchedAth ? matchedAth.id : (athCandidates[0] ? athCandidates[0].id : ""),
      athStatus,
      athCandidates: athCandidates.map(c=>c.id),
      suggestedNewName,
      disc: activeDisc,
      discDetected: !!dInfo.disc,
      discAmbiguous: !!dInfo.ambiguous,
      date: dateISO,
      lieu,
      type,
      essais,
      dcEssais,
      poidsCorps,
      commentaire: comm
    };
  });
}

/* Enregistrement unifié & sécurisé d'une performance (utilisé par Saisie YANIS, Plateau et Pont Android) */
function yhRecordVerifiedPerformance(entry){
  const a = getAthlete(entry.athleteId);
  if(!a) return { ok:false, error:"Sportif introuvable." };
  const disc = entry.disc;
  if(!DISCIPLINES[disc]) return { ok:false, error:"Discipline invalide." };

  const wasDisabled = !(a.disciplines && a.disciplines[disc]);
  if(!a.disciplines) a.disciplines = {};
  a.disciplines[disc] = true;
  if(!a.performances) a.performances = {};
  if(!Array.isArray(a.performances[disc])) a.performances[disc] = [];

  const prevValues = allPerfs(a, disc).map(x=>perfValue(x, disc)).filter(v=>typeof v==="number" && !isNaN(v));
  const dir = dirOf(disc);
  const prevBest = prevValues.length ? (dir==="down" ? Math.min(...prevValues) : Math.max(...prevValues)) : null;

  let perfObj = null, bestVal = null;

  if(disc === "developpeCouche"){
    const sexe = jnahSexeNorm(a.sexe);
    const datePerf = entry.date || todayISO();
    const ageEff = jnahAgeAt(a.dateNaissance, datePerf);
    const cat = jnahCategorieFromAge(ageEff);
    const poids = (entry.poidsCorps!=null && !isNaN(entry.poidsCorps) && entry.poidsCorps>0) ? Number(entry.poidsCorps) : Number(a.poidsKg);
    if(!sexe) return { ok:false, error:`Renseignez le sexe (H/F) sur le profil de ${yhAthleteDisplayName(a)} pour calculer le score JNAH.` };
    if(!(poids>0)) return { ok:false, error:`Indiquez le poids de corps (kg) de ${yhAthleteDisplayName(a)} pour le score JNAH.` };
    const validDc = (entry.dcEssais||[]).filter(e=>e && e.chargeKg>0 && e.note!=null && !isNaN(e.note) && e.note>=0 && e.note<=4);
    if(!validDc.length) return { ok:false, error:`Au développé couché JNAH, indiquez la charge (kg) ET la note technique sur 4 (ex : 28 kg note 3,5).` };
    const essais3 = [0,1,2].map(i => validDc[i] ? { chargeKg:Number(validDc[i].chargeKg), note:Number(validDc[i].note) } : { chargeKg:0, note:0 });
    const r = jnahMeilleurScore(essais3, poids, sexe, cat);
    if(!r.meilleur || !(r.meilleur.brut>0)) return { ok:false, error:`Saisissez au moins un essai valide (charge > 0 et note > 0).` };
    bestVal = r.meilleur.score;
    if(a.poidsKg == null || a.poidsKg === "") a.poidsKg = poids;
    const details = {
      chargeMaximale: r.meilleur.chargeKg,
      poidsCorps: poids,
      categorieJnah: cat,
      coefficient: r.coefficient!=null ? Math.round(r.coefficient*100000)/100000 : "",
      essai1: essais3[0].chargeKg ? `${essais3[0].chargeKg} kg / ${essais3[0].note}` : "",
      essai2: essais3[1].chargeKg ? `${essais3[1].chargeKg} kg / ${essais3[1].note}` : "",
      essai3: essais3[2].chargeKg ? `${essais3[2].chargeKg} kg / ${essais3[2].note}` : "",
      essais: essais3,
      sexe,
      observations: entry.commentaire || ""
    };
    perfObj = {
      id: uid(),
      date: datePerf,
      lieu: entry.lieu || "",
      type: entry.type || "Entraînement",
      objectifSeance: entry.objectifSeance || "",
      valeur: bestVal,
      commentaire: entry.commentaire || "",
      details,
      source: entry.source || "Saisie YANIS"
    };
  } else {
    const vals = (entry.essais||[]).filter(v=>v!==null && v!=='' && v!==undefined).map(Number).filter(Number.isFinite);
    if(!vals.length) return { ok:false, error:"Aucune valeur numérique détectée pour cet enregistrement." };
    if(disc==='sarbacane' && vals.some(v=>v<0)) return {ok:false,error:'Les points ne peuvent pas être négatifs.'};
    const essaisObj = vals.map((v, idx)=>({ n: idx+1, v }));
    bestVal = disc==='sarbacane' ? vals.reduce((sum,v)=>sum+v,0) : (dir==="down" ? Math.min(...vals) : Math.max(...vals));
    const moy = Math.round((vals.reduce((s,v)=>s+v,0)/vals.length)*100)/100;
    const details = {
      [DISCIPLINES[disc].primary]: bestVal,
      essais: essaisObj,
      nbEssais: essaisObj.length,
      moyenne: moy,
      ...(disc==='sarbacane' ? {} : {meilleurLancer:bestVal, meilleurSaut:bestVal, meilleurTemps:bestVal, meilleurScore:bestVal})
    };
    perfObj = {
      id: uid(),
      date: entry.date || todayISO(),
      lieu: entry.lieu || "",
      type: entry.type || "Entraînement",
      objectifSeance: entry.objectifSeance || "",
      valeur: bestVal,
      commentaire: entry.commentaire || "",
      details,
      source: entry.source || "Saisie YANIS"
    };
  }

  a.performances[disc].push(perfObj);
  a.performances[disc].sort((x,y)=>String(x.date||"").localeCompare(String(y.date||"")));
  a.dateMaj = todayISO();
  const isRecord = prevBest != null ? (dir==="down" ? bestVal < prevBest : bestVal > prevBest) : true;

  if(!Array.isArray(state.yanisLog)) state.yanisLog = [];
  const nbTries = disc==="developpeCouche" ? (perfObj.details.essais||[]).filter(e=>e.chargeKg>0).length : ((perfObj.details.essais||[]).length);
  const summary = `${yhAthleteDisplayName(a)} · ${DISCIPLINES[disc].name} : ${fmtNum(bestVal)} ${unitOf(disc)}${nbTries>1?` (${nbTries} essais)`:""}${isRecord && prevBest!=null?" 🏆 Record !":""}`;
  state.yanisLog.unshift({
    logId: uid(),
    ts: new Date().toISOString(),
    source: entry.source || "Saisie YANIS",
    athleteId: a.id,
    athleteName: yhAthleteDisplayName(a),
    disc: disc,
    perfId: perfObj.id,
    wasDisabled: wasDisabled,
    summary: summary
  });
  if(state.yanisLog.length > 80) state.yanisLog.length = 80;
  saveState();
  return { ok:true, athlete:a, disc, perf:perfObj, bestVal, isRecord, prevBest, wasDisabled, summary };
}

function yhUndoLog(logId){
  if(!Array.isArray(state.yanisLog)) return;
  const idx = state.yanisLog.findIndex(x=>x.logId===logId);
  if(idx < 0) return;
  const item = state.yanisLog[idx];
  const a = getAthlete(item.athleteId);
  if(a && a.performances && Array.isArray(a.performances[item.disc])){
    a.performances[item.disc] = a.performances[item.disc].filter(p=>p.id !== item.perfId);
  }
  state.yanisLog.splice(idx, 1);
  saveState();
  toast("Enregistrement annulé : "+item.summary, "warning");
  renderYanisView();
}

/* ---------------- INTERFACE ONGLET 🎙️ SAISIE YANIS & TERRAIN ---------------- */
function renderYanisView(){
  if(yhYanisSubTab!=='individuelle' && typeof yhTabataTimer!=='undefined' && yhTabataTimer.running) yhTabataReset();
  const root = document.getElementById("yanisViewBody");
  if(!root) return;
  const logCount = (state.yanisLog||[]).length;
  document.getElementById("yanisSubnav").innerHTML = [
    { k:"dictee", l:"✍️ Saisie écrite / Dictée" },
    { k:"plateau", l:"👥 Saisie Groupe / Plateau" },
    { k:"seance5", l:"🌟 Séance multi-activités + Goûter + Images" },
    { k:"individuelle", l:"👤 Séance individuelle + Tabata" },
    { k:"jeux", l:"🎲 Jeux et variantes" },
    { k:"mesexercices", l:"📝 Mes exercices & objectifs" },
    { k:"presences", l:"📋 Présences / absences" },
    { k:"journal", l:`🕒 Journal YANIS (${logCount})` }
  ].map(t=>`<button class="${yhYanisSubTab===t.k?'active':''}" onclick="yhYanisSubTab='${t.k}';renderYanisView()">${t.l}</button>`).join("");

  if(yhYanisSubTab === "dictee") yhRenderDicteeTab(root);
  else if(yhYanisSubTab === "plateau") yhRenderPlateauTab(root);
  else if(yhYanisSubTab === "seance5") yhRenderSeance5Tab(root);
  else if(yhYanisSubTab === "individuelle") yhRenderIndividualTab(root);
  else if(yhYanisSubTab === "presences") yhRenderAttendanceTab(root);
  else if(yhYanisSubTab === "jeux") yhRenderGamesTab(root);
  else if(yhYanisSubTab === "mesexercices") yhRenderMyExercises(root);
  else yhRenderJournalTab(root);
}

function yhRenderDicteeTab(root){
  root.innerHTML = `<div class="card">
    <h3>✍️ Saisie écrite &amp; Dictée vocale intelligente</h3>
    <p class="muted" style="margin:0 0 10px">Écrivez ou dictez en 1 clic <b>une ou plusieurs lignes d'un coup</b>. Vous vérifiez la fiche cible avant d'enregistrer : aucune erreur de jeune ni de discipline !</p>
    <textarea id="yhSmartInput" rows="4" placeholder="Exemples (1 ligne par jeune) :&#10;Léa vortex 13,80 14,50 14,10 au gymnase bonne amplitude&#10;Hugo sarbacane 8 9 10 7 8 9&#10;Léa développé couché 28 kg note 3,5"></textarea>
    <p class="muted">Sarbacane : les points des tirs ou des séries saisis sur une même ligne sont additionnés. Pour un total déjà calculé, saisis une seule valeur.</p>
    <div class="btn-row mt">
      <button type="button" class="btn success" onclick="yhStartVoiceDictation('dictee')">🎙️ DICTER À VOIX HAUTE</button>
      <button type="button" class="btn" onclick="yhAnalyzeSmartInput()">🔍 ANALYSER &amp; VÉRIFIER AVANT ENREGISTREMENT</button>
      <button type="button" class="btn secondary" onclick="document.getElementById('yhSmartInput').value='';yhParsedDrafts=[];document.getElementById('yhDraftZone').innerHTML='';">🧹 Effacer</button>
    </div>
    <div id="yhDraftZone" class="mt"></div>
  </div>`;
  if(yhParsedDrafts.length) yhRenderDraftCards();
}

function yhAnalyzeSmartInput(){
  const txt = (document.getElementById("yhSmartInput")||{}).value || "";
  if(!txt.trim()){ toast("Écrivez ou dictez au moins une ligne de résultat.","warning"); return; }
  yhParsedDrafts = yhParseSmartLines(txt);
  yhRenderDraftCards();
}

function yhQuickCreateSuggestedAthlete(idx){
  const d = yhParsedDrafts[idx];
  if(!d || !d.suggestedNewName) return yhCreateQuickAthleteFromDraft(idx);
  const parts = d.suggestedNewName.trim().split(/\s+/);
  const a = blankAthlete();
  a.prenom = parts[0] || "";
  a.nom = parts.length > 1 ? parts.slice(1).join(" ") : "";
  a.disciplines[d.disc || "boccia"] = true;
  state.athletes.push(a);
  saveState();
  // Relie aussi les autres lignes dictées pour ce même jeune !
  yhParsedDrafts.forEach(item=>{
    if(!item.athleteId && item.suggestedNewName && yhPhoneticKey(item.suggestedNewName) === yhPhoneticKey(d.suggestedNewName)){
      item.athleteId = a.id;
      item.athStatus = "exact";
    }
  });
  d.athleteId = a.id;
  d.athStatus = "exact";
  toast(`Sportif « ${yhAthleteDisplayName(a)} » créé et sélectionné ✔`,"success");
  yhRenderDraftCards();
}

function yhCreateQuickAthleteFromDraft(idx){
  const d = yhParsedDrafts[idx];
  if(!d) return;
  const rawName = prompt("Prénom et Nom du nouveau sportif :", d.suggestedNewName || "");
  if(!rawName || !rawName.trim()) return;
  const parts = rawName.trim().split(/\s+/);
  const prenom = parts[0] || "";
  const nom = parts.slice(1).join(" ") || parts[0];
  const a = blankAthlete();
  a.prenom = prenom; a.nom = (parts.length>1 ? nom : "");
  a.disciplines[d.disc || "boccia"] = true;
  state.athletes.push(a);
  saveState();
  d.athleteId = a.id; d.athStatus = "exact";
  toast(`Sportif « ${yhAthleteDisplayName(a)} » créé ✔`,"success");
  yhRenderDraftCards();
}

function yhRenderDraftCards(){
  const zone = document.getElementById("yhDraftZone");
  if(!zone) return;
  if(!yhParsedDrafts.length){ zone.innerHTML = ""; return; }

  const athOpts = (selId)=>`<option value="">— Choisir le sportif —</option>` +
    state.athletes.map(a=>`<option value="${a.id}" ${a.id===selId?"selected":""}>${escapeHtml(yhAthleteDisplayName(a))}${a.groupe?" ("+escapeHtml(a.groupe)+")":""}</option>`).join("");
  const discOpts = (selD)=>Object.keys(DISCIPLINES).map(k=>`<option value="${k}" ${k===selD?"selected":""}>${DISCIPLINES[k].icon} ${escapeHtml(DISCIPLINES[k].name)} (${DISCIPLINES[k].unit})</option>`).join("");

  zone.innerHTML = `<h4>🔎 Vérification (${yhParsedDrafts.length} ligne${yhParsedDrafts.length>1?"s":""} détectée${yhParsedDrafts.length>1?"s":""})</h4>` +
    yhParsedDrafts.map((d, idx)=>{
      const a = getAthlete(d.athleteId);
      const hasValues = d.disc==="developpeCouche"
        ? (d.dcEssais && d.dcEssais.some(e=>e.chargeKg>0 && e.note!=null))
        : (d.essais && d.essais.length>0);
      const cls = (!a || !hasValues) ? "warn" : "ok";
      const willEnable = a && !(a.disciplines && a.disciplines[d.disc]);
      let valEditor = "";
      if(d.disc === "developpeCouche"){
        const e0 = (d.dcEssais && d.dcEssais[0]) || { chargeKg:"", note:"" };
        const sexe = a ? jnahSexeNorm(a.sexe) : "";
        const pEff = d.poidsCorps || (a && a.poidsKg) || "";
        const catSim = jnahCategorieFromAge(a ? jnahAgeAt(a.dateNaissance, d.date) : 15);
        const simRes = (sexe && pEff>0 && e0.chargeKg>0 && e0.note!=null && e0.note!=="")
          ? jnahMeilleurScore([{chargeKg:Number(e0.chargeKg), note:Number(e0.note)},{chargeKg:0,note:0},{chargeKg:0,note:0}], Number(pEff), sexe, catSim)
          : null;
        const simScore = simRes && simRes.meilleur ? simRes.meilleur.score : null;
        valEditor = `<div class="form-row" style="grid-template-columns:repeat(3,1fr);margin-top:8px">
          <div><label>Charge (kg)</label><input type="text" inputmode="decimal" value="${e0.chargeKg||''}" onchange="yhUpdateDraftDc(${idx},'charge',this.value)"></div>
          <div><label>Note JNAH (/4)</label><input type="text" inputmode="decimal" value="${e0.note!=null?e0.note:''}" placeholder="0 à 4" onchange="yhUpdateDraftDc(${idx},'note',this.value)"></div>
          <div><label>Poids corps (kg)</label><input type="text" inputmode="decimal" value="${pEff}" onchange="yhUpdateDraftDc(${idx},'poids',this.value)"></div>
        </div>
        <div class="muted" style="font-size:12.5px;margin-top:4px">${simScore!=null ? `✅ Score JNAH calculé : <b>${fmtNum(simScore)} pts</b>` : `⚠️ Vérifiez la charge, la note /4, le poids et le sexe du sportif.`}</div>`;
      } else {
        const dir = dirOf(d.disc);
        const best = d.essais.length ? (d.disc==='sarbacane'?d.essais.reduce((s,v)=>s+v,0):(dir==="down"?Math.min(...d.essais):Math.max(...d.essais))) : null;
        valEditor = `<div style="margin-top:8px">
          <label>Essais détectés (${unitOf(d.disc)}) — séparés par espace ${best!=null?`· ${d.disc==='sarbacane'?'Total retenu':'Meilleur retenu'} : <b>${fmtNum(best)} ${unitOf(d.disc)}</b>`:""}</label>
          <input type="text" value="${d.essais.join('  ')}" placeholder="ex : 14.20  14.80  14.50" onchange="yhUpdateDraftEssais(${idx},this.value)">
        </div>`;
      }
      return `<div class="yh-parse-card ${cls}">
        <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap">
          <span class="muted" style="font-size:12.5px">💬 « ${escapeHtml(d.raw)} »</span>
          <button class="btn small danger" onclick="yhParsedDrafts.splice(${idx},1);yhRenderDraftCards()">✕ Retirer</button>
        </div>
        <div class="form-row" style="margin-top:6px">
          <div>
            <label>👤 Jeune ciblé ${d.athStatus==="ambiguous"?'<span class="tag warn">Homonyme : précisez</span>':(!a?'<span class="tag warn">Non présent dans Sportifs</span>':'<span class="tag up">✔ Identifié</span>')}</label>
            <div style="display:flex;gap:6px;flex-wrap:wrap">
              <select style="flex:1;min-width:160px" onchange="yhParsedDrafts[${idx}].athleteId=this.value;yhParsedDrafts[${idx}].athStatus='exact';yhRenderDraftCards()">${athOpts(d.athleteId)}</select>
              ${!a && d.suggestedNewName ? `<button type="button" class="btn small success" onclick="yhQuickCreateSuggestedAthlete(${idx})">➕ Créer « ${escapeHtml(d.suggestedNewName)} »</button>` : ""}
              ${!a ? `<button type="button" class="btn small secondary" onclick="yhCreateQuickAthleteFromDraft(${idx})">${d.suggestedNewName ? "✏️" : "+ Créer"}</button>` : ""}
            </div>
          </div>
          <div>
            <label>🏅 Discipline ${willEnable?'<span class="tag down">+ Sera activée sur sa fiche</span>':""}</label>
            <select onchange="yhParsedDrafts[${idx}].disc=this.value;yhRenderDraftCards()">${discOpts(d.disc)}</select>
          </div>
        </div>
        ${valEditor}
        <div class="form-row" style="grid-template-columns:repeat(3,1fr);margin-top:6px">
          <div><label>📅 Date</label><input type="date" value="${d.date}" onchange="yhParsedDrafts[${idx}].date=this.value"></div>
          <div><label>🏋️ Type</label><select onchange="yhParsedDrafts[${idx}].type=this.value">${["Entraînement","Test","Compétition"].map(t=>`<option ${d.type===t?"selected":""}>${t}</option>`).join("")}</select></div>
          <div><label>🏟️ Lieu</label><input type="text" value="${escapeHtml(d.lieu)}" placeholder="Gymnase / Stade" onchange="yhParsedDrafts[${idx}].lieu=this.value"></div>
        </div>
        <div style="margin-top:6px"><label>📝 Observation</label><input type="text" value="${escapeHtml(d.commentaire)}" onchange="yhParsedDrafts[${idx}].commentaire=this.value"></div>
      </div>`;
    }).join("") +
    `<div class="form-actions mt">
      <button class="btn success" onclick="yhCommitAllDrafts()">✅ ENREGISTRER TOUT DANS LES FICHES EXACTES (${yhParsedDrafts.length})</button>
    </div>`;
}

function yhUpdateDraftEssais(idx, val){
  const d = yhParsedDrafts[idx]; if(!d) return;
  const normVal = yhNormalizeSpokenMeasurements(String(val||""), d.disc);
  d.essais = normVal.match(/\d+(?:[.,]\d+)?/g)?.map(x=>parseFloat(x.replace(",","."))) || [];
  yhRenderDraftCards();
}
function yhUpdateDraftDc(idx, field, val){
  const d = yhParsedDrafts[idx]; if(!d) return;
  if(!d.dcEssais || !d.dcEssais.length) d.dcEssais = [{ chargeKg:0, note:null }];
  const num = parseFloat(String(val||"").replace(",","."));
  if(field==="charge") d.dcEssais[0].chargeKg = isNaN(num)?0:num;
  if(field==="note") d.dcEssais[0].note = isNaN(num)?null:num;
  if(field==="poids") d.poidsCorps = isNaN(num)?null:num;
  yhRenderDraftCards();
}
function yhCommitAllDrafts(){
  let saved = 0, errors = [];
  const remaining = [];
  yhParsedDrafts.forEach(d=>{
    const res = yhRecordVerifiedPerformance({ ...d, source:"Saisie YANIS écrite" });
    if(res.ok) saved++;
    else { errors.push(res.error); remaining.push(d); }
  });
  yhParsedDrafts = remaining;
  if(saved > 0) toast(`✅ ${saved} performance${saved>1?"s":""} enregistrée${saved>1?"s":""} au bon endroit !`, "success");
  if(errors.length) toast("⚠️ "+errors[0], "warning");
  if(!remaining.length){
    const inp = document.getElementById("yhSmartInput"); if(inp) inp.value = "";
  }
  renderYanisView();
}

/* Les autres disciplines conservent leur règle de meilleur essai ; JNAH reste à 3 essais. */
function yhAddPerformanceTrial(disc){
  const box=document.getElementById('yhEssaisInputs'); if(!box) return;
  const n=box.querySelectorAll('input').length+1, wrap=document.createElement('div');
  const label=document.createElement('label'); label.textContent=(disc==='sarbacane'?'Tir / série ':'Essai ')+n;
  const input=document.createElement('input'); input.type='text'; input.inputMode='decimal'; input.id='p_e'+n; input.placeholder='—';
  wrap.appendChild(label); wrap.appendChild(input); box.appendChild(wrap); input.focus();
}

/* ---------------- SOUS-ONGLET 2 : SAISIE GROUPE / PLATEAU ---------------- */
function yhRenderPlateauTab(root){
  const groupes = [...new Set(state.athletes.map(a=>a.groupe).filter(Boolean))];
  const discOpts = Object.keys(DISCIPLINES).map(k=>`<option value="${k}" ${k===yhPlateauDisc?"selected":""}>${DISCIPLINES[k].icon} ${escapeHtml(DISCIPLINES[k].name)} (${DISCIPLINES[k].unit})</option>`).join("");
  const list = state.athletes.filter(a=>!yhPlateauGroupe || a.groupe===yhPlateauGroupe);
  const isDc = yhPlateauDisc === "developpeCouche";

  root.innerHTML = `<div class="card">
    <h3>👥 Saisie Groupe / Plateau sur un seul écran</h3>
    <p class="muted" style="margin:0 0 10px">Idéal sur le terrain avec tes jeunes : choisis la discipline une seule fois, remplis uniquement les jeunes présents et enregistre tout d'un clic.</p>
    <div class="form-row" style="grid-template-columns:repeat(auto-fit,minmax(165px,1fr))">
      <div><label>🏅 Discipline du plateau</label><select id="pl_disc" onchange="yhPlateauDisc=this.value;renderYanisView()">${discOpts}</select></div>
      <div><label>👥 Filtrer par groupe</label><select onchange="yhPlateauGroupe=this.value;renderYanisView()"><option value="">Tous les sportifs (${state.athletes.length})</option>${groupes.map(g=>`<option value="${escapeHtml(g)}" ${yhPlateauGroupe===g?"selected":""}>${escapeHtml(g)}</option>`).join("")}</select></div>
      <div><label>📅 Date</label><input type="date" id="pl_date" value="${todayISO()}"></div>
      <div><label>🏟️ Lieu</label><input type="text" id="pl_lieu" placeholder="Gymnase / Stade"></div>
      <div><label>🏋️ Type</label><select id="pl_type"><option>Entraînement</option><option>Test</option><option>Compétition</option></select></div>
    </div>
    <hr class="hr">
    ${!list.length ? `<div class="empty">Aucun sportif. Créez d'abord vos jeunes dans « 👤 Sportifs ».</div>` :
      list.map(a=> isDc ? `
      <div class="yh-plateau-row" data-aid="${a.id}" style="grid-template-columns:minmax(140px,1.3fr) repeat(3,minmax(90px,1fr)) minmax(120px,1fr)">
        <div class="yh-pl-name">👤 ${escapeHtml(yhAthleteDisplayName(a))} <span class="muted" style="font-size:12px">(${jnahSexeNorm(a.sexe)||"Sexe ?"} · ${a.poidsKg||"Poids ?"} kg)</span></div>
        <input type="text" inputmode="decimal" class="pl-dc-ch" placeholder="Charge kg">
        <input type="text" inputmode="decimal" class="pl-dc-nt" placeholder="Note /4">
        <input type="text" inputmode="decimal" class="pl-dc-pd" value="${a.poidsKg||''}" placeholder="Poids kg">
        <input type="text" class="yh-pl-obs pl-obs" placeholder="Observation…">
      </div>` : `
      <div class="yh-plateau-row" data-aid="${a.id}">
        <div class="yh-pl-name">👤 ${escapeHtml(yhAthleteDisplayName(a))}</div>
        ${[1,2,3,4,5].map(i=>`<input type="text" inputmode="decimal" class="pl-e${i}" placeholder="${yhPlateauDisc==='sarbacane'?'Tir / série':'Essai'} ${i}">`).join("")}
        <input type="text" class="pl-extra" placeholder="Essais supplémentaires séparés par des espaces">
        <input type="text" class="yh-pl-obs pl-obs" placeholder="Observation…">
      </div>`).join("")}
    ${list.length ? `<div class="form-actions mt"><button class="btn success" onclick="yhSavePlateau()">💾 ENREGISTRER TOUT LE PLATEAU</button></div>` : ""}
  </div>`;
}

function yhSavePlateau(){
  const rows = [...document.querySelectorAll(".yh-plateau-row[data-aid]")];
  const date = (document.getElementById("pl_date")||{}).value || todayISO();
  const lieu = (document.getElementById("pl_lieu")||{}).value || "";
  const type = (document.getElementById("pl_type")||{}).value || "Entraînement";
  let count = 0, firstErr = "";
  rows.forEach(r=>{
    const aid = r.dataset.aid;
    const obs = (r.querySelector(".pl-obs")||{}).value || "";
    if(yhPlateauDisc === "developpeCouche"){
      const ch = parseFloat(((r.querySelector(".pl-dc-ch")||{}).value||"").replace(",","."));
      const nt = parseFloat(((r.querySelector(".pl-dc-nt")||{}).value||"").replace(",","."));
      const pd = parseFloat(((r.querySelector(".pl-dc-pd")||{}).value||"").replace(",","."));
      if(isNaN(ch) || ch <= 0) return;
      const res = yhRecordVerifiedPerformance({ athleteId:aid, disc:"developpeCouche", date, lieu, type, dcEssais:[{chargeKg:ch, note:isNaN(nt)?null:nt}], poidsCorps:isNaN(pd)?null:pd, commentaire:obs, source:"Plateau Groupe" });
      if(res.ok){ count++; r.querySelector(".pl-dc-ch").value=""; r.querySelector(".pl-dc-nt").value=""; r.querySelector(".pl-obs").value=""; }
      else if(!firstErr) firstErr = res.error;
    } else {
      const vals = [1,2,3,4,5].map(i=>parseFloat(((r.querySelector(".pl-e"+i)||{}).value||"").replace(",","."))).filter(v=>!isNaN(v));
      const extra=(r.querySelector('.pl-extra')||{}).value||'';
      const chunks=extra.trim()?extra.trim().split(/\s+/):[];
      if(chunks.some(x=>!/^\d+(?:[.,]\d+)?$/.test(x))){ if(!firstErr) firstErr='Vérifie les essais supplémentaires : sépare les nombres par des espaces.'; return; }
      vals.push(...chunks.map(x=>parseFloat(x.replace(',','.'))));
      if(!vals.length) return;
      const res = yhRecordVerifiedPerformance({ athleteId:aid, disc:yhPlateauDisc, date, lieu, type, essais:vals, commentaire:obs, source:"Plateau Groupe" });
      if(res.ok){ count++; [1,2,3,4,5].forEach(i=>{ r.querySelector(".pl-e"+i).value=""; }); r.querySelector('.pl-extra').value=''; r.querySelector(".pl-obs").value=""; }
      else if(!firstErr) firstErr = res.error;
    }
  });
  if(count > 0) toast(`✅ ${count} fiche${count>1?"s":""} mise${count>1?"s":""} à jour avec succès !`, "success");
  else if(firstErr) toast("⚠️ "+firstErr, "warning");
  else toast("Remplissez au moins un jeune avant d'enregistrer.","warning");
}

/* Propositions pour le fractionné après l'échauffement ; l'encadrant choisit les mouvements. */
const YH_TABATA_FORMATS={
  individuel:{label:'Individuel',organisation:'Un participant réalise le mouvement choisi pendant le temps de travail, puis récupère.',points:['Exemple : toucher une cible accessible avec la main, à son rythme, puis se reposer.']},
  collectif:{label:'Collectif',organisation:'Les participants effectuent ensemble un mouvement choisi, chacun à son rythme et avec suffisamment d’espace.',points:['Exemple : montrer la cible colorée annoncée par l’encadrant pendant le travail ; tout le groupe récupère ensuite.']},
  jeu:{label:'Sous forme de jeu',organisation:'Jeu coopératif, sans élimination : chacun participe à son rythme.',points:['Exemple : pendant le travail, toucher ou montrer une couleur annoncée ; pendant la récupération, préparer la couleur suivante.']}
};
function yhCreateIndividualSession(opts){
  const discs=Array.isArray(opts.disciplines)?[...new Set(opts.disciplines)]:[opts.discipline];
  const disc=discs[0], athleteId=String(opts.athleteId||''), format=opts.format||'individuel';
  const work=Number(opts.work), rest=Number(opts.rest), tabata=Number(opts.tabata), warm=Number(opts.warm), relax=Number(opts.relax), atelier=Number(opts.atelier);
  if(!Object.prototype.hasOwnProperty.call(YH_TABATA_FORMATS,format)) return null;
  const proposition=YH_TABATA_FORMATS[format];
  if(!discs.length || discs.some(d=>!Object.prototype.hasOwnProperty.call(DISCIPLINES,d)) || (athleteId && !getAthlete(athleteId)) || ![work,rest,tabata,warm,relax,atelier].every(Number.isInteger) || work<1 || work>600 || rest<1 || rest>600 || [tabata,warm,relax,atelier].some(v=>v<1 || v>120)) return null;
  const ids=athleteId?[athleteId]:[], total=warm+tabata+atelier*discs.length+relax;
  const s=buildSession({mode:'indiv',sportifIds:ids,objectifs:['technique','precision'],disciplines:discs,discipline:disc,date:opts.date||todayISO(),dureeCible:total,cycle:'Séance individuelle',numSeance:(prepa().seances.length||0)+1,recupExoMin:1,recupSerieS:60,transitionS:60});
  s.nbJeunes=1; s.labelGroupe=athleteId?yhAthleteDisplayName(getAthlete(athleteId)):'Séance individuelle';
  s.disciplineNom=discs.map(d=>DISCIPLINES[d].name).join(' · ')+' — individuel'; s.dureeCible=total; s.dureeEstimee=total;
  s.tabata={workSec:work,restSec:rest,durationMin:tabata,format};
  s.plan5Etapes=[
    {cls:'step-warmup',icone:'🔥',titre:'Échauffement',dureeMin:warm,svgKey:'echauffement',organisation:'Échauffement individuel sous supervision.',points:['Mobiliser progressivement et préparer les mouvements retenus par l’encadrant.'],materiel:'Selon les exercices retenus.',critere:'Prêt à commencer sans douleur.'},
    {cls:'step-atelier1',icone:'⏱️',titre:'Tabata / fractionné — '+proposition.label,dureeMin:tabata,svgKey:format==='individuel'?'fractionne-individuel':'fractionne-collectif',aiKind:'fractionne',organisation:proposition.organisation,points:[`Après l’échauffement : alterner ${work} secondes de travail puis ${rest} secondes de récupération pendant ${tabata} minutes au total.`,...proposition.points,`L’encadrant choisit et adapte les mouvements et l’intensité ; arrêter en cas de douleur ou malaise.`,'La dernière phase peut être écourtée quand le temps total est atteint.'],materiel:'Chronomètre et matériel choisi par l’encadrant.',critere:'Respecter les phases et rester à l’écoute des participants.'},
    ...discs.map(d=>{
      const exos=(DISC_EXO[d]||[]).slice(0,3), ped=yhAtelierPedago(d,1,1);
      return {cls:'step-atelier2',icone:DISCIPLINES[d].icon||'🎯',titre:'Atelier individuel — '+DISCIPLINES[d].name,dureeMin:atelier,svgKey:d,disc:d,organisation:'Un sportif, un atelier, sous la supervision de l’encadrant.',points:exos.length?exos.map(e=>`${e.nom} : ${e.consignes||''}`):['Choisir les exercices et le matériel avec l’encadrant.'],materiel:exos.map(e=>e.materiel).filter(Boolean).join(' · ')||ped.materiel,critere:'Geste maîtrisé et sans douleur.'};
    }),
    {cls:'step-cooldown',icone:'🧘',titre:'Relaxation et retour au calme',dureeMin:relax,svgKey:'retourCalme',organisation:'Temps calme individuel.',points:['Respiration calme et relaxation au rythme du participant.'],materiel:'Tapis ou siège si souhaité.',critere:'Retour au calme sans douleur.'}
  ];
  yhAssignSessionGames(s);
  prepa().seances.push(s); saveState(); return s;
}
function yhRenderIndividualTab(root){
  root.innerHTML=`<div class="card"><h3>👤 Séance individuelle</h3><p class="muted">Échauffement, fractionné de 15 minutes par défaut, atelier puis relaxation. L’encadrant choisit les exercices et adapte l’intensité.</p>
  <div class="form-row"><div><label>Sportif (facultatif)</label><select id="yi_ath"><option value="">Sans sportif précisé</option>${state.athletes.map(a=>`<option value="${escapeHtml(String(a.id))}">${escapeHtml(yhAthleteDisplayName(a))}</option>`).join('')}</select></div>
  <div><label>Date</label><input type="date" id="yi_date" value="${todayISO()}"></div></div>
  <fieldset><legend>Disciplines : coche une ou plusieurs activités</legend><div id="yi_disciplines" class="disc-grid">${Object.keys(DISCIPLINES).map((k,i)=>`<label class="disc-toggle"><input type="checkbox" value="${escapeHtml(k)}" ${i===0?'checked':''}> ${escapeHtml(DISCIPLINES[k].name)}</label>`).join('')}</div><p class="muted">Un atelier par discipline, dans l’ordre affiché. Tu peux en cocher autant que nécessaire.</p></fieldset>
  <div class="form-row"><div><label>Échauffement (minutes)</label><input type="number" id="yi_warm" min="1" max="120" value="10"></div>
  <div><label>Fractionné total (minutes)</label><input type="number" id="yi_duration" min="1" max="120" value="15"></div>
  <div><label>Durée de chaque atelier (minutes)</label><input type="number" id="yi_atelier" min="1" max="120" value="20"></div>
  <div><label>Relaxation (minutes)</label><input type="number" id="yi_relax" min="1" max="120" value="10"></div></div>
  <label>Forme de l’exercice de fractionné (après l’échauffement)</label><select id="yi_format"><option value="individuel">Individuel</option><option value="collectif">Collectif</option><option value="jeu">Sous forme de jeu</option></select>
  <p class="muted">Ce choix concerne le fractionné ; la fiche et son atelier restent individuels. L’encadrant organise les participants pour une activité collective ou un jeu.</p>
  <label>Fractionné : travail / récupération en secondes</label><select id="yi_preset" onchange="yhIndividualPreset()"><option value="20/30">20 / 30</option><option value="30/30">30 / 30</option><option value="20/20">20 / 20</option><option value="custom">Personnalisé</option></select>
  <div class="form-row"><div><label>Travail (secondes)</label><input type="number" id="yi_work" value="20" min="1" max="600"></div><div><label>Récupération (secondes)</label><input type="number" id="yi_rest" value="30" min="1" max="600"></div></div>
  <p class="muted">La durée totale comprend travail et récupération. Une phase finale peut être raccourcie.</p>
  <div class="btn-row"><button class="btn success" onclick="yhGenerateIndividual()">💾 Créer et enregistrer la séance</button>
  <button class="btn" onclick="yhGenerateIndividual(true)">✨ Créer la séance et ouvrir les propositions IA</button></div>
  <p class="muted">Le bouton IA crée d'abord la séance, puis ouvre la zone de proposition : choisis le fractionné ou un atelier, vérifie le texte et confirme l'envoi. L'IA ne modifie rien sans validation. Sur Android : YANIS et Handisport à jour, IA configurée et Internet. Sur PC autonome, le pont IA n'est pas disponible.</p>
  <label>Reprendre une séance individuelle enregistrée</label><select id="yi_existing"><option value="">— Choisir une séance —</option>${(prepa().seances||[]).filter(s=>s.mode==='indiv'&&s.plan5Etapes&&s.plan5Etapes.length).slice().reverse().map(s=>`<option value="${escapeHtml(String(s.id))}">${escapeHtml((s.date||'')+' · '+(s.disciplineNom||'Séance individuelle'))}</option>`).join('')}</select>
  <button class="btn secondary" onclick="yhOpenExistingIndividual()">📂 Ouvrir la séance et son IA</button>
  <hr><h4>⏱️ Chronomètre du fractionné</h4><p class="muted">Garde cet écran ouvert : les alertes en arrière-plan ne sont pas garanties. Remets à zéro pour appliquer un nouveau réglage.</p>
  <p id="yi_timer" aria-live="polite">Prêt</p><div class="btn-row"><button class="btn" onclick="yhTabataToggle()">Démarrer / pause</button><button class="btn secondary" onclick="yhTabataReset()">Remettre à zéro</button></div></div><div id="s5_previewZone"></div>`;
}
function yhIndividualPreset(){
  const preset=document.getElementById('yi_preset').value;
  if(preset==='custom') return;
  const [work,rest]=preset.split('/'); document.getElementById('yi_work').value=work; document.getElementById('yi_rest').value=rest;
}
const yhTabataTimer={running:false,elapsed:0,start:0,handle:null,work:0,rest:0,total:0,lastPhase:''};
function yhTabataState(elapsed,work,rest,total){
  const t=Math.max(0,Math.min(elapsed,total));
  if(t>=total) return {phase:'Terminé',remaining:0,totalRemaining:0};
  const inCycle=t%(work+rest), isWork=inCycle<work, remaining=isWork?work-inCycle:work+rest-inCycle;
  return {phase:isWork?'Travail':'Récupération',remaining:Math.min(remaining,total-t),totalRemaining:total-t};
}
function yhTabataTick(){
  const el=document.getElementById('yi_timer');
  if(!el){yhTabataReset();return;}
  const ms=yhTabataTimer.elapsed+(yhTabataTimer.running?performance.now()-yhTabataTimer.start:0);
  const s=yhTabataState(ms/1000,yhTabataTimer.work,yhTabataTimer.rest,yhTabataTimer.total);
  el.textContent=`${s.phase} : ${Math.ceil(s.remaining)} s · temps total restant ${Math.ceil(s.totalRemaining)} s`;
  if(s.phase!==yhTabataTimer.lastPhase && yhTabataTimer.lastPhase) yhVibrate(80);
  yhTabataTimer.lastPhase=s.phase;
  if(s.phase==='Terminé'){clearInterval(yhTabataTimer.handle);yhTabataTimer.handle=null;yhTabataTimer.running=false;yhTabataTimer.elapsed=yhTabataTimer.total*1000;yhSetWake(false);}
}
function yhTabataToggle(){
  if(yhTabataTimer.running){yhTabataTimer.elapsed+=performance.now()-yhTabataTimer.start;yhTabataTimer.running=false;clearInterval(yhTabataTimer.handle);yhSetWake(false);yhTabataTick();return;}
  if(yhTabataTimer.elapsed===0){
    const work=Number(document.getElementById('yi_work').value), rest=Number(document.getElementById('yi_rest').value), minutes=Number(document.getElementById('yi_duration').value);
    if(![work,rest,minutes].every(Number.isInteger)||work<1||work>600||rest<1||rest>600||minutes<1||minutes>120){toast('Vérifie les temps du fractionné.','warning');return;}
    Object.assign(yhTabataTimer,{work,rest,total:minutes*60,lastPhase:''});
  }
  if(yhTabataTimer.elapsed>=yhTabataTimer.total*1000){toast('Remets le chronomètre à zéro avant de recommencer.','warning');return;}
  yhTabataTimer.running=true;yhTabataTimer.start=performance.now();yhSetWake(true);yhTabataTick();yhTabataTimer.handle=setInterval(yhTabataTick,250);
}
function yhTabataReset(){clearInterval(yhTabataTimer.handle);Object.assign(yhTabataTimer,{running:false,elapsed:0,handle:null,work:0,rest:0,total:0,lastPhase:''});yhSetWake(false);const el=document.getElementById('yi_timer');if(el)el.textContent='Prêt';}
function yhGenerateIndividual(openAi=false){
  const val=id=>document.getElementById(id).value;
  const disciplines=[...document.querySelectorAll('#yi_disciplines input:checked')].map(el=>el.value);
  const s=yhCreateIndividualSession({athleteId:val('yi_ath'),disciplines,date:val('yi_date'),warm:val('yi_warm'),tabata:val('yi_duration'),atelier:val('yi_atelier'),relax:val('yi_relax'),work:val('yi_work'),rest:val('yi_rest'),format:val('yi_format')});
  if(!s){toast('Choisis au moins une discipline et vérifie le sportif et les durées.','warning');return null;}
  const existing=document.getElementById('yi_existing');
  if(existing && existing.insertAdjacentHTML){existing.insertAdjacentHTML('beforeend',`<option value="${escapeHtml(String(s.id))}">${escapeHtml((s.date||'')+' · '+s.disciplineNom)}</option>`);existing.value=String(s.id);}
  yhShow5StepPreviewCard(s); toast('Séance individuelle enregistrée.','success');
  if(openAi){const card=document.getElementById('yhAiSessionCard'); if(card && card.scrollIntoView) card.scrollIntoView({behavior:'smooth',block:'start'});}
  return s;
}
function yhOpenExistingIndividual(){
  const sel=document.getElementById('yi_existing'), s=sel && getSeance(sel.value);
  if(!s || s.mode!=='indiv' || !s.plan5Etapes || !s.plan5Etapes.length){toast('Choisis une séance individuelle enregistrée.','warning');return;}
  yhShow5StepPreviewCard(s);
  const card=document.getElementById('yhAiSessionCard'); if(card && card.scrollIntoView) card.scrollIntoView({behavior:'smooth',block:'start'});
}

/* ---------------- SOUS-ONGLET 3 : GÉNÉRATEUR EXPRESS SÉANCE 5 ÉTAPES ILLUSTRÉE ---------------- */
function yhRenderSeance5Tab(root){
  root.innerHTML = `<div class="card">
    <h3>🌟 Séance d'entraînement Groupe — activités au choix + pause goûter + schémas</h3>
    <p class="muted" style="margin:0 0 10px">Choisissez <b>autant de disciplines du catalogue que nécessaire</b> : échauffement, ateliers avant et après le goûter, puis retour au calme. Chaque activité est ajoutée à la fiche illustrée.</p>
    <label>🎙️ Demande rapide en français (facultatif — ou réglez directement ci-dessous)</label>
    <div style="display:flex;gap:8px;flex-wrap:wrap">
      <textarea id="s5_prompt" rows="3" style="flex:1;min-width:240px" placeholder="Ex : groupe du matin de 9h à 11h, goûter à 10h, boccia, vortex, sarbacane, tricycle et course"></textarea>
      <button type="button" class="btn success" onclick="yhStartVoiceDictation('seance5')">🎙️ Dicter la séance</button>
      <button type="button" class="btn secondary" onclick="yhStopSessionDictation()">⏹ Terminer la dictée PC</button>
      <button type="button" class="btn secondary" onclick="yhFillFromPrompt5()">✨ Pré-remplir depuis la phrase</button>
    </div>
    <p class="muted">Dictez en plusieurs passages si nécessaire : chaque passage s’ajoute. Vérifiez le texte et les paramètres avant de générer.</p>
    <div class="form-row mt" style="grid-template-columns:repeat(auto-fit,minmax(145px,1fr))">
      <div><label>Début</label><input type="time" id="s5_start"></div>
      <div><label>Fin</label><input type="time" id="s5_end"></div>
      <div><label>Goûter à</label><input type="time" id="s5_snack"></div>
      <div><label>Groupe</label><select id="s5_group"><option value="">Non précisé</option><option value="matin">Matin</option><option value="apres midi">Après-midi</option></select></div>
    </div>
    <label class="mt">Activités choisies — plus de 5 possibles (cochez ou décochez)</label>
    <div id="s5_disciplines" class="chip-wrap">${Object.keys(DISCIPLINES).map(k=>`<label><input type="checkbox" value="${k}" ${k==="boccia"||k==="vortex"?"checked":""}> ${escapeHtml(DISCIPLINES[k].name)}</label>`).join("")}</div>
    <p class="muted">Si « course » ou « tricycle » est sans distance, vérifiez la variante proposée.</p>
    <div class="form-row mt" style="grid-template-columns:repeat(auto-fit,minmax(160px,1fr))">
      <div><label>👥 Nombre de jeunes</label><input type="number" id="s5_nb" value="5" min="1" max="25"></div>
      <div><label>📅 Date</label><input type="date" id="s5_date" value="${todayISO()}"></div>
    </div>
    <div class="form-row mt" style="grid-template-columns:repeat(5,1fr)">
      <div><label>1. Échauff. (min)</label><input type="number" id="s5_t1" value="10" min="5"></div>
      <div><label>Chaque atelier avant goûter (min)</label><input type="number" id="s5_t2" value="20" min="5"></div>
      <div><label>3. Goûter (min)</label><input type="number" id="s5_t3" value="15" min="5"></div>
      <div><label>Chaque atelier après goûter (min)</label><input type="number" id="s5_t4" value="20" min="5"></div>
      <div><label>5. Calme (min)</label><input type="number" id="s5_t5" value="10" min="5"></div>
    </div>
    <p class="muted">Sans horaires : durée par atelier. Avec horaires : durées réparties automatiquement pour respecter le début, le goûter et la fin.</p>
    <label class="mt">👤 Jeunes présents (optionnel : cochez-les si vous voulez leurs prénoms sur la feuille de pointage)</label>
    <div class="chip-wrap" id="s5_athChips">
      ${state.athletes.map((a,i)=>`<button type="button" class="chip ${i<5?'on':''}" data-aid="${a.id}" onclick="this.classList.toggle('on')">${escapeHtml(yhAthleteDisplayName(a))}</button>`).join("")}
    </div>
    <div class="form-actions mt">
      <button class="btn success" onclick="yhGenerateAndPreview5Step()">🌟 GÉNÉRER LA SÉANCE ILLUSTRÉE</button>
    </div>
  </div>
  <div class="card"><label>Séance illustrée existante</label>
    <select id="yhExistingSession">${prepa().seances.slice().reverse().filter(s=>s.plan5Etapes && s.plan5Etapes.some(st=>st.disc)).map(s=>`<option value="${escapeHtml(String(s.id))}">${escapeHtml((s.date||'')+' · '+(s.disciplineNom||'Séance'))}</option>`).join('')}</select>
    <button class="btn secondary" onclick="yhOpenExistingIllustratedSession()">Ouvrir cette séance</button>
  </div>
  <div id="s5_previewZone"></div>`;
  const last5 = prepa().seances.slice().reverse().find(s=>s.plan5Etapes && s.plan5Etapes.length);
  if(last5) yhShow5StepPreviewCard(last5);
}

// Analyse commune à la saisie et à la transcription ; l'ordre suit la phrase.
function yhParseSessionPrompt(text){
  const p = yhNorm(text).replace(/\b(neuf|dix|onze|douze|treize|quatorze|quinze|seize)\s*heures?\b/g, (_,n)=>({neuf:9,dix:10,onze:11,douze:12,treize:13,quatorze:14,quinze:15,seize:16}[n])+"h");
  const hits=[];
  for(const item of YH_DISC_PATTERNS){
    const m=item.re.exec(p); if(m) hits.push({disc:item.disc, start:m.index, end:m.index+m[0].length});
  }
  const genericCourse=/\bcourse\b/g; let cm;
  while((cm=genericCourse.exec(p))) if(!hits.some(h=>cm.index>=h.start && cm.index<h.end)) hits.push({disc:"course100",start:cm.index,end:cm.index+cm[0].length});
  hits.sort((a,b)=>a.start-b.start || b.end-a.end);
  const discs=[], covered=[];
  for(const h of hits){ if(covered.some(x=>h.start<x.end && h.end>x.start)) continue; covered.push(h); if(!discs.includes(h.disc)) discs.push(h.disc); }
  const timePattern="(\\d{1,2})\\s*(?:h(?:eures?)?|:)\\s*(\\d{1,2})?";
  const timeRe=new RegExp("\\b"+timePattern,"g"); const times=[]; let m;
  while((m=timeRe.exec(p))){ const hour=+m[1], min=+(m[2]||0); if(hour<24 && min<60) times.push({index:m.index, value:String(hour).padStart(2,"0")+":"+String(min).padStart(2,"0")}); }
  const snackMatch=/\b(?:gouter|collation|pause)\b/.exec(p);
  let snack=null;
  if(snackMatch){ const near=times.find(t=>t.index>=snackMatch.index && t.index-snackMatch.index<35); if(near) snack=near.value; }
  const range=times.filter(t=>t.value!==snack || (snackMatch && t.index<snackMatch.index));
  const group=/\b(?:groupe\s*(?:du|de l|de)?\s*)?apres\s*midi\b/.test(p)?"apres midi":/\b(?:groupe\s*(?:du|de)?\s*)?matin\b/.test(p)?"matin":"";
  const n=p.match(/\b(\d{1,2})\s*(?:jeunes?|sportifs?|enfants?|eleves?)\b/);
  return {disciplines:discs, start:range[0]?.value||"", end:range[1]?.value||"", snack, group, nb:n?+n[1]:null};
}
function yhFillFromPrompt5(){
  const raw=(document.getElementById("s5_prompt")||{}).value || "";
  if(!raw.trim()) return;
  const p=yhNorm(raw), parsed=yhParseSessionPrompt(raw);
  document.getElementById("s5_prompt").dataset.analyzed=raw;
  if(parsed.nb) document.getElementById("s5_nb").value=parsed.nb;
  for(const [id,value] of [["s5_start",parsed.start],["s5_end",parsed.end],["s5_snack",parsed.snack],["s5_group",parsed.group]]) if(value) document.getElementById(id).value=value;
  if(parsed.disciplines.length){
    document.querySelectorAll("#s5_disciplines input").forEach(c=>{c.checked=parsed.disciplines.includes(c.value);});
    document.getElementById("s5_disciplines").dataset.order=JSON.stringify(parsed.disciplines);
  }
  const matchedIds=state.athletes.filter(a=>{
    const pr=yhNorm(a.prenom), nm=yhNorm(a.nom);
    return (pr.length>=2 && p.split(/\W+/).includes(pr)) || (nm.length>=2 && p.split(/\W+/).includes(nm));
  }).map(a=>a.id);
  const groupIds=parsed.group ? state.athletes.filter(a=>yhNorm(a.groupe).includes(parsed.group)).map(a=>a.id) : [];
  const ids=matchedIds.length?matchedIds:groupIds;
  if(ids.length){
    document.querySelectorAll("#s5_athChips .chip").forEach(c=>c.classList.toggle("on",ids.includes(c.dataset.aid)));
    if(!parsed.nb) document.getElementById("s5_nb").value=ids.length;
  } else if(parsed.group){
    document.querySelectorAll("#s5_athChips .chip").forEach(c=>c.classList.remove("on"));
    toast("Aucun sportif trouvé dans ce groupe : sélectionnez les présents.","warning");
  }
  toast("Paramètres pré-remplis : vérifiez les variantes et les horaires.","success");
}
function yhGenerateAndPreview5Step(){
  const prompt=document.getElementById("s5_prompt");
  if(prompt.value.trim() && prompt.dataset.analyzed!==prompt.value) yhFillFromPrompt5();
  const nb=parseInt(document.getElementById("s5_nb").value)||5;
  const checked=[...document.querySelectorAll("#s5_disciplines input:checked")].map(c=>c.value);
  let order=[]; try{order=JSON.parse(document.getElementById("s5_disciplines").dataset.order||"[]");}catch(e){}
  const disciplines=[...order.filter(d=>checked.includes(d)),...checked.filter(d=>!order.includes(d))];
  if(!disciplines.length){toast("Choisissez au moins une activité.","warning");return;}
  const start=document.getElementById("s5_start").value, end=document.getElementById("s5_end").value, snack=document.getElementById("s5_snack").value;
  const mins=t=>{const [h,m]=t.split(":").map(Number);return h*60+m;};
  const snackDuration=parseInt(document.getElementById("s5_t3").value)||15;
  if((start||end||snack) && (!start||!end||!snack || mins(end)<=mins(start) || mins(snack)<=mins(start) || mins(snack)+snackDuration>=mins(end))){toast("Indiquez début, fin et goûter cohérents ; le goûter doit finir avant la fin.","warning");return;}
  const checkedIds=[...document.querySelectorAll("#s5_athChips .chip.on")].map(b=>b.dataset.aid);
  const s=yhCreate5StepSession({nbJeunes:nb,sportifIds:checkedIds, disciplines, date:document.getElementById("s5_date").value||todayISO(), group:document.getElementById("s5_group").value, start, end, snack,
    dureeEch:parseInt(document.getElementById("s5_t1").value)||10, dureeAt1:parseInt(document.getElementById("s5_t2").value)||20,
    dureeGouter:snackDuration,dureeAt2:parseInt(document.getElementById("s5_t4").value)||20,dureeCalme:parseInt(document.getElementById("s5_t5").value)||10});
  if(!s){toast("Durée insuffisante pour placer tous les ateliers et la pause.","warning");return;}
  toast("Séance illustrée générée et sauvegardée ✔","success"); yhShow5StepPreviewCard(s);
}

function yhOpenExistingIllustratedSession(){
  const sel=document.getElementById('yhExistingSession'), s=sel && getSeance(sel.value);
  if(!s){ toast('Aucune séance illustrée disponible.', 'warning'); return; }
  yhShow5StepPreviewCard(s);
}

function yhShow5StepPreviewCard(s){
  const z = document.getElementById("s5_previewZone");
  if(!z || !s) return;
  z.innerHTML = `<div class="card">
    <div style="display:flex;justify-content:space-between;align-items:center;gap:10px;flex-wrap:wrap;margin-bottom:12px">
      <h3 style="margin:0">📄 Aperçu prêt à imprimer — ${escapeHtml(s.disciplineNom)}</h3>
      <div class="btn-row">
        <button class="btn" onclick="openImpression('${s.id}','illustree5');impPrint()">🖨️ Imprimer / Enregistrer en PDF</button>
        <button class="btn secondary" onclick="yhShowOrdiWifiLink('${s.id}')">💻 Lien Ordi Wi-Fi</button>
        <button class="btn secondary" onclick="yhExportSeanceOrdi('${s.id}')">📤 Fichier A4 pour Ordi</button>
      </div>
    </div>
    ${yhSessionWorkshopPanel(s)}
    <div class="card" id="yhAiSessionCard">
      <h4>✨ Propositions de YANIS pour l'atelier ou le fractionné</h4>
      <p class="muted">Choisis un atelier ou le fractionné et vérifie le texte avant envoi. L'IA en ligne reçoit ce texte : retire tout nom ou donnée personnelle. Elle propose des idées, à vérifier ; elle ne modifie rien sans ton accord. Nécessite les deux applications, Internet et une IA activée dans YANIS.</p>
      <label>Atelier ou fractionné à améliorer</label>
      <select id="yhAiStep" onchange="yhPrepareAiSession(this.dataset.session)" data-session="${escapeHtml(String(s.id))}">
        ${(s.plan5Etapes||[]).map((st,i)=>(st.disc||st.aiKind==='fractionne'||(s.tabata && st.cls==='step-atelier1' && !st.disc))?`<option value="${i}">${escapeHtml(st.titre||DISCIPLINES[st.disc]?.name||'Atelier')}</option>`:'').join('')}
      </select>
      <button class="btn secondary" type="button" data-session="${escapeHtml(String(s.id))}" onclick="yhAddGoalsToAi(this.dataset.session)">🎯 Ajouter les objectifs au texte IA</button>
      <p class="muted">Facultatif : vérifie et anonymise les objectifs avant l'envoi. Rien n'est envoyé avant confirmation.</p>
      <label>Texte envoyé à l'IA (modifiable)</label>
      <textarea id="yhAiInput" rows="6" maxlength="6000" placeholder="Décris l'atelier sans noms ni données personnelles"></textarea>
      <button class="btn" data-session="${escapeHtml(String(s.id))}" onclick="yhRequestAiSession(this.dataset.session)">✨ Demander une proposition</button>
      <p id="yhAiStatus" class="muted"></p>
      <label>Proposition à relire et corriger avant ajout</label>
      <textarea id="yhAiOutput" rows="6" maxlength="8000" placeholder="La proposition de l'IA apparaîtra ici"></textarea>
      <label>Image à joindre à la proposition</label>
      <select id="yhAiImage" onchange="yhAiImagePreview()"><option value="">Sans image correspondante</option></select>
      <p class="muted">Vérifie que l'image montre bien l'exercice proposé. Choisis « sans image » si aucune ne convient ; l'IA ne crée pas d'image.</p>
      <div id="yhAiImagePreview"></div>
      <button class="btn secondary" data-session="${escapeHtml(String(s.id))}" onclick="yhAcceptAiSession(this.dataset.session)">✅ Valider la proposition et son image</button>
    </div>
    <div class="preview-doc">${yhIllustrated5StepHTML(s)}</div>
  </div>`;
  yhPrepareAiSession(String(s.id));
}

const YH_AI_IMAGE_LIBRARY={
  'individuel-sarbacane':'Sarbacane : tir individuel sur cible',
  'individuel-boccia':'Boccia : lancer individuel vers le jack',
  'individuel-vortex':'Vortex : lancer individuel vers les plots',
  'individuel-courseMarchee50':'Course 50 m : départ et course individuelle',
  'indiv-boccia-couloir':'Boccia individuel : lancer dans un couloir',
  'groupe-boccia-couloir':'Boccia collectif : lancer dans un couloir',
  'indiv-course-portes':'Course individuelle : portes de plots',
  'groupe-course-portes':'Course collective : portes de plots',
  'indiv-tricycle-couloir':'Tricycle individuel : couloir de plots',
  'groupe-tricycle-couloir':'Tricycle collectif : couloir de plots',
  'indiv-balle-lestee-zone':'Balle lestée individuelle : poussée vers une zone',
  'groupe-balle-lestee-zone':'Balle lestée collective : poussée vers une zone',
  'indiv-javelot-zone':'Javelot mousse individuel : lancer vers une zone',
  'groupe-saut-longueur':'Saut en longueur collectif : saut vers la fosse',
  'indiv-velo-couloir':'Vélo individuel : couloir de plots',
  'groupe-velo-couloir':'Vélo collectif : couloir de plots',
  'indiv-saut-longueur':'Saut en longueur individuel : saut vers la fosse',
  'groupe-course-100-reperes':'Course collective : repères sur piste',
  'indiv-course-fauteuil-depart':'Fauteuil individuel : départ au signal',
  'groupe-course-fauteuil-depart':'Fauteuil collectif : départ au signal',
  'groupe-tricycle-tour':'Tricycle collectif : tour de piste',
  'indiv-boccia-deux-zones':'Boccia individuel : viser une zone',
  'groupe-boccia-deux-zones':'Boccia collectif : viser une zone',
  'course-collective-active':'Course collective : plusieurs jeunes courent',
  'fauteuil-collectif-actif':'Course fauteuil collective : plusieurs jeunes roulent',
  'fauteuil-signal-collectif-actif':'Course fauteuil collective : départ au signal',
  'velo-collectif-actif':'Vélo collectif : plusieurs jeunes roulent',
  'tricycle-collectif-actif':'Tricycle collectif : plusieurs jeunes roulent',
  'tricycle-virage-collectif-actif':'Tricycle collectif : virage sur piste',
  'sarbacane-collectif-actif':'Sarbacane collective : tirs vers les cibles',
  'indiv-course-reperes':'Course individuelle : repères sur piste',
  'indiv-fauteuil-reperes':'Course fauteuil individuelle : repères sur piste',
  'indiv-vortex-deux-zones':'Vortex individuel : deux zones de réception',
  'velo-ligne-v11-collectif-actif':'Vélo collectif : lignes de piste',
  'course-reperes-v11-collectif-actif':'Course collective : repère coloré sur piste',
  'boccia-zones-v11-collectif-actif':'Boccia collective : choix de zones',
  'saut-elan-v11-collectif-actif':'Saut collectif : repères et élan',
  'indiv-javelot-couloirs-v10':'Javelot fusée individuel : deux couloirs libres',
  'tricycle-couleurs-v10-collectif-actif':'Tricycle collectif : circuit et repères de couleur',
  'fauteuil-ralentissement-v10-collectif-actif':'Course fauteuil collective : repère de piste et ralentissement',
  'indiv-velo-signal-piste-v9':'Vélo individuel : signal et piste dégagée',
  'indiv-tricycle-signal-piste-v9':'Tricycle individuel : signal et piste dégagée',
  'indiv-vortex-trois-zones-v8':'Vortex individuel : trois zones de réception',
  'velo-circuit-v8-collectif-actif':'Vélo collectif : circuit et repères de couleur',
  'indiv-tricycle-circuit-couleurs-v7':'Tricycle individuel : repères de couleur sur le circuit',
  'indiv-saut-zone-v6':'Saut individuel : zones de réception schématiques',
  'indiv-velo-couleur-v6':'Vélo individuel : couloir de couleur',
  'indiv-tricycle-couleur-v6':'Tricycle individuel : couloir de couleur',
  'indiv-vortex-couloirs-v4':'Vortex individuel : choix d’un couloir',
  'indiv-javelot-couleurs-v4':'Javelot fusée individuel : signal et zones de couleur',
  'indiv-tricycle-ligne-v4':'Tricycle individuel : ligne de piste',
  'indiv-velo-couleurs-v4':'Vélo individuel : repères de couleur en bord de piste',
  'indiv-javelot-deux-zones':'Javelot fusée individuel : zones de réception',
  'indiv-balle-deux-distances':'Balle lestée individuelle : repères de distance',
  'indiv-course-sections':'Course individuelle : repères de piste',
  'indiv-boccia-deux-balles':'Boccia individuelle : deux balles cibles',
  'indiv-boccia-signal':'Boccia individuelle : signal et jack',
  'indiv-velo-arrivee':'Vélo individuel : arrivée sur piste',
  'indiv-tricycle-arrivee':'Tricycle individuel : arrivée sur piste',
  'indiv-saut-elan':'Saut individuel : repères d’élan',
  'indiv-boccia-jack-repere':'Boccia individuelle : viser le jack',
  'indiv-fauteuil-arrivee':'Course fauteuil individuelle : arrivée',
  'tricycle-reperes-collectif-actif':'Tricycle collectif : repères sur circuit',
  'indiv-boccia-balle-cible':'Boccia individuelle : viser une balle au sol',
  'indiv-course-arrivee':'Course individuelle : repère d’arrivée',
  'course-couloirs-collectif-actif':'Course collective : couloirs séparés',
  'indiv-fauteuil-porte':'Fauteuil individuel : porte de plots',
  'indiv-velo-reperes':'Vélo individuel : repères sur le circuit',
  'saut-appel-collectif-actif':'Saut collectif : pistes et fosses séparées',
  'tricycle-signal-collectif-actif':'Tricycle collectif : signal de départ',
  'indiv-tricycle-signal':'Tricycle individuel : départ au signal',
  'indiv-fauteuil-signal-couleur':'Fauteuil individuel : départ au signal visuel',
  'velo-signal-collectif-actif':'Vélo collectif : départ au signal',
  'indiv-tricycle-reperes':'Tricycle individuel : repères du circuit',
  'indiv-balle-signal':'Balle lestée individuelle : signal de départ',
  'indiv-tricycle-portes':'Tricycle individuel : portes de plots',
  'indiv-velo-signal':'Vélo individuel : départ au signal',
  'indiv-saut-appel':'Saut individuel : repère d’appel',
  'indiv-balle-zones':'Balle lestée individuelle : choix de zone',
  'course-signal-collectif-actif':'Course collective : départ au signal',
  'indiv-developpe-illustration':'Développé couché individuel : illustration générale, pas un modèle technique',
  'indiv-boccia-distances':'Boccia individuelle : viser les repères',
  'velo-virage-collectif-actif':'Vélo collectif : virage sur piste',
  'boccia-collectif-actif':'Boccia collectif : joueurs avec leurs balles',
  'balle-lestee-collectif-actif':'Balle lestée collective : jeunes avec leurs balles',
  'boccia-couloir-collectif-actif':'Boccia collectif : joueurs et couloir de plots',
  'tricycle-ligne-v5-collectif-actif':'Tricycle collectif : parcours sur piste en couloirs',
  'course-signal-v5-collectif-actif':'Course collective : signal et couloirs sur piste',
  'course-repere-collectif-actif':'Course collective : courir vers un repère de plots',
  'fauteuil-couloir-collectif-actif':'Fauteuil collectif : parcours avec couloir de plots',
  'tricycle-couloir-collectif-actif':'Tricycle collectif : parcours avec couloir de plots',
  'vortex-couloir-collectif-actif':'Vortex collectif : groupe prêt à lancer dans le couloir',
  'saut-tapis-collectif-actif':'Saut collectif : réception sur tapis',
  'velo-reperes-collectif-actif':'Vélo collectif : repères sur piste',
  'boccia-zones-collectif-actif':'Boccia collectif : groupe et zones colorées',
  'balle-couloir-collectif-actif':'Balle lestée collective : couloirs de plots',
  'indiv-course100-repere':'Course individuelle : repère sur piste',
  'indiv-velo-tour':'Vélo individuel : tour sur piste',
  'indiv-tricycle-tour':'Tricycle individuel : tour sur piste',
  'indiv-tricycle-virage':'Tricycle individuel : virage sur piste',
  'javelot-preparation-collectif-actif':'Javelot collectif : préparation derrière la ligne',
  'echauffement-rollator-collectif-actif':'Échauffement collectif : fauteuil, rollator et attelles',
  'fractionne-individuel':'Fractionné individuel : toucher une cible sur table',
  'fractionne-collectif':'Fractionné collectif : montrer une couleur en groupe'
};
function yhAiImagePreview(){
  const sel=document.getElementById('yhAiImage'), box=document.getElementById('yhAiImagePreview');
  if(!sel||!box) return;
  const key=sel.value, ok=Object.prototype.hasOwnProperty.call(YH_AI_IMAGE_LIBRARY,key) && typeof YH_ILLUSTRATIONS!=='undefined' && Object.prototype.hasOwnProperty.call(YH_ILLUSTRATIONS,key);
  box.innerHTML=ok?`<img src="${YH_ILLUSTRATIONS[key]}" alt="${escapeHtml(YH_AI_IMAGE_LIBRARY[key])}" style="max-width:280px;width:100%;height:auto"><p class="muted">${escapeHtml(YH_AI_IMAGE_LIBRARY[key])}</p>`:'';
}
function yhAiImageChoices(s,st){
  const sel=document.getElementById('yhAiImage'); if(!sel) return;
  const fractionne=yhAiIsFractionne(s,st), group=fractionne ? (s.tabata && ['collectif','jeu'].includes(s.tabata.format)) : s.mode!=='indiv';
  const keys=fractionne ? [group?'fractionne-collectif':'fractionne-individuel'] : group
    ? ['velo-ligne-v11-collectif-actif','course-reperes-v11-collectif-actif','boccia-zones-v11-collectif-actif','saut-elan-v11-collectif-actif','tricycle-couleurs-v10-collectif-actif','fauteuil-ralentissement-v10-collectif-actif','velo-circuit-v8-collectif-actif','tricycle-ligne-v5-collectif-actif','course-signal-v5-collectif-actif','echauffement-rollator-collectif-actif','boccia-collectif-actif','boccia-couloir-collectif-actif','boccia-zones-collectif-actif','vortex-couloir-collectif-actif','javelot-preparation-collectif-actif','balle-lestee-collectif-actif','balle-couloir-collectif-actif','saut-tapis-collectif-actif','course-collective-active','course-signal-collectif-actif','course-couloirs-collectif-actif','course-repere-collectif-actif','fauteuil-collectif-actif','fauteuil-signal-collectif-actif','fauteuil-couloir-collectif-actif','velo-collectif-actif','velo-reperes-collectif-actif','tricycle-collectif-actif','tricycle-couloir-collectif-actif','tricycle-virage-collectif-actif','sarbacane-collectif-actif','velo-virage-collectif-actif','velo-signal-collectif-actif','saut-appel-collectif-actif','tricycle-signal-collectif-actif','tricycle-reperes-collectif-actif']
    : ['individuel-sarbacane','individuel-boccia','individuel-vortex','individuel-courseMarchee50','indiv-boccia-couloir','indiv-boccia-deux-zones','indiv-boccia-distances','indiv-boccia-balle-cible','indiv-course-arrivee','indiv-course-portes','indiv-course100-repere','indiv-course-reperes','indiv-fauteuil-reperes','indiv-fauteuil-arrivee','indiv-boccia-jack-repere','indiv-vortex-deux-zones','indiv-javelot-couloirs-v10','indiv-velo-signal-piste-v9','indiv-tricycle-signal-piste-v9','indiv-vortex-trois-zones-v8','indiv-tricycle-circuit-couleurs-v7','indiv-saut-zone-v6','indiv-velo-couleur-v6','indiv-tricycle-couleur-v6','indiv-vortex-couloirs-v4','indiv-javelot-couleurs-v4','indiv-tricycle-ligne-v4','indiv-velo-couleurs-v4','indiv-javelot-deux-zones','indiv-balle-deux-distances','indiv-course-sections','indiv-boccia-deux-balles','indiv-boccia-signal','indiv-velo-arrivee','indiv-tricycle-arrivee','indiv-saut-elan','indiv-fauteuil-porte','indiv-velo-reperes','indiv-tricycle-portes','indiv-tricycle-signal','indiv-tricycle-reperes','indiv-fauteuil-signal-couleur','indiv-balle-signal','indiv-velo-signal','indiv-saut-appel','indiv-developpe-illustration','indiv-course-fauteuil-depart','indiv-tricycle-couloir','indiv-tricycle-tour','indiv-tricycle-virage','indiv-balle-lestee-zone','indiv-balle-zones','indiv-javelot-zone','indiv-saut-longueur','indiv-velo-couloir','indiv-velo-tour'];
  sel.innerHTML='<option value="">Sans image correspondante</option>'+keys.map(k=>`<option value="${k}">${escapeHtml(YH_AI_IMAGE_LIBRARY[k])}</option>`).join('');
  sel.value=''; yhAiImagePreview();
}
let yhAiPending = null;
function yhAiIsFractionne(s,st){ return !!(st && (st.aiKind==='fractionne' || (s.tabata && st.cls==='step-atelier1' && !st.disc))); }
function yhPrepareAiSession(id){
  const s=getSeance(id), select=document.getElementById('yhAiStep'), input=document.getElementById('yhAiInput');
  const st=s && select ? (s.plan5Etapes||[])[Number(select.value)] : null;
  if(!st || (!st.disc && !yhAiIsFractionne(s,st)) || !input) return;
  const output=document.getElementById('yhAiOutput'), status=document.getElementById('yhAiStatus');
  if(output) output.value='';
  if(status) status.textContent='';
  yhAiImageChoices(s,st);
  if(yhAiIsFractionne(s,st)){
    const t=s.tabata||{}, f=YH_TABATA_FORMATS[t.format]||YH_TABATA_FORMATS.individuel;
    input.value=`Propose des exercices de fractionné après l'échauffement, en format ${f.label}, avec consignes, matériel, progression et sécurité. L'encadrant choisit les adaptations.\nDurée totale : ${Number(st.dureeMin)||0} minutes, travail et récupération compris.\nTravail : ${Number(t.workSec)||0} secondes ; récupération : ${Number(t.restSec)||0} secondes.\nOrganisation : ${st.organisation||''}\nConsignes existantes : ${(st.points||[]).join(' ; ')}\nMatériel : ${st.materiel||''}`.slice(0,6000);
  } else {
    const nom=(DISCIPLINES[st.disc]||{}).name||st.disc;
    input.value=`Discipline : ${nom}\nDurée : ${Number(st.dureeMin)||0} minutes\nOrganisation : ${st.organisation||''}\nConsignes : ${(st.points||[]).join(' ; ')}\nMatériel : ${st.materiel||''}`.slice(0,6000);
  }
}
function yhRequestAiSession(id){
  const select=document.getElementById('yhAiStep'), input=document.getElementById('yhAiInput'), status=document.getElementById('yhAiStatus'), output=document.getElementById('yhAiOutput');
  const s=getSeance(id), index=select?Number(select.value):-1, st=s && (s.plan5Etapes||[])[index];
  if(!st || (!st.disc && !yhAiIsFractionne(s,st)) || !input || !input.value.trim()){ if(status) status.textContent='Choisis un atelier ou le fractionné et remplis le texte.'; return; }
  if(yhAiPending){ if(status) status.textContent='Une demande est déjà en cours.'; return; }
  if(!window.YanisNative || !window.YanisNative.requestSessionAi){ if(status) status.textContent="IA disponible sur Android avec l'application YANIS installée et à jour ; sur PC, utilise les fiches-jeux sans connexion IA."; return; }
  if(!confirm("Envoyer ce texte au fournisseur IA configuré dans YANIS ? Vérifie qu'il ne contient ni noms ni données personnelles. L'IA fera une proposition à valider.")) return;
  const requestId=Date.now().toString(36)+'-'+Math.random().toString(36).slice(2,10);
  yhAiPending={requestId,id:String(id),index};
  if(output) output.value='';
  if(status) status.textContent="Demande envoyée à YANIS…";
  try{ window.YanisNative.requestSessionAi(requestId,input.value.trim()); }
  catch(e){ yhAiPending=null; if(status) status.textContent="Impossible de contacter YANIS."; }
}
function yhOnSessionAiResult(requestId, result){
  if(!yhAiPending || yhAiPending.requestId!==requestId) return;
  const target=yhAiPending; yhAiPending=null;
  const card=document.getElementById('yhAiSessionCard'), select=document.getElementById('yhAiStep'), output=document.getElementById('yhAiOutput'), status=document.getElementById('yhAiStatus');
  if(!card || !select || select.dataset.session!==target.id || Number(select.value)!==target.index) return;
  if(!result || !result.ok){ if(status) status.textContent=(result && result.error)||"La demande a échoué."; return; }
  if(output) output.value=String(result.text||'').slice(0,8000);
  if(status) status.textContent='Proposition reçue : relis et corrige avant de l’ajouter.';
}
function yhAcceptAiSession(id){
  const s=getSeance(id), select=document.getElementById('yhAiStep'), output=document.getElementById('yhAiOutput'), status=document.getElementById('yhAiStatus');
  const st=s && select ? (s.plan5Etapes||[])[Number(select.value)] : null, text=output && output.value.trim();
  if(!st || (!st.disc && !yhAiIsFractionne(s,st)) || !text){ if(status) status.textContent="Choisis un atelier ou le fractionné et saisis une proposition à ajouter."; return; }
  const imageSelect=document.getElementById('yhAiImage'), key=imageSelect ? imageSelect.value : '';
  if(key && (!Object.prototype.hasOwnProperty.call(YH_AI_IMAGE_LIBRARY,key) || typeof YH_ILLUSTRATIONS==='undefined' || !Object.prototype.hasOwnProperty.call(YH_ILLUSTRATIONS,key))){ if(status) status.textContent='Image introuvable dans la bibliothèque.'; return; }
  if(!confirm(key ? `Ajouter la proposition avec l'image « ${YH_AI_IMAGE_LIBRARY[key]} » ? Vérifie qu'elle correspond à l'exercice et relis les consignes de sécurité.` : "Ajouter la proposition sans image ? Aucune image ne sera jointe. Relis les consignes de sécurité.")) return;
  st.points=Array.isArray(st.points)?st.points:[];
  const pointIndex=st.points.length;
  st.points.push('Proposition validée par l’encadrant : '+text.slice(0,8000));
  if(key){ st.aiIllustrations=Array.isArray(st.aiIllustrations)?st.aiIllustrations:[]; st.aiIllustrations.push({pointIndex,key}); }
  yhTouchSession(s); saveState(); yhShow5StepPreviewCard(s);
  toast('Proposition ajoutée à la séance.', 'success');
}

/* Catalogue consultable en individuel comme en collectif. */
let yhGameDisc = "boccia";
function yhRenderGamesTab(root){
  const g=yhGameForDiscipline(yhGameDisc);
  root.innerHTML=`<div class="card"><h3>🎲 Fiches-jeux — individuel et collectif</h3>
    <p class="muted">Des idées à choisir et adapter selon votre groupe et le matériel ; elles ne remplacent pas votre encadrement.</p>
    <label>Discipline</label><select onchange="yhGameDisc=this.value;renderYanisView()">${Object.keys(DISCIPLINES).map(k=>`<option value="${k}" ${k===yhGameDisc?"selected":""}>${escapeHtml(DISCIPLINES[k].name)}</option>`).join("")}</select>
    <p class="muted">Chaque jeu propose un objectif, des consignes courtes, une réussite, une évolution et des variantes. Les images sont affichées seulement pour les jeux qu'elles représentent.</p>
    <label>Rechercher un jeu de cette discipline</label><input id="yhGameSearch" oninput="yhFilterGameCards()" placeholder="Ex. cible, départ, trajectoire">
    <p id="yhGameCount" class="muted"></p><div id="yhGameCards">${yhGamesForDiscipline(yhGameDisc).map(game=>`<div data-game-search="${escapeHtml(yhNorm([game.nom,game.consigne,game.critere,game.evolution,game.materiel,...game.tags].join(' ')))}">${yhGameCardHTML(yhGameSnapshot(game,0),'collectif')}</div>`).join('')}</div>
    ${g?`<details><summary>Fiche-jeu existante</summary><h4>${escapeHtml(g.nom)}</h4><p><b>Objectif :</b> ${escapeHtml(g.objectif)}</p><p><b>Matériel :</b> ${escapeHtml(g.materiel)}</p><p><b>Règle :</b> ${escapeHtml(g.regle)}</p><p><b>Évolution :</b> ${escapeHtml(g.evolution)}</p><p><b>Variantes :</b> ${escapeHtml(g.variante)}</p></details>`:""}
  </div>`;
  yhFilterGameCards();
}
function yhFilterGameCards(){
  const input=document.getElementById('yhGameSearch'), list=document.getElementById('yhGameCards'), count=document.getElementById('yhGameCount');
  if(!input||!list)return;
  const search=yhNorm(input.value||''), cards=[...list.querySelectorAll('[data-game-search]')];
  let visible=0; cards.forEach(card=>{const show=!search||(card.dataset.gameSearch||'').includes(search);card.hidden=!show;if(show)visible++;});
  if(count)count.textContent=`${visible} jeu${visible===1?'':'x'} affiché${visible===1?'':'s'} dans cette discipline.`;
}

/* Pointage séparé des séances et des performances : aucune modification des fiches. */
let yhAttendanceDate = "";
let yhAttendancePeriod = "matin";
let yhAttendanceGroup = "";
function yhAttendanceKey(date, period, athleteId){ return JSON.stringify([date,period,String(athleteId)]); }
function yhSetAttendance(date, period, athleteId, status){
  if(!/^\d{4}-\d{2}-\d{2}$/.test(date) || !["matin","apres-midi","autre"].includes(period) || !["present","absent","unset"].includes(status) || !getAthlete(athleteId)) return false;
  state.yhAttendance = Array.isArray(state.yhAttendance) ? state.yhAttendance : [];
  const id=yhAttendanceKey(date,period,athleteId), ts=new Date().toISOString();
  const record={id,date,period,athleteId:String(athleteId),status,updatedAt:ts};
  const idx=state.yhAttendance.findIndex(r=>r.id===id);
  if(idx<0) state.yhAttendance.push(record); else state.yhAttendance[idx]=record;
  saveState(); return true;
}
function yhMergeAttendance(a,b){
  const map=new Map();
  for(const r of [...(a||[]),...(b||[])]){
    if(!r || !r.id) continue;
    const prev=map.get(r.id);
    if(!prev || String(r.updatedAt||"")>String(prev.updatedAt||"")) map.set(r.id,JSON.parse(JSON.stringify(r)));
  }
  return [...map.values()];
}
function yhRenderAttendanceTab(root){
  if(!yhAttendanceDate) yhAttendanceDate=todayISO();
  const groups=[...new Set(state.athletes.map(a=>a.groupe).filter(Boolean))].sort();
  const visible=state.athletes.filter(a=>!yhAttendanceGroup || a.groupe===yhAttendanceGroup);
  const records=state.yhAttendance||[];
  const byId=new Map(records.filter(r=>r.date===yhAttendanceDate && r.period===yhAttendancePeriod).map(r=>[String(r.athleteId),r]));
  const allPeriod=records.filter(r=>r.status==="present" || r.status==="absent");
  const totals=visible.reduce((o,a)=>{const r=byId.get(String(a.id));if(r && r.status==="present")o.present++;else if(r && r.status==="absent")o.absent++;else o.unset++;return o;},{present:0,absent:0,unset:0});
  root.innerHTML=`<div class="card"><h3>📋 Suivi des présences et absences</h3>
    <p class="muted">Un pointage par jeune, date et période. Les modifications sont enregistrées sans toucher aux séances ni aux performances.</p>
    <div class="form-row mt" style="grid-template-columns:repeat(auto-fit,minmax(160px,1fr))">
      <div><label>Date</label><input type="date" value="${escapeHtml(yhAttendanceDate)}" onchange="yhAttendanceDate=this.value;renderYanisView()"></div>
      <div><label>Période</label><select onchange="yhAttendancePeriod=this.value;renderYanisView()">${[["matin","Matin"],["apres-midi","Après-midi"],["autre","Autre"]].map(([v,l])=>`<option value="${v}" ${v===yhAttendancePeriod?"selected":""}>${l}</option>`).join("")}</select></div>
      <div><label>Filtrer par groupe</label><select onchange="yhAttendanceGroup=this.value;renderYanisView()"><option value="">Tous les groupes</option>${groups.map(g=>`<option value="${escapeHtml(g)}" ${g===yhAttendanceGroup?"selected":""}>${escapeHtml(g)}</option>`).join("")}</select></div>
    </div>
    <p><b>${totals.present}</b> présent(s) · <b>${totals.absent}</b> absent(s) · <b>${totals.unset}</b> non renseigné(s)</p>
    ${visible.length?`<div style="overflow-x:auto"><table class="cote-table"><thead><tr><th>Sportif</th><th>Groupe</th><th>Pointage</th><th>Total enregistré</th></tr></thead><tbody>${visible.map(a=>{
      const id=String(a.id), r=byId.get(id), status=r?r.status:"unset";
      const p=allPeriod.filter(x=>String(x.athleteId)===id && x.status==="present").length;
      const abs=allPeriod.filter(x=>String(x.athleteId)===id && x.status==="absent").length;
      return `<tr><td>${escapeHtml(yhAthleteDisplayName(a))}</td><td>${escapeHtml(a.groupe||"—")}</td><td><select data-athlete="${escapeHtml(id)}" onchange="yhSetAttendance(yhAttendanceDate,yhAttendancePeriod,this.dataset.athlete,this.value);renderYanisView()">${[["unset","Non renseigné"],["present","Présent"],["absent","Absent"]].map(([v,l])=>`<option value="${v}" ${v===status?"selected":""}>${l}</option>`).join("")}</select></td><td>${p} présent(s) · ${abs} absent(s)</td></tr>`;
    }).join("")}</tbody></table></div>`:`<div class="empty">Aucun sportif dans ce groupe.</div>`}
  </div>`;
}

/* ---------------- SOUS-ONGLET 4 : JOURNAL YANIS & ANNULATION 1-CLIC ---------------- */
function yhRenderJournalTab(root){
  const logs = state.yanisLog || [];
  root.innerHTML = `<div class="card">
    <h3>🕒 Journal des saisies YANIS (Orales &amp; Écrites)</h3>
    <p class="muted">Chaque résultat enregistré par l'assistant vocal YANIS ou par la saisie rapide apparaît ici. En cas d'erreur, annulez-le en un clic.</p>
    ${!logs.length ? `<div class="empty">Aucun enregistrement YANIS pour le moment.</div>` :
      logs.map(l=>`<div class="yh-parse-card ok" style="display:flex;justify-content:space-between;align-items:center;gap:10px;flex-wrap:wrap">
        <div>
          <b>${escapeHtml(l.summary||"")}</b><br>
          <span class="muted" style="font-size:12.5px">🕒 ${new Date(l.ts).toLocaleString("fr-FR")} · Source : ${escapeHtml(l.source||"YANIS")}</span>
        </div>
        <div class="btn-row">
          <button class="btn small secondary" onclick="openAthlete('${l.athleteId}','performances')">👁️ Ouvrir la fiche</button>
          <button class="btn small warning" onclick="yhUndoLog('${l.logId}')">↩️ Annuler</button>
        </div>
      </div>`).join("")}
  </div>`;
}

/* ---------------- CHRONOMÈTRE DIRECT TERRAIN (COURSES / CYCLISME / TRICYCLE) ---------------- */
const yhFieldChrono = { running:false, startMs:0, elapsedMs:0, timer:null };

function yhChronoFmt(ms){
  const totalCs = Math.floor(ms / 10);
  const cs = totalCs % 100;
  const totalSec = Math.floor(totalCs / 100);
  if(totalSec >= 60){
    const m = Math.floor(totalSec / 60), s = totalSec % 60;
    return `${m}:${String(s).padStart(2,"0")}.${String(cs).padStart(2,"0")} (${(ms/1000).toFixed(2)} s)`;
  }
  return `${(ms/1000).toFixed(2)} s`;
}

function yhSetWake(on){
  try{ if(window.YanisNative && window.YanisNative.setKeepScreenOn) window.YanisNative.setKeepScreenOn(!!on); }catch(e){}
}
function yhVibrate(ms){
  try{
    if(window.YanisNative && window.YanisNative.vibrate) window.YanisNative.vibrate(ms||60);
    else if(navigator.vibrate) navigator.vibrate(ms||60);
  }catch(e){}
}

function yhFieldChronoToggle(){
  const bar = document.getElementById("yhChronoBar");
  const dig = document.getElementById("yhChronoDigits");
  const btn = document.getElementById("yhChronoBtn");
  if(!yhFieldChrono.running){
    yhFieldChrono.running = true;
    yhFieldChrono.startMs = performance.now() - yhFieldChrono.elapsedMs;
    yhSetWake(true); yhVibrate(45);
    if(bar) bar.classList.add("running");
    if(btn) btn.innerHTML = "⏹ STOP → Remplir Essai";
    yhFieldChrono.timer = setInterval(()=>{
      yhFieldChrono.elapsedMs = performance.now() - yhFieldChrono.startMs;
      if(dig) dig.textContent = yhChronoFmt(yhFieldChrono.elapsedMs);
    }, 35);
  } else {
    clearInterval(yhFieldChrono.timer);
    yhFieldChrono.elapsedMs = performance.now() - yhFieldChrono.startMs;
    yhFieldChrono.running = false;
    yhSetWake(false); yhVibrate(90);
    if(bar) bar.classList.remove("running");
    if(btn) btn.innerHTML = "▶ DÉPART CHRONO";
    const secVal = (yhFieldChrono.elapsedMs / 1000).toFixed(2);
    if(dig) dig.textContent = yhChronoFmt(yhFieldChrono.elapsedMs);
    // Remplit une case libre ou en ajoute une sans écraser les essais existants.
    const box=document.getElementById('yhEssaisInputs');
    let inputs=box?Array.from(box.querySelectorAll('input')):[], inp=inputs.find(el=>!el.value.trim());
    if(!inp && box){ yhAddPerformanceTrial(''); inputs=Array.from(box.querySelectorAll('input')); inp=inputs[inputs.length-1]; }
    if(inp){ inp.value=secVal; toast(`⏱️ ${secVal} s inséré dans Essai ${inputs.indexOf(inp)+1} ✔`, "success"); }
    else toast(`⏱️ ${secVal} s : ouvre une fiche de performance pour enregistrer.`, "warning");
    yhFieldChrono.elapsedMs = 0;
  }
}

function yhFieldChronoReset(){
  clearInterval(yhFieldChrono.timer);
  yhFieldChrono.running = false; yhFieldChrono.elapsedMs = 0;
  yhSetWake(false);
  const bar = document.getElementById("yhChronoBar"); if(bar) bar.classList.remove("running");
  const dig = document.getElementById("yhChronoDigits"); if(dig) dig.textContent = "0.00 s";
  const btn = document.getElementById("yhChronoBtn"); if(btn) btn.innerHTML = "▶ DÉPART CHRONO";
}

/* ---------------- FUSION NON-DESTRUCTIVE TÉLÉPHONE ↔ ORDINATEUR ---------------- */
function yhMergeArraysById(arrA, arrB, sigFn){
  const out = [];
  const byId = new Map();
  const bySig = new Set();
  const pushItem = (it)=>{
    if(!it || typeof it !== "object") return;
    const id = it.id || it.logId;
    const sig = sigFn ? sigFn(it) : "";
    if(id && byId.has(id)){
      // Garde la version la plus complète
      const cur = byId.get(id);
      Object.assign(cur, it);
      return;
    }
    if(sig && bySig.has(sig)) return;
    const clone = JSON.parse(JSON.stringify(it));
    if(id) byId.set(id, clone);
    if(sig) bySig.add(sig);
    out.push(clone);
  };
  (arrA||[]).forEach(pushItem);
  (arrB||[]).forEach(pushItem);
  return out;
}

function yhMergeStates(localSt, incomingSt){
  if(!incomingSt || !Array.isArray(incomingSt.athletes)) return localSt;
  const base = JSON.parse(JSON.stringify(localSt || { athletes:[], settings:{} }));
  const inc = JSON.parse(JSON.stringify(incomingSt));

  // Si l'un des deux appareils a déjà de vrais sportifs et a supprimé la démo, on n'injecte pas les sportifs de démo de l'autre
  const hasRealLocal = (base.athletes||[]).some(a=>!a.demo);
  const hasRealInc = (inc.athletes||[]).some(a=>!a.demo);
  const dropDemo = (hasRealLocal && !(base.athletes||[]).some(a=>a.demo)) || (hasRealInc && !(inc.athletes||[]).some(a=>a.demo));

  const athMap = new Map();
  const nameKey = a => yhNorm((a.prenom||"")+" "+(a.nom||""));

  const mergeOneAthlete = (a)=>{
    if(!a) return;
    if(dropDemo && a.demo) return;
    let existing = athMap.get(a.id);
    if(!existing){
      const nk = nameKey(a);
      if(nk.length >= 3){
        for(const cand of athMap.values()){
          if(nameKey(cand) === nk){ existing = cand; break; }
        }
      }
    }
    if(!existing){
      athMap.set(a.id, JSON.parse(JSON.stringify(a)));
      return;
    }
    // Complète les champs d'identité non vides (le plus récent dateMaj gagne en cas de modif)
    const incNewer = String(a.dateMaj||"") >= String(existing.dateMaj||"");
    ["nom","prenom","dateNaissance","saison","categorie","profilFonctionnel","objectifSaison","objectifsPrincipaux","objectifsCourtTerme","objectifsMoyenTerme","objectifCompetition","referent","groupe","observations","sexe","poidsKg"].forEach(f=>{
      if(a[f] !== undefined && a[f] !== null && a[f] !== ""){
        if(existing[f] === undefined || existing[f] === null || existing[f] === "" || incNewer){
          existing[f] = a[f];
        }
      }
    });
    if(incNewer && a.dateMaj) existing.dateMaj = a.dateMaj;
    existing.disciplines = existing.disciplines || {};
    Object.keys(a.disciplines||{}).forEach(d=>{ if(a.disciplines[d]) existing.disciplines[d] = true; });
    existing.discObjectifs = { ...(existing.discObjectifs||{}), ...(a.discObjectifs||{}) };
    existing.objectifsDepart = { ...(existing.objectifsDepart||{}), ...Object.fromEntries(Object.entries(a.objectifsDepart||{}).filter(([,v])=>v!=="")) };

    // Fusion des performances par discipline sans doublon
    existing.performances = existing.performances || {};
    Object.keys(a.performances||{}).forEach(d=>{
      existing.performances[d] = yhMergeArraysById(
        existing.performances[d]||[],
        a.performances[d]||[],
        p => `${p.date||""}|${p.valeur}|${(p.essais||[]).join(",")}|${p.commentaire||""}`
      ).sort((x,y)=>String(x.date||"").localeCompare(String(y.date||"")));
    });
    existing.objectifs = yhMergeArraysById(existing.objectifs||[], a.objectifs||[], o=>`${o.discipline||""}|${o.objectif||""}|${o.valeurCible||""}`);
    existing.seances = yhMergeArraysById(existing.seances||[], a.seances||[], s=>`${s.date||""}|${s.discipline||""}|${s.commentaire||""}`);
    existing.competitions = yhMergeArraysById(existing.competitions||[], a.competitions||[], c=>`${c.date||""}|${c.nom||""}|${c.discipline||""}|${c.resultat||""}`);
  };

  (base.athletes||[]).forEach(mergeOneAthlete);
  (inc.athletes||[]).forEach(mergeOneAthlete);
  base.athletes = [...athMap.values()];

  // Fusion Préparation (séances + programmations + historique ateliers)
  base.prepa = base.prepa || { seances:[], programmations:[], customExos:[], exoImages:{}, ateliersHisto:{} };
  if(inc.prepa){
    base.prepa.seances = yhMergeUpdatedSessions(base.prepa.seances||[], inc.prepa.seances||[]);
    base.prepa.programmations = yhMergeArraysById(base.prepa.programmations||[], inc.prepa.programmations||[], p=>`${p.nom||""}|${p.debut||""}`);
    base.prepa.customExos = yhMergeArraysById(base.prepa.customExos||[], inc.prepa.customExos||[], e=>`${e.disc||""}|${e.nom||""}`);
    base.prepa.exoImages = { ...(base.prepa.exoImages||{}), ...(inc.prepa.exoImages||{}) };
    base.prepa.ateliersHisto = { ...(base.prepa.ateliersHisto||{}), ...(inc.prepa.ateliersHisto||{}) };
  }
  base.yhPersonalExercises = yhMergePersonalExercises(base.yhPersonalExercises, inc.yhPersonalExercises);
  base.yhAttendance = yhMergeAttendance(base.yhAttendance, inc.yhAttendance);
  base.yanisLog = yhMergeArraysById(base.yanisLog||[], inc.yanisLog||[]).sort((x,y)=>String(y.ts||"").localeCompare(String(x.ts||""))).slice(0,80);
  base.settings = { ...(base.settings||{}), ...Object.fromEntries(Object.entries(inc.settings||{}).filter(([,v])=>v!=="" && v!=null)) };
  return base;
}

/* ---------------- RELECTURE AUTOMATIQUE DU FICHIER LIÉ SUR PC ---------------- */
let yhLastLinkedReadTs = 0;

async function yhAutoReadLinkedFile(interactivePermission){
  if(window.YanisNative) return false;
  try{
    const h = await loadFileHandle();
    if(!h) return false;
    let perm = h.queryPermission ? await h.queryPermission({mode:"readwrite"}) : "granted";
    if(perm !== "granted"){
      if(interactivePermission && h.requestPermission){
        perm = await h.requestPermission({mode:"readwrite"});
      } else {
        const b = document.getElementById("yhSyncBanner");
        if(b) b.classList.add("show");
        return false;
      }
    }
    const b = document.getElementById("yhSyncBanner");
    if(b) b.classList.remove("show");
    const file = await h.getFile();
    if(!file || file.lastModified <= yhLastLinkedReadTs) return false;
    yhLastLinkedReadTs = file.lastModified;
    const text = await file.text();
    if(!text.trim()) return false;
    const incoming = JSON.parse(text);
    if(!incoming || !Array.isArray(incoming.athletes)) return false;
    const localCount = (state.athletes||[]).reduce((s,a)=>s+athleteAllPerfs(a).length, 0) + (prepa().seances||[]).length;
    state = yhMergeStates(state, incoming);
    const afterCount = (state.athletes||[]).reduce((s,a)=>s+athleteAllPerfs(a).length, 0) + (prepa().seances||[]).length;
    localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
    if(afterCount > localCount || interactivePermission){
      yhRefreshCurrentView();
      toast("🔄 Fichier lié relu et fusionné avec succès ✔", "success");
    }
    return true;
  }catch(e){ return false; }
}

/* ---------------- SYNCHRO WI-FI 1-CLIC PC ↔ TÉLÉPHONE (:8788) ---------------- */
const YH_WIFI_HOST_KEY = "yh_phone_wifi_host";

async function yhSyncWithPhoneWifi(){
  const inp = document.getElementById("yhPhoneIpInput");
  let raw = (inp ? inp.value : localStorage.getItem(YH_WIFI_HOST_KEY) || "").trim();
  if(!raw){ toast("Entrez l'adresse affichée sur le Z Fold 5 (ex : 192.168.1.25:8788)","warning"); return; }
  if(!/^https?:\/\//i.test(raw)) raw = "http://" + raw;
  raw = raw.replace(/\/+$/,"");
  if(!/:\d+$/.test(raw)) raw += ":8788";
  localStorage.setItem(YH_WIFI_HOST_KEY, raw);
  try{
    const res = await fetch(raw + "/api/merge", {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: backupPayload()
    });
    if(!res.ok) throw new Error("HTTP "+res.status);
    const merged = await res.json();
    if(merged && Array.isArray(merged.athletes)){
      state = merged;
      saveState();
      yhRefreshCurrentView();
      toast("📡 Synchronisation Téléphone ↔ Ordinateur réussie ✔", "success");
    }
  }catch(err){
    toast("Impossible de joindre le téléphone sur "+raw+". Vérifiez que le Wi-Fi Sync est actif sur Yanis Handisport.","danger");
  }
}

function yhRefreshCurrentView(){
  const active = document.querySelector(".view.active");
  const vid = active ? active.id.replace(/^view-/,"") : "home";
  if(vid === "fiche" && currentAthleteId){
    const a = getAthlete(currentAthleteId);
    if(a){ openAthlete(currentAthleteId, currentFicheTab||"dashboard"); return; }
  }
  showView(vid || "home");
}

/* ---------------- DICTÉE VOCALE 1-CLIC (ANDROID NATIF + NAVIGATEUR PC) ---------------- */
window.yhOnVoiceDictation = function(target, spokenText){
  const txt = String(spokenText||"").trim();
  if(!txt) return;
  if(target === "seance5"){
    const inp = document.getElementById("s5_prompt");
    if(inp){ inp.value = (inp.value.trim() ? inp.value.trim() + " " : "") + txt; yhFillFromPrompt5(); }
    else toast("Ouvrez l'onglet séance avant de dicter.","warning");
    return;
  }
  const prevTa = document.getElementById("yhSmartInput");
  const prevTxt = prevTa ? prevTa.value.trim() : "";
  yhYanisSubTab = "dictee";
  showView("yanis");
  const ta = document.getElementById("yhSmartInput");
  if(ta){
    ta.value = prevTxt ? (prevTxt + "\n" + txt) : txt;
    yhAnalyzeSmartInput();
  }
};

let yhSessionRecognition = null;
function yhStopSessionDictation(){ if(yhSessionRecognition){ yhSessionRecognition.stop(); yhSessionRecognition=null; } }
function yhStartVoiceDictation(target){
  if(window.YanisNative && window.YanisNative.startVoiceDictation){
    window.YanisNative.startVoiceDictation(target || "dictee");
    return;
  }
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if(!SR){
    toast("Sur cet appareil, utilisez le micro du clavier ou l'application Android Yanis Handisport.","warning");
    return;
  }
  try{
    const rec = new SR();
    rec.lang = "fr-FR";
    rec.interimResults = false;
    if(target === "seance5"){ rec.continuous = true; yhSessionRecognition = rec; }
    rec.maxAlternatives = 1;
    toast("🎙️ Parlez maintenant…", "success");
    rec.onresult = function(ev){
      for(let i=ev.resultIndex||0; i<ev.results.length; i++){
        const result=ev.results[i]; if(result.isFinal !== false && result[0]) window.yhOnVoiceDictation(target || "dictee", result[0].transcript);
      }
    };
    rec.onerror = function(){ yhSessionRecognition=null; toast("Dictée interrompue : le texte obtenu est conservé. Relancez le micro pour continuer.","warning"); };
    rec.onend = function(){ yhSessionRecognition=null; };
    rec.start();
  }catch(e){ toast("Impossible de démarrer le micro navigateur.","warning"); }
}

/* ---------------- PONT NATIF ANDROID (WebView <-> Kotlin) ---------------- */
window.yhReloadFromNative = function(showNotice){
  if(!window.YanisNative || !window.YanisNative.loadStateJson) return;
  try{
    const raw = window.YanisNative.loadStateJson();
    if(!raw) return;
    const parsed = JSON.parse(raw);
    if(parsed && Array.isArray(parsed.athletes)){
      if(parsed.athletes.length === 0 && Array.isArray(state.athletes) && state.athletes.length > 0){
        state = yhMergeStates(state, parsed);
        if(window.YanisNative.saveStateJson) window.YanisNative.saveStateJson(backupPayload());
      } else {
        state = parsed;
      }
      localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
      yhRefreshCurrentView();
      if(showNotice) toast("🎙️ Nouvelles données YANIS synchronisées ✔", "success");
    }
  }catch(e){}
};

window.yhOnPickedJson = function(jsonContent, mode){
  try{
    const parsed = JSON.parse(jsonContent);
    if(!parsed || !Array.isArray(parsed.athletes)){ toast("Fichier JSON invalide.","danger"); return; }
    if(mode === "replace") state = parsed;
    else state = yhMergeStates(state, parsed);
    saveState();
    yhRefreshCurrentView();
    toast(mode==="replace" ? "Données remplacées depuis le JSON ✔" : "Données JSON fusionnées sans rien perdre ✔", "success");
  }catch(e){ toast("Erreur de lecture du JSON.","danger"); }
};

window.yhOpenTarget = function(payload){
  try{
    if(typeof enterApp === "function") enterApp();
    const p = typeof payload==="string" ? JSON.parse(payload) : (payload||{});
    window.yhReloadFromNative(false);
    if(p.athleteId && getAthlete(p.athleteId)){
      openAthlete(p.athleteId, p.tab || "performances");
      return;
    }
    if(p.seanceId && getSeance(p.seanceId)){
      openImpression(p.seanceId, "illustree5");
      return;
    }
    if(p.view){ showView(p.view); }
  }catch(e){}
};

window.yhHandleBack = function(){
  const w = document.getElementById("welcomeScreen");
  if(w && !w.hidden) return false;
  const modalBack = document.getElementById("modalBack");
  if(modalBack && modalBack.classList.contains("show")){ closeModal(); return true; }
  const sb = document.getElementById("sidebar");
  if(sb && sb.classList.contains("open")){ sb.classList.remove("open"); return true; }
  const active = document.querySelector(".view.active");
  const vid = active ? active.id.replace(/^view-/,"") : "home";
  if(vid === "fiche"){ showView("sportifs"); return true; }
  if(vid !== "home"){ showView("home"); return true; }
  return false;
};

/* Mode Live Web PC (quand ouvert sur http://<ip-telephone>:8788/) */
const YH_IS_WIFI_WEB = !window.YanisNative && /^https?:/i.test(location.protocol) && location.port === "8788";
let yhWifiPushTimer = null;

async function yhInitSyncAndNative(){
  // 1) Android APK : charge le fichier interne partagé avec le ContentProvider YANIS
  if(window.YanisNative && window.YanisNative.loadStateJson){
    try{
      const nativeRaw = window.YanisNative.loadStateJson();
      if(nativeRaw && nativeRaw.trim()){
        const nativeSt = JSON.parse(nativeRaw);
        if(nativeSt && Array.isArray(nativeSt.athletes)){
          // Si localStorage avait déjà des données locales plus riches, fusionne une fois
          state = yhMergeStates(state, nativeSt);
          localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
          window.YanisNative.saveStateJson(backupPayload());
          yhRefreshCurrentView();
        }
      } else {
        // Première ouverture : sauvegarde l'état initial dans le fichier natif
        window.YanisNative.saveStateJson(backupPayload());
      }
    }catch(e){}
  }
  // 2) Navigateur PC connecté en direct au serveur Wi-Fi du Z Fold 5 (:8788)
  else if(YH_IS_WIFI_WEB){
    try{
      const r = await fetch("/api/state");
      if(r.ok){
        const st = await r.json();
        if(st && Array.isArray(st.athletes)){
          state = st;
          localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
          yhRefreshCurrentView();
          if(window.__YH_PRINT_SEANCE_ID__){
            const wanted = window.__YH_PRINT_SEANCE_ID__ === "latest"
              ? ((prepa().seances.slice(-1)[0]||{}).id || "")
              : window.__YH_PRINT_SEANCE_ID__;
            if(wanted && getSeance(wanted)) openImpression(wanted, "illustree5");
          } else {
            toast("💻 Connecté en direct à Yanis Handisport sur votre Z Fold 5 ✔","success");
          }
        }
      }
    }catch(e){}
  }
  // 3) Fichier yanis-handisport.html autonome sur PC : relit automatiquement le fichier JSON lié !
  else {
    await yhAutoReadLinkedFile(false);
    window.addEventListener("focus", ()=>{ yhAutoReadLinkedFile(false); });
    document.addEventListener("visibilitychange", ()=>{ if(!document.hidden) yhAutoReadLinkedFile(false); });
  }
}

/* Interception propre de window.print sur Android pour imprimer en PDF A4 (y compris les graphiques Canvas !) */
(function(){
  const origPrint = window.print ? window.print.bind(window) : function(){};
  window.print = function(){
    if(window.YanisNative && window.YanisNative.printHtml){
      const area = document.getElementById("printArea");
      if(!area || !area.innerHTML.trim()){
        toast("Aucun document à imprimer.","warning");
        return;
      }
      // Clone et convertit chaque <canvas> Chart.js en image PNG haute netteté avant impression native
      const clone = area.cloneNode(true);
      const origCanvases = area.querySelectorAll("canvas");
      const cloneCanvases = clone.querySelectorAll("canvas");
      origCanvases.forEach((cv, i)=>{
        try{
          const img = document.createElement("img");
          img.src = cv.toDataURL("image/png");
          img.style.cssText = "width:100%;max-height:220px;object-fit:contain;display:block;";
          if(cloneCanvases[i] && cloneCanvases[i].parentNode){
            cloneCanvases[i].parentNode.replaceChild(img, cloneCanvases[i]);
          }
        }catch(e){}
      });
      const styles = [...document.querySelectorAll("style")].map(s=>s.innerHTML).join("\n");
      const docTitle = (clone.querySelector(".ph-doclabel")||{}).textContent || "Yanis Handisport";
      const htmlDoc = `<!DOCTYPE html><html lang="fr"><head><meta charset="UTF-8"><style>${styles}
        body{background:#fff !important;color:#000 !important;margin:0;padding:12px}
        #printArea{display:block !important;width:100% !important}
      </style></head><body><div id="printArea">${clone.innerHTML}</div></body></html>`;
      window.YanisNative.printHtml(docTitle, htmlDoc);
      return;
    }
    origPrint();
  };
})();
