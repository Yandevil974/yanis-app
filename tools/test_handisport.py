#!/usr/bin/env python3
"""
Tests complets de Yanis Handisport (JS runtime dans Node VM + intégrité HTML PC & APK) :
- Absence totale du verrou PIN (#welcomeScreen) et du traqueur Cloudflare
- Présence hors-ligne de Chart.js 4.4.1 (fichier local APK + inline dans l'HTML PC)
- Cotation JNAH Développé Couché officielle (Léa F U17 34 kg, 28 kg × 3.5 -> 204,34 pts)
- Analyseur écrit/oral YANIS : 1..5 essais, piège du « 50m » sur Course fauteuil, décimales parlées « virgule », détection d'homonyme, auto-activation de discipline et annulation 1-clic
- Générateur de séance groupe 5 étapes (1. Échauffement, 2. Atelier 1, 3. Pause goûter & hydratation, 4. Atelier 2 rotation, 5. Fin de séance) + 18 illustrations SVG d'exercices
- Fusion intelligente Téléphone <-> Ordinateur sans écrasement
"""
import base64
import json
import re
import subprocess
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ASSET_HTML = ROOT / "handisport/src/main/assets/yanis-handisport.html"
CHART_JS = ROOT / "handisport/src/main/assets/chart.umd.js"


def main():
    assert ASSET_HTML.exists(), f"Missing {ASSET_HTML}"
    assert CHART_JS.exists() and CHART_JS.stat().st_size > 150_000, "Missing or truncated chart.umd.js"

    html = ASSET_HTML.read_text(encoding="utf-8")
    # Sources corrigées : garder les clés historiques pour les images déjà choisies
    # et vérifier que la version autonome contient les nouveaux JPEG hors ligne.
    sources = json.loads((ROOT / 'tools/illustrations/sources.json').read_text(encoding='utf-8'))
    inclusive = {
        'individuel-sarbacane': 'apercus/bibliotheque-individuelle/sarbacane-inclusive.png',
        'indiv-balle-lestee-zone': 'apercus/bibliotheque-individuelle/balle-lestee-fauteuil-v2.png',
        'indiv-saut-longueur': 'apercus/bibliotheque-individuelle/saut-longueur-attelle.png',
        'individuel-course-fauteuil-couloir': 'apercus/bibliotheque-individuelle/fauteuil-precision-inclusif.png',
        'indiv-tricycle-couloir': 'apercus/bibliotheque-individuelle/tricycle-couloir-piste-v2.png',
        'indiv-course100-repere': 'apercus/bibliotheque-individuelle/course100-inclusive.png',
        'indiv-tricycle-virage': 'apercus/bibliotheque-individuelle/tricycle-virage-inclusif.png',
        'individuel-boccia': 'apercus/bibliotheque-individuelle/boccia-jack-fauteuil.png',
        'individuel-vortex': 'apercus/bibliotheque-individuelle/vortex-inclusive.png',
        'indiv-velo-tour': 'apercus/bibliotheque-individuelle/velo-piste-inclusif.png',
        'indiv-tricycle-tour': 'apercus/bibliotheque-individuelle/tricycle-piste-inclusif.png',
        'boccia-collectif-actif': 'apercus/bibliotheque-v2/variantes/boccia-jack-inclusif.png',
        'tricycle-ligne-v5-collectif-actif': 'apercus/bibliotheque-v2/variantes/tricycle-ligne-groupe-v5.png',
        'course-signal-v5-collectif-actif': 'apercus/bibliotheque-v2/variantes/course-reperes-groupe-v5.png',
        'boccia-couloir-collectif-actif': 'apercus/bibliotheque-v2/variantes/boccia-couloir-inclusif.png',
        'fauteuil-couloir-collectif-actif': 'apercus/bibliotheque-v2/variantes/fauteuils-portes-inclusifs.png',
        'indiv-boccia-deux-zones': 'apercus/bibliotheque-individuelle/boccia-zones-inclusive.png',
        'indiv-velo-couloir': 'apercus/bibliotheque-individuelle/velo-couloir-inclusif.png',
        'velo-reperes-collectif-actif': 'apercus/bibliotheque-v2/variantes/velo-reperes-inclusif.png',
        'tricycle-couloir-collectif-actif': 'apercus/bibliotheque-v2/variantes/tricycle-couloir-inclusif.png',
        'javelot-preparation-collectif-actif': 'apercus/bibliotheque-v2/variantes/javelot-groupe-inclusif.png',
        'echauffement-rollator-collectif-actif': 'apercus/bibliotheque-v2/variantes/echauffement-rollator-inclusif.png',
        'course-collective-active': 'apercus/bibliotheque-v2/variantes/course-couloirs-inclusifs.png',
        'course-repere-collectif-actif': 'apercus/bibliotheque-v2/variantes/course-repere-inclusive.png',
        'velo-collectif-actif': 'apercus/bibliotheque-v2/variantes/velo-collectif-inclusif.png',
        'indiv-course-reperes': 'apercus/bibliotheque-individuelle/course-zones-reperes.png',
        'indiv-fauteuil-reperes': 'apercus/bibliotheque-individuelle/course-fauteuil-plot-solo.png',
        'indiv-vortex-deux-zones': 'apercus/bibliotheque-individuelle/vortex-deux-zones-v3.png',
        'velo-ligne-v11-collectif-actif': 'apercus/bibliotheque-v2/variantes/velo-ligne-groupe-v11.png',
        'course-reperes-v11-collectif-actif': 'apercus/bibliotheque-v2/variantes/course-reperes-groupe-v11.png',
        'boccia-zones-v11-collectif-actif': 'apercus/bibliotheque-v2/variantes/boccia-deux-zones-groupe-v11.png',
        'saut-elan-v11-collectif-actif': 'apercus/bibliotheque-v2/variantes/saut-elan-groupe-v11.png',
        'indiv-javelot-couloirs-v10': 'apercus/bibliotheque-individuelle/javelot-couloirs-v10.png',
        'tricycle-couleurs-v10-collectif-actif': 'apercus/bibliotheque-v2/variantes/tricycle-circuit-couleurs-v10.png',
        'fauteuil-ralentissement-v10-collectif-actif': 'apercus/bibliotheque-v2/variantes/fauteuil-ralentissement-v10.png',
        'indiv-velo-signal-piste-v9': 'apercus/bibliotheque-individuelle/velo-depart-frein-v9.png',
        'indiv-tricycle-signal-piste-v9': 'apercus/bibliotheque-individuelle/tricycle-depart-frein-v9.png',
        'indiv-vortex-trois-zones-v8': 'apercus/bibliotheque-individuelle/vortex-trois-zones-v8.png',
        'velo-circuit-v8-collectif-actif': 'apercus/bibliotheque-v2/variantes/velo-circuit-groupe-v8.png',
        'indiv-tricycle-circuit-couleurs-v7': 'apercus/bibliotheque-individuelle/tricycle-circuit-couleurs-v7.png',
        'indiv-saut-zone-v6': 'apercus/bibliotheque-individuelle/saut-zone-reception-v6.png',
        'indiv-velo-couleur-v6': 'apercus/bibliotheque-individuelle/velo-couloir-couleur-v6.png',
        'indiv-tricycle-couleur-v6': 'apercus/bibliotheque-individuelle/tricycle-couloir-couleur-v6.png',
        'indiv-vortex-couloirs-v4': 'apercus/bibliotheque-individuelle/vortex-trois-zones-v4.png',
        'indiv-javelot-couleurs-v4': 'apercus/bibliotheque-individuelle/javelot-couleurs-v4.png',
        'indiv-tricycle-ligne-v4': 'apercus/bibliotheque-individuelle/tricycle-ligne-v4.png',
        'indiv-velo-couleurs-v4': 'apercus/bibliotheque-individuelle/velo-reperes-couleur-v4.png',
        'indiv-javelot-deux-zones': 'apercus/bibliotheque-individuelle/javelot-zones-v3.png',
        'indiv-balle-deux-distances': 'apercus/bibliotheque-individuelle/balle-deux-distances-v3.png',
        'indiv-course-sections': 'apercus/bibliotheque-individuelle/course-deux-sections-v3.png',
        'indiv-boccia-deux-balles': 'apercus/bibliotheque-individuelle/boccia-deux-balles-choix.png',
        'indiv-boccia-signal': 'apercus/bibliotheque-individuelle/boccia-signal-jack.png',
        'indiv-velo-arrivee': 'apercus/bibliotheque-individuelle/velo-arrivee-zone-2027.png',
        'indiv-tricycle-arrivee': 'apercus/bibliotheque-individuelle/tricycle-arrivee-zone-2027.png',
        'indiv-saut-elan': 'apercus/bibliotheque-individuelle/saut-elan-reperes-2027.png',
        'indiv-boccia-jack-repere': 'apercus/bibliotheque-individuelle/boccia-jack-couloir-2026.png',
        'indiv-fauteuil-arrivee': 'apercus/bibliotheque-individuelle/course-fauteuil-arrivee-2026.png',
        'tricycle-reperes-collectif-actif': 'apercus/bibliotheque-v2/variantes/tricycle-circuit-collectif-2026.png',
        'indiv-boccia-balle-cible': 'apercus/bibliotheque-individuelle/boccia-balle-cible-2026.png',
        'indiv-course-arrivee': 'apercus/bibliotheque-individuelle/course-arrivee-repere-2026.png',
        'course-couloirs-collectif-actif': 'apercus/bibliotheque-v2/variantes/course-couloir-groupe-libre-2026.png',
        'indiv-fauteuil-porte': 'apercus/bibliotheque-individuelle/fauteuil-porte-plots-2026.png',
        'indiv-velo-reperes': 'apercus/bibliotheque-individuelle/velo-circuit-reperes-2026.png',
        'saut-appel-collectif-actif': 'apercus/bibliotheque-v2/variantes/saut-course-appel-collectif-2026.png',
        'tricycle-signal-collectif-actif': 'apercus/bibliotheque-v2/variantes/tricycles-signaux-collectifs-2026.png',
        'indiv-tricycle-signal': 'apercus/bibliotheque-individuelle/tricycle-signal-piste-2026.png',
        'indiv-fauteuil-signal-couleur': 'apercus/bibliotheque-individuelle/fauteuil-signal-couleur-2026.png',
        'velo-signal-collectif-actif': 'apercus/bibliotheque-v2/variantes/velo-depart-collectif-2026.png',
        'indiv-tricycle-reperes': 'apercus/bibliotheque-individuelle/tricycle-circuit-plots-2026.png',
        'indiv-balle-signal': 'apercus/bibliotheque-individuelle/balle-signal-zones-2026.png',
        'indiv-tricycle-portes': 'apercus/bibliotheque-individuelle/tricycle-plot-piste-2026.png',
        'indiv-velo-signal': 'apercus/bibliotheque-individuelle/velo-signal-2026.png',
        'indiv-saut-appel': 'apercus/bibliotheque-individuelle/saut-appel-repere-2026.png',
        'indiv-balle-zones': 'apercus/bibliotheque-individuelle/balle-lestee-deux-zones-2026.png',
        'course-signal-collectif-actif': 'apercus/bibliotheque-v2/variantes/course-depart-collectif-2026.png',
        'indiv-developpe-illustration': 'apercus/bibliotheque-individuelle/developpe-couche-capture-validee.jpg',
        'indiv-boccia-distances': 'apercus/bibliotheque-individuelle/boccia-cible-couleur-fauteuil.png',
        'velo-virage-collectif-actif': 'apercus/bibliotheque-v2/variantes/velo-collectif-virage-piste.png',
        'sarbacane-collectif-actif': 'apercus/bibliotheque-v2/variantes/sarbacane-cibles-paralleles.png',
        'tricycle-collectif-actif': 'apercus/bibliotheque-v2/variantes/tricycle-collectif-inclusif.png',
        'tricycle-virage-collectif-actif': 'apercus/bibliotheque-v2/variantes/tricycles-tours-groupe.png',
        'indiv-javelot-zone': 'apercus/bibliotheque-individuelle/javelot-fusee-lancer.png',
        'boccia-zones-collectif-actif': 'apercus/bibliotheque-v2/variantes/boccia-zones-groupe-2026.png',
        'balle-couloir-collectif-actif': 'apercus/bibliotheque-v2/variantes/balle-inclusive-couloir.png',
        'vortex-couloir-collectif-actif': 'apercus/bibliotheque-v2/variantes/vortex-inclusif-couloir.png',
        'fauteuil-collectif-actif': 'apercus/bibliotheque-v2/variantes/fauteuil-collectif-inclusif.png',
        'fauteuil-signal-collectif-actif': 'apercus/bibliotheque-v2/variantes/fauteuil-depart-collectif-2026.png',
        'individuel-courseMarchee50': 'apercus/bibliotheque-individuelle/course-50-inclusive.png',
    }
    for key, source in inclusive.items():
        assert sources.get(key) == source and (ROOT / source).is_file(), f'Source inclusive manquante : {key}'
        encoded = base64.b64encode((ROOT / 'tools/illustrations' / f'{key}.jpg').read_bytes()).decode('ascii')
        assert encoded in html, f'Illustration non embarquée : {key}'
    assert 'id="welcomeScreen"' in html, "Welcome photo screen (#welcomeScreen) must be preserved"
    assert 'class="welcome-bg-img" alt="" src="data:image/' in html, "Original background photo (.welcome-bg-img) must be preserved"
    assert 'id="welcomeEnterBtn"' in html and '>Entrer</button>' in html, "Single Entrer button must be present on welcome screen"
    assert 'id="lockPin"' not in html and 'id="lockUser"' not in html and 'id="lockScreen"' not in html, "PIN fields and lockScreen must be completely removed"
    assert "cloudflareinsights" not in html, "Cloudflare beacon must be removed"
    assert '<script src="chart.umd.js"></script>' in html, "APK asset must reference local chart.umd.js"

    # Extract main script and run behavioral assertions in Node.js VM
    m = re.search(r"<script>(.*?)</script>", html, re.DOTALL)
    assert m, "Main <script> not found"
    app_js = m.group(1)

    node_harness = r"""
const fs = require("fs");
const vm = require("vm");
const assert = require("assert");

const code = fs.readFileSync(process.argv[2], "utf8");
const store = {};
const dummyEl = () => ({
  style: {}, dataset: {}, hidden: false, classList: { add(){}, remove(){}, toggle(){}, contains(){ return false; } },
  innerHTML: "", textContent: "", value: "", checked: false,
  appendChild(){}, remove(){}, addEventListener(){}, setAttribute(){}, getAttribute(){ return ""; }, focus(){},
  getContext(){ return {}; }, toDataURL(){ return "data:image/png;base64,"; },
  querySelector(){ return dummyEl(); }, querySelectorAll(){ return []; }, cloneNode(){ return dummyEl(); }
});
const els = {};
const getEl = (id) => {
  if (!els[id]) els[id] = dummyEl();
  return els[id];
};
const ctx = {
  console, Math, Date, JSON, Number, String, Boolean, Array, Object, RegExp, Set, Map, Promise,
  parseFloat, parseInt, isNaN, setTimeout: ()=>1, clearTimeout(){}, setInterval: ()=>1, clearInterval(){},
  encodeURIComponent, decodeURIComponent,
  sessionStorage: { getItem: k => store["ss_"+k]||null, setItem: (k,v)=>{ store["ss_"+k]=String(v); }, removeItem: k=>{ delete store["ss_"+k]; } },
  localStorage: { getItem: k => store[k]||null, setItem: (k,v)=>{ store[k]=String(v); }, removeItem: k=>{ delete store[k]; } },
  location: { protocol: "file:", port: "", href: "file:///yanis-handisport.html" },
  document: {
    body: dummyEl(),
    getElementById: (id)=>getEl(id),
    querySelector: ()=>dummyEl(),
    querySelectorAll: ()=>[],
    createElement: ()=>dummyEl(),
    addEventListener(){},
    hidden: false
  },
  navigator: { vibrate(){} },
  addEventListener(){},
  print(){},
  indexedDB: { open(){ return { onupgradeneeded:null, onsuccess:null, onerror:null }; } },
  Chart: Object.assign(function(){ return { destroy(){} }; }, { defaults: {} }),
  Blob: function(){}, URL: { createObjectURL: ()=>"", revokeObjectURL(){} },
  confirm: ()=>true
};
ctx.window = ctx;
vm.createContext(ctx);
vm.runInContext(code, ctx);

// 1. Charge les sportifs de démonstration
vm.runInContext(`loadDemo();`, ctx);
assert.strictEqual(vm.runInContext(`Object.keys(DISCIPLINES).length`, ctx), 14, "14 disciplines requises");

// 2. Test officiel JNAH Développé Couché :
// - Léa profil démo (F, U17, 52 kg) 28 kg x 3.5 = 167.68 pts
// - Léa avec poids précisé 34 kg (F, U17, 34 kg) 28 kg x 3.5 = 204.34 pts
const dcScores = vm.runInContext(`
  const parsedDc52 = yhParseSmartLines("Léa développé couché 28 kg note 3,5");
  const resDc52 = yhRecordVerifiedPerformance(parsedDc52[0]);
  if(!resDc52.ok) throw new Error(resDc52.error);
  const parsedDc34 = yhParseSmartLines("Léa développé couché poids 34 kg : 28 kg note 3,5");
  const resDc34 = yhRecordVerifiedPerformance(parsedDc34[0]);
  if(!resDc34.ok) throw new Error(resDc34.error);
  ({ s52: resDc52.bestVal, s34: resDc34.bestVal });
`, ctx);
assert.strictEqual(dcScores.s52, 167.68, "Score JNAH Léa (52 kg) attendu = 167.68, obtenu = " + dcScores.s52);
assert.strictEqual(dcScores.s34, 204.34, "Score JNAH Léa (34 kg) attendu = 204.34, obtenu = " + dcScores.s34);

// 3. Test piège du 50m + décimales parlées "virgule" + meilleur temps ("down") + refus honnête sportif inconnu
const f50Best = vm.runInContext(`
  const parsedUnknown = yhParseSmartLines("EnzoInconnu course fauteuil 50m : 13,4 s");
  const resUnknown = yhRecordVerifiedPerformance(parsedUnknown[0]);
  if(resUnknown.ok) throw new Error("Un sportif inconnu ne doit jamais être enregistré silencieusement");
  const parsed50 = yhParseSmartLines("Léa course fauteuil 50m : 13 virgule 4 s et 12,9 s");
  const res50 = yhRecordVerifiedPerformance(parsed50[0]);
  if(!res50.ok) throw new Error(res50.error);
  res50.bestVal;
`, ctx);
assert.strictEqual(f50Best, 12.9, "Meilleur temps 50m fauteuil attendu = 12.9 (sans capter '50' !), obtenu = " + f50Best);

// Remplacement du nom sans changer la clé ni perdre les anciens résultats.
const renamed50 = JSON.parse(vm.runInContext(`JSON.stringify((()=>{
  const oldAthlete={disciplines:{courseMarchee50:true},performances:{courseMarchee50:[{id:'ancien',date:'2025-03-01',temps:13.5}]}};
  const before=JSON.stringify(oldAthlete);
  const oldResults=allPerfs(oldAthlete,'courseMarchee50');
  const standing=yhParseSmartLines('Léa course 50 mètres : 12,9 secondes')[0];
  const seated=yhParseSmartLines('Léa course 50 m fauteuil : 13,4 secondes')[0];
  return {name:DISCIPLINES.courseMarchee50.name, enabled:enabledDiscs(oldAthlete), oldResults,
    unchanged:before===JSON.stringify(oldAthlete), standing:standing.disc, seated:seated.disc,
    session:yhParseSessionPrompt('séance course 50 mètres').disciplines,
    oldAlias:yhDetectDiscipline(yhNorm('course marchée 50 m'),oldAthlete).disc,
    exercise:DISC_EXO.courseMarchee50.map(e=>e.nom)};
})())`,ctx));
assert.strictEqual(renamed50.name,'Course — 50 m');
assert(renamed50.unchanged && renamed50.enabled.includes('courseMarchee50'));
assert.strictEqual(renamed50.oldResults[0].temps,13.5);
assert.strictEqual(renamed50.standing,'courseMarchee50');
assert.strictEqual(renamed50.seated,'courseFauteuil50');
assert.deepStrictEqual(renamed50.session,['courseMarchee50']);
assert.strictEqual(renamed50.oldAlias,'courseMarchee50');
assert(renamed50.exercise.every(n=>!n.toLowerCase().includes('marche')));

// Sarbacane : les scores de tous les tirs sont additionnés, y compris zéro ; les anciens résultats ne sont pas réécrits.
const sarbaCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const a=state.athletes[0]; a.disciplines.sarbacane=true; a.performances.sarbacane=[{id:'ancien',date:'2020-01-01',valeur:44,details:{essais:[{n:1,v:44}]}}];
 const parsed=yhParseSmartLines('Léa sarbacane 10 9 8 7 6 5 4 0')[0];
 const res=yhRecordVerifiedPerformance(parsed);
 const saved=a.performances.sarbacane.find(p=>p.id==='ancien');
 return {parsed:parsed.essais,ok:res.ok,total:res.bestVal,essais:res.perf.details.essais,previous:saved.valeur,score:res.perf.details.score,hasBest:'meilleurLancer' in res.perf.details};
})())`,ctx));
assert(sarbaCheck.ok); assert.strictEqual(sarbaCheck.total,49); assert.strictEqual(sarbaCheck.score,49);
assert.strictEqual(sarbaCheck.essais.length,8); assert.strictEqual(sarbaCheck.previous,44); assert(!sarbaCheck.hasBest);
const formCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const a=state.athletes[0], old=document.querySelectorAll, oldRender=renderTabPerformances;
 const inputs=['10','9','8','7','6','5','4','0'].map(value=>({value}));
 document.querySelectorAll=(q)=>q==='#yhEssaisInputs input'?inputs:[]; renderTabPerformances=()=>{};
 for(const id of ['p_date','p_lieu','p_type','p_obj','p_comm']) document.getElementById(id).value='';
 const before=a.performances.sarbacane.length;
 try{addPerformance(a.id,'sarbacane');}finally{document.querySelectorAll=old;renderTabPerformances=oldRender;}
 const p=a.performances.sarbacane.find(p=>p.id!=='ancien' && p.details.essais.length===8 && p.valeur===49);
 return {before,after:a.performances.sarbacane.length,found:!!p};
})())`,ctx));
assert(formCheck.found && formCheck.after===formCheck.before+1, 'Formulaire : huit tirs et total 49 sauvegardés');
const moreTries=JSON.parse(vm.runInContext(`JSON.stringify((()=>{const a=state.athletes[0];const r=yhRecordVerifiedPerformance({athleteId:a.id,disc:'vortex',essais:[1,2,3,4,5,6,7]});return {ok:r.ok,best:r.bestVal,n:r.perf.details.essais.length};})())`,ctx));
assert(moreTries.ok && moreTries.best===7 && moreTries.n===7);

// Séance individuelle, ordre des étapes et fractionné configurable.
const indivCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const s=yhCreateIndividualSession({athleteId:state.athletes[0].id,discipline:'sarbacane',warm:10,tabata:15,atelier:20,relax:8,work:20,rest:30});
 return {mode:s.mode,ids:s.sportifIds,steps:s.plan5Etapes.map(st=>st.titre),duree:s.dureeCible,tabata:s.tabata,
   bad:yhCreateIndividualSession({discipline:'boccia',warm:10,tabata:15,atelier:20,relax:8,work:0,rest:30}),
   t0:yhTabataState(0,20,30,900),t20:yhTabataState(20,20,30,900),t50:yhTabataState(50,20,30,900),end:yhTabataState(900,20,30,900),
   partial:yhTabataState(895,20,30,900)};
})())`,ctx));
assert.strictEqual(indivCheck.mode,'indiv'); assert.strictEqual(indivCheck.ids.length,1); assert.strictEqual(indivCheck.duree,53);
assert(indivCheck.steps[0].includes('Échauffement') && indivCheck.steps[1].includes('Tabata') && indivCheck.steps.at(-1).includes('Relaxation'));
assert.strictEqual(indivCheck.tabata.durationMin,15); assert.strictEqual(indivCheck.tabata.workSec,20); assert.strictEqual(indivCheck.tabata.restSec,30);
assert.strictEqual(indivCheck.bad,null); assert.strictEqual(indivCheck.t0.phase,'Travail'); assert.strictEqual(indivCheck.t20.phase,'Récupération');
assert.strictEqual(indivCheck.t50.phase,'Travail'); assert.strictEqual(indivCheck.end.phase,'Terminé'); assert.strictEqual(indivCheck.partial.remaining,5);
const formats=JSON.parse(vm.runInContext(`JSON.stringify(['individuel','collectif','jeu'].map(format=>{
 const s=yhCreateIndividualSession({discipline:'boccia',warm:10,tabata:15,atelier:20,relax:8,work:30,rest:30,format});
 return {format:s.tabata.format,warm:s.plan5Etapes[0].titre,tabata:s.plan5Etapes[1],relax:s.plan5Etapes.at(-1).titre};
}))`,ctx));
assert.deepStrictEqual(formats.map(s=>s.format),['individuel','collectif','jeu']);
assert(formats.every(s=>s.warm==='Échauffement' && s.tabata.points[0].includes('Après l’échauffement') && s.relax.includes('Relaxation')));
assert(formats[1].tabata.organisation.includes('participants')); assert(formats[2].tabata.points.some(p=>p.includes('couleur')));
const multiIndividual=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const ds=['sarbacane','boccia','vortex','courseMarchee50','courseFauteuil50','course100','tricycle200'];
 const s=yhCreateIndividualSession({disciplines:ds,warm:10,tabata:15,atelier:20,relax:8,work:20,rest:30});
 const stored=JSON.parse(localStorage.getItem(STORAGE_KEY)).prepa.seances.find(x=>x.id===s.id);
 const root=document.getElementById('testIndividualRoot'); yhRenderIndividualTab(root);
 const before=prepa().seances.length;
 const empty=yhCreateIndividualSession({disciplines:[],warm:10,tabata:15,atelier:20,relax:8,work:20,rest:30});
 const html=yhIllustrated5StepHTML(s);
 return {ds:s.disciplines,steps:s.plan5Etapes.map(x=>x.disc).filter(Boolean),duration:s.dureeCible,stored:stored.disciplines,html,ui:root.innerHTML,empty,unchanged:prepa().seances.length===before};
})())`,ctx));
assert.deepStrictEqual(multiIndividual.ds,['sarbacane','boccia','vortex','courseMarchee50','courseFauteuil50','course100','tricycle200']);
assert.deepStrictEqual(multiIndividual.steps,multiIndividual.ds); assert.deepStrictEqual(multiIndividual.stored,multiIndividual.ds);
assert.strictEqual(multiIndividual.duration,173); assert(multiIndividual.html.includes('Atelier individuel — Boccia'));
assert(multiIndividual.ui.includes('yi_disciplines') && multiIndividual.ui.includes('Créer la séance et ouvrir les propositions IA') && multiIndividual.ui.includes('Ouvrir la séance et son IA'));
assert.strictEqual(multiIndividual.empty,null); assert(multiIndividual.unchanged);

// 4. Test 3 essais Vortex + Undo 1-clic
const undoCount = vm.runInContext(`
  const beforeN = (getAthlete(state.athletes[0].id).performances.vortex || []).length;
  const pV = yhParseSmartLines("Léa vortex 14,50 16,10 15,20");
  const rV = yhRecordVerifiedPerformance(pV[0]);
  if(!rV.ok || rV.bestVal !== 16.1) throw new Error("Vortex commit failed");
  yhUndoLog(state.yanisLog[0].logId);
  const afterN = (getAthlete(state.athletes[0].id).performances.vortex || []).length;
  afterN - beforeN;
`, ctx);
assert.strictEqual(undoCount, 0, "Undo 1-clic doit restaurer le compte exact");

// 5. Test détection d'homonyme (sécurité anti-erreur de fiche)
const homonymDetected = vm.runInContext(`
  state.athletes.push({ id: "hom2", nom: "Léa", prenom: "Payet", disciplines: { vortex: true }, performances: {} });
  const pH = yhParseSmartLines("Léa vortex 15,0");
  pH[0].athStatus === "ambiguous" && pH[0].athCandidates.length >= 2;
`, ctx);
assert.strictEqual(homonymDetected, true, "Deux sportifs prénommés Léa doivent déclencher l'alerte homonyme");
vm.runInContext(`state.athletes = state.athletes.filter(a=>a.id!=="hom2");`, ctx);

// 5b. Test cas réel dictée vocale : "Noham lancé de vortex 7m60 le 12 octobre"
// - Reconnaissance phonétique Noham <-> Noam
// - "7m60" et "7 m 60" et "7 mètres 60" = 1 seule donnée 7.6 m (pas 7 m et 60 m !)
// - "le 12 octobre" = date YYYY-10-12 (et 12 n'est JAMAIS ajouté dans essais !)
// - Si le jeune n'existe pas encore dans Sportifs, proposition directe "Noham" + création 1-clic
const spokenNohamCheck = JSON.parse(vm.runInContext(`
  // Cas A : pas encore dans Sportifs -> suggestedNewName = "Noham", création 1-clic
  yhParsedDrafts = yhParseSmartLines("noham lancé de vortex 7m60 le 12 octobre");
  const suggested = yhParsedDrafts[0].suggestedNewName;
  yhQuickCreateSuggestedAthlete(0);
  const createdId = yhParsedDrafts[0].athleteId;
  // Renomme la fiche en "Noam" (sans h) pour prouver que la dictée "Noham" (avec h) retrouve quand même le jeune !
  getAthlete(createdId).prenom = "Noam";
  const pSpoken1 = yhParseSmartLines("Noham lancé de vortex 7m60 le 12 octobre")[0];
  const pSpoken2 = yhParseSmartLines("Noham lancé de vortex 7 m 60 et 8 mètres 05 le 1er octobre 2026")[0];
  const pKeepSep = yhParseSmartLines("Léa vortex 14,50 m, 15,20 m et 14,80 m")[0];
  const pKeepInt = yhParseSmartLines("Léa vortex 14 m, 15 m")[0];
  const pTimed = yhParseSmartLines("Léa course fauteuil 50m 13s40 le 12/10/2026")[0];
  state.athletes = state.athletes.filter(a=>a.id!==createdId);
  JSON.stringify({
    suggested,
    matchedPhonetic: pSpoken1.athleteId === createdId && pSpoken1.athStatus === "exact",
    disc1: pSpoken1.disc,
    essais1: pSpoken1.essais,
    date1Ends: pSpoken1.date.slice(5),
    comm1: pSpoken1.commentaire,
    essais2: pSpoken2.essais,
    date2: pSpoken2.date,
    essaisSep: pKeepSep.essais,
    essaisInt: pKeepInt.essais,
    timedEssais: pTimed.essais,
    timedDate: pTimed.date
  });
`, ctx));
assert.strictEqual(spokenNohamCheck.suggested, "Noham", "Doit détecter 'Noham' même dicté en minuscules");
assert.strictEqual(spokenNohamCheck.matchedPhonetic, true, "Doit relier 'Noham' dicté à la fiche 'Noam' (tolérance phonétique)");
assert.strictEqual(spokenNohamCheck.disc1, "vortex", "Doit détecter le lancer de vortex");
assert.deepStrictEqual(spokenNohamCheck.essais1, [7.6], "7m60 le 12 octobre doit donner uniquement [7.6] et jamais [7, 60, 12]");
assert.strictEqual(spokenNohamCheck.date1Ends, "10-12", "le 12 octobre doit donner le mois 10 et jour 12");
assert.strictEqual(spokenNohamCheck.comm1, "", "Aucun résidu de commentaire parasite sur 'Noham lancé de vortex 7m60 le 12 octobre'");
assert.deepStrictEqual(spokenNohamCheck.essais2, [7.6, 8.05], "7 m 60 et 8 mètres 05 doit donner [7.6, 8.05]");
assert.strictEqual(spokenNohamCheck.date2, "2026-10-01", "le 1er octobre 2026 doit donner 2026-10-01");
assert.deepStrictEqual(spokenNohamCheck.essaisSep, [14.5, 15.2, 14.8], "Ne doit jamais casser '14,50 m, 15,20 m et 14,80 m'");
assert.deepStrictEqual(spokenNohamCheck.essaisInt, [14, 15], "Ne doit jamais fusionner deux lancers entiers '14 m, 15 m'");
assert.deepStrictEqual(spokenNohamCheck.timedEssais, [13.4], "13s40 doit donner [13.4]");
assert.strictEqual(spokenNohamCheck.timedDate, "2026-10-12", "12/10/2026 doit donner 2026-10-12");

// 6. Test générateur de séance groupe 5 étapes + pause goûter + illustrations SVG
const s5Check = vm.runInContext(`
  const s5 = yhCreate5StepSession({ nbJeunes: 5, disciplines: ["boccia", "sarbacane"] });
  const html5 = yhIllustrated5StepHTML(s5);
  ({
    steps: s5.plan5Etapes.length,
    hasGouter: s5.plan5Etapes[2].titre.toLowerCase().includes("goûter"),
    imageCount: html5.split('<img src="data:image/jpeg;base64,').length - 1,
    catalogKeys: Object.keys(YH_EXO_SVG).length,
    imageKeys: Object.keys(YH_ILLUSTRATIONS).length,
    fallbackIsSvg: yhGetExoDiagram("inconnue").svg.startsWith("<svg")
  });
`, ctx);
assert.strictEqual(s5Check.steps, 5, "La séance doit comporter exactement 5 étapes");
assert.strictEqual(s5Check.hasGouter, true, "L'étape 3 doit être la Pause goûter & hydratation");
assert.strictEqual(s5Check.imageCount, 5, "Les illustrations disponibles sont embarquées ; les ateliers collectifs non vérifiés restent sans image automatique");
assert.strictEqual(s5Check.catalogKeys, 17, "Catalogue de secours SVG requis");
assert.strictEqual(s5Check.imageKeys, 123, "Illustrations des disciplines, fractionné et ateliers requis");
assert(vm.runInContext(`yhImageExists('javelot-preparation-collectif-actif') && yhExerciseImageMatchesMode('javelot-preparation-collectif-actif','collectif') && yhImageExists('echauffement-rollator-collectif-actif') && yhExerciseImageMatchesMode('echauffement-rollator-collectif-actif','collectif')`,ctx));
assert(s5Check.fallbackIsSvg, "Un schéma de secours doit rester disponible");
assert(vm.runInContext(`Object.keys(YH_EXO_SVG).every(k=>YH_ILLUSTRATIONS[k] && YH_ILLUSTRATIONS[k].startsWith('data:image/jpeg;base64,'))`,ctx), "Chaque étape dispose de son image embarquée");
const exported = vm.runInContext(`(()=>{ let captured=''; const previous=download; download=(name,content)=>{captured=content}; try { yhExportSeanceOrdi(''); } finally { download=previous; } return captured; })()`,ctx);
assert(exported.includes('<img src="data:image/jpeg;base64,'), "La fiche exportée doit embarquer ses images");
assert(!exported.includes('<img src="http'), "La fiche exportée ne dépend pas d'images distantes");
vm.runInContext(`yhYanisSubTab='dictee'; renderYanisView()`,ctx);
assert(els.yanisSubnav.innerHTML.includes('Présences / absences') && els.yanisSubnav.innerHTML.includes('Jeux et variantes'), "Les deux nouveaux onglets doivent être accessibles");


// Demande utilisateur : 5 activités, horaires précis, groupe du matin.
const sessionParsed = JSON.parse(vm.runInContext(`JSON.stringify(yhParseSessionPrompt("séance groupe du matin de 9h à 11h avec pause goûter à 10h pour 5 activités : boccia, lancé de vortex, sarbacane, tricycle, course"))`,ctx));
assert.deepStrictEqual(sessionParsed.disciplines, ["boccia","vortex","sarbacane","tricycle200","course100"]);
assert.strictEqual(sessionParsed.start,"09:00"); assert.strictEqual(sessionParsed.end,"11:00"); assert.strictEqual(sessionParsed.snack,"10:00"); assert.strictEqual(sessionParsed.group,"matin");
const sessionDetails=JSON.parse(vm.runInContext(`JSON.stringify((()=>{const s=yhCreate5StepSession({nbJeunes:5,sportifIds:[],disciplines:["boccia","vortex","sarbacane","tricycle200","course100"],start:"09:00",end:"11:00",snack:"10:00",group:"matin"});return {steps:s.plan5Etapes, label:s.labelGroupe, ids:s.sportifIds, duree:s.dureeCible, html:yhIllustrated5StepHTML(s)};})())`,ctx));
assert.strictEqual(sessionDetails.steps.filter(s=>s.disc).length,5);
assert.strictEqual(sessionDetails.steps.find(s=>s.cls==="step-snack").heureDebut,"10:00");
assert.strictEqual(sessionDetails.steps[0].heureDebut,"09:00"); assert.strictEqual(sessionDetails.steps.at(-1).heureFin,"11:00");
assert.strictEqual(sessionDetails.duree,120); assert.strictEqual(sessionDetails.ids.length,0); assert(sessionDetails.label.includes("matin")); assert(sessionDetails.html.includes("10:00"));
// Toutes les disciplines du catalogue restent accessibles, sans plafond à 5.
const multi = JSON.parse(vm.runInContext(`JSON.stringify((()=>{const all=Object.keys(DISCIPLINES); const s=yhCreate5StepSession({disciplines:all,nbJeunes:5,start:"09:00",end:"12:00",snack:"10:30"});return {all,steps:s.plan5Etapes,html:yhIllustrated5StepHTML(s)};})())`,ctx));
assert.strictEqual(multi.steps.filter(st=>st.disc).length,14);
assert.deepStrictEqual(multi.steps.filter(st=>st.disc).map(st=>st.disc),multi.all);
assert.strictEqual(multi.steps.find(st=>st.cls==="step-snack").heureDebut,"10:30");
assert.strictEqual(multi.steps.at(-1).heureFin,"12:00");
assert(multi.html.includes("Atelier 14")); assert(multi.html.includes("activités 13 à 14"));
const spokenMore=JSON.parse(vm.runInContext(`JSON.stringify(yhParseSessionPrompt("groupe du matin de 9h à 11h goûter à 10h : boccia, vortex, sarbacane, tricycle, course, saut en longueur, développé couché et balle lestée"))`,ctx));
assert.deepStrictEqual(spokenMore.disciplines,["boccia","vortex","sarbacane","tricycle200","course100","sautLongueur","developpeCouche","balleLestee"]);
const afternoon=JSON.parse(vm.runInContext(`JSON.stringify(yhParseSessionPrompt("groupe de l'après-midi de 14h à 16h goûter à 15h course et boccia"))`,ctx));
assert.strictEqual(afternoon.group,"apres midi"); assert.strictEqual(afternoon.start,"14:00"); assert.strictEqual(afternoon.snack,"15:00");
assert.strictEqual(vm.runInContext(`yhCreate5StepSession({disciplines:["boccia","vortex","sarbacane"],start:"09:00",end:"09:30",snack:"09:05"})`,ctx),null);

// Fiches-jeux pour les 14 disciplines et apparition dans les ateliers générés.
const gameCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{const keys=Object.keys(DISCIPLINES); const ses=yhCreate5StepSession({nbJeunes:1,disciplines:["boccia","vortex","sarbacane"]}); return {missing:keys.filter(k=>!yhGameForDiscipline(k)),games:ses.plan5Etapes.filter(st=>st.disc).map(st=>!!st.yhGame), b:yhGameForDiscipline("boccia")};})())`,ctx));
assert.deepStrictEqual(gameCheck.missing,[]); assert(gameCheck.games.every(Boolean), "Chaque atelier reçoit une proposition de jeu");
for(const field of ["nom","objectif","materiel","regle","evolution","variante"]) assert(gameCheck.b[field]);
assert(gameCheck.b.variante.includes("Individuel") && gameCheck.b.variante.includes("Collectif"));
const gameLibraryCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const keys=Object.keys(DISCIPLINES), games=keys.flatMap(k=>yhGamesForDiscipline(k));
 const missing=keys.filter(k=>yhGamesForDiscipline(k).length<13);
 const invalid=games.filter(g=>!g.nom||!g.consigne||!g.critere||!g.evolution||!g.individuel||!g.collectif||!g.materiel||!g.securite||g.etapes.length!==3).map(g=>g.id);
 return {count:games.length,missing,invalid,unique:new Set(games.map(g=>g.id)).size};
})())`,ctx));
assert.strictEqual(gameLibraryCheck.count,182); assert.strictEqual(gameLibraryCheck.unique,182); assert.deepStrictEqual(gameLibraryCheck.missing,[]); assert.deepStrictEqual(gameLibraryCheck.invalid,[]);
const decadeRotation=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const a=state.athletes[0], ids=[], before=prepa().seances.length;
 for(let i=0;i<10;i++){const date=new Date(Date.UTC(2050,0,1+i*7)).toISOString().slice(0,10); const s=yhCreateIndividualSession({athleteId:a.id,discipline:'vortex',date,warm:10,tabata:15,atelier:20,relax:8,work:20,rest:30});ids.push(s.plan5Etapes.find(st=>st.disc==='vortex').yhGame.id);}
 const legacy=yhGamesForDiscipline('vortex').slice(0,3).map(x=>x.id);
 return {ids,legacy,added:prepa().seances.length-before};
})())`,ctx));
assert.strictEqual(new Set(decadeRotation.ids).size,10); assert.strictEqual(decadeRotation.added,10); assert.deepStrictEqual(decadeRotation.legacy,['vortex:0','vortex:1','vortex:2']);
const gameSearchCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const cards=[{dataset:{gameSearch:'viser la cible'},hidden:false},{dataset:{gameSearch:'depart en couloir'},hidden:false}];
 document.getElementById('yhGameSearch').value='CIBLE'; document.getElementById('yhGameCards').querySelectorAll=()=>cards;
 yhFilterGameCards(); return {first:cards[0].hidden,second:cards[1].hidden,count:document.getElementById('yhGameCount').textContent};
})())`,ctx));
assert(!gameSearchCheck.first && gameSearchCheck.second && gameSearchCheck.count.includes('1 jeu affiché'));
const extraImage=vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('sarbacane')[4],'indiv')`,ctx);
assert.strictEqual(extraImage,'individuel-sarbacane');
const newImages=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const get=(d,i,m)=>yhGameImageKey(yhGamesForDiscipline(d)[i],m);
 const all=Object.keys(DISCIPLINES).flatMap(d=>yhGamesForDiscipline(d));
 return {boccia:get('boccia',3,'indiv'),bocciaGroup:get('boccia',3,'collectif'),course:get('courseMarchee50',1,'collectif'),tricycle:get('tricycle200',0,'indiv'),coveredIndividual:all.filter(g=>yhGameImageKey(g,'indiv')).length,coveredGroup:all.filter(g=>yhGameImageKey(g,'collectif')).length};
})())`,ctx));
assert.strictEqual(newImages.boccia,'indiv-boccia-couloir'); assert.strictEqual(newImages.bocciaGroup,'boccia-couloir-collectif-actif');
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('vortex')[0],'collectif')`,ctx),'vortex-couloir-collectif-actif');
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('sautLongueur')[0],'collectif')`,ctx),'saut-tapis-collectif-actif');
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('cyclisme2400')[0],'indiv')`,ctx),'indiv-velo-tour');
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('tricycle2400')[0],'indiv')`,ctx),'indiv-tricycle-tour');
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('tricycle2400')[2],'indiv')`,ctx),'indiv-tricycle-virage');
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('course100')[9],'indiv')`,ctx),'indiv-course100-repere');
assert(vm.runInContext(`yhImageExists('indiv-tricycle-virage') && yhExerciseImageMatchesMode('indiv-tricycle-virage','indiv') && !yhExerciseImageMatchesMode('indiv-tricycle-virage','collectif')`,ctx));
for (let n=0;n<13;n++) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('sarbacane')[${n}],'collectif')`,ctx),'sarbacane-collectif-actif');
assert(vm.runInContext(`yhExerciseImageMatchesMode('sarbacane-collectif-actif','collectif') && !yhExerciseImageMatchesMode('sarbacane-collectif-actif','indiv') && yhExerciseImageMatchesMode('indiv-course-reperes','indiv')`,ctx));
assert(vm.runInContext(`yhImageExists('saut-tapis-collectif-actif') && yhExerciseImageMatchesMode('saut-tapis-collectif-actif','collectif') && !yhExerciseImageMatchesMode('saut-tapis-collectif-actif','indiv')`,ctx));
assert(vm.runInContext(`yhGameCardHTML(yhGamesForDiscipline('vortex')[0],'collectif').includes('Respecter les tours de rôle')`,ctx));
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('tricycle200')[0],'collectif')`,ctx),'tricycle-couloir-collectif-actif');
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('courseFauteuil50')[8],'collectif')`,ctx),'fauteuil-couloir-collectif-actif');
for (const n of [2,3,6,8,11,12]) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('courseFauteuil50')[${n}],'indiv')`,ctx),'indiv-fauteuil-reperes');
assert(vm.runInContext(`yhExerciseImageMatchesMode('indiv-fauteuil-reperes','indiv') && !yhExerciseImageMatchesMode('indiv-fauteuil-reperes','collectif')`,ctx));
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('courseMarchee50')[10],'collectif')`,ctx),'course-repere-collectif-actif');
assert(vm.runInContext(`yhImageExists('boccia-couloir-collectif-actif') && yhExerciseImageMatchesMode('boccia-couloir-collectif-actif','collectif') && !yhExerciseImageMatchesMode('boccia-couloir-collectif-actif','indiv')`,ctx));
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('javelotFusee')[0],'collectif')`,ctx),'', 'Pas de remplacement trompeur en collectif');
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('sautLongueur')[0],'indiv')`,ctx),'indiv-saut-longueur');
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('course100')[0],'indiv')`,ctx),'indiv-course-reperes');
for (const [d,ids,key] of [['tricycle200',[2,4,7,12],'indiv-tricycle-portes'],['cyclisme200',[1,3],'indiv-velo-signal'],['sautLongueur',[1,3,7,10,12],'indiv-saut-appel']]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'indiv')`,ctx),key);
for (const key of ['indiv-tricycle-portes','indiv-velo-signal','indiv-saut-appel']) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','indiv') && !yhExerciseImageMatchesMode('${key}','collectif')`,ctx));
for (const [d,ids,key] of [['tricycle200',[1,3],'indiv-tricycle-signal'],['tricycle2400',[1,3,5,8,11],'indiv-tricycle-reperes'],['courseFauteuil50',[10],'indiv-fauteuil-signal-couleur'],['balleLestee',[12],'indiv-balle-signal']]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'indiv')`,ctx),key);
for (const n of [1,3]) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('cyclisme200')[${n}],'collectif')`,ctx),'velo-signal-collectif-actif');
for (const key of ['indiv-tricycle-signal','indiv-tricycle-reperes','indiv-fauteuil-signal-couleur','indiv-balle-signal']) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','indiv') && !yhExerciseImageMatchesMode('${key}','collectif')`,ctx));
assert(vm.runInContext(`yhExerciseImageMatchesMode('velo-signal-collectif-actif','collectif') && !yhExerciseImageMatchesMode('velo-signal-collectif-actif','indiv')`,ctx));
for (const [d,ids,key] of [['courseFauteuil50',[7],'indiv-fauteuil-porte'],['cyclisme2400',[5,8,11],'indiv-velo-reperes'],['cyclisme200',[6,9],'indiv-velo-reperes']]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'indiv')`,ctx),key);
for (const [d,ids,key] of [['sautLongueur',[1,3,7,10,12],'saut-appel-collectif-actif'],['tricycle200',[1,3],'tricycle-signal-collectif-actif']]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'collectif')`,ctx),key);
for (const key of ['indiv-fauteuil-porte','indiv-velo-reperes']) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','indiv') && !yhExerciseImageMatchesMode('${key}','collectif')`,ctx));
for (const key of ['saut-appel-collectif-actif','tricycle-signal-collectif-actif']) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','collectif') && !yhExerciseImageMatchesMode('${key}','indiv')`,ctx));
for (const [d,ids,key] of [['boccia',[2],'indiv-boccia-balle-cible'],['courseMarchee50',[7,10],'indiv-course-arrivee'],['course100',[5],'indiv-course-arrivee']]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'indiv')`,ctx),key);
for (const [d,ids] of [['courseMarchee50',[4,8]],['course100',[6]]]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'collectif')`,ctx),'course-couloirs-collectif-actif');
for (const key of ['indiv-boccia-balle-cible','indiv-course-arrivee']) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','indiv') && !yhExerciseImageMatchesMode('${key}','collectif')`,ctx));
assert(vm.runInContext(`yhExerciseImageMatchesMode('course-couloirs-collectif-actif','collectif') && !yhExerciseImageMatchesMode('course-couloirs-collectif-actif','indiv')`,ctx));
for (const [d,ids,key] of [['boccia',[4,8,9],'indiv-boccia-jack-repere'],['courseFauteuil50',[5],'indiv-fauteuil-arrivee']]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'indiv')`,ctx),key);
for (const [d,ids] of [['tricycle2400',[1,3,5,8,11]],['tricycle200',[7,12]]]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'collectif')`,ctx),'tricycle-reperes-collectif-actif');
for (const key of ['indiv-boccia-jack-repere','indiv-fauteuil-arrivee']) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','indiv') && !yhExerciseImageMatchesMode('${key}','collectif')`,ctx));
assert(vm.runInContext(`yhExerciseImageMatchesMode('tricycle-reperes-collectif-actif','collectif') && !yhExerciseImageMatchesMode('tricycle-reperes-collectif-actif','indiv')`,ctx));
for (const [d,ids,key] of [['boccia',[7,10],'indiv-boccia-deux-balles'],['boccia',[11],'indiv-boccia-signal'],['cyclisme2400',[9,10],'indiv-velo-arrivee'],['cyclisme200',[5],'indiv-velo-arrivee'],['tricycle2400',[9,10],'indiv-tricycle-arrivee'],['tricycle200',[5],'indiv-tricycle-arrivee'],['sautLongueur',[5,8],'indiv-saut-elan']]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'indiv')`,ctx),key);
for (const key of ['indiv-boccia-deux-balles','indiv-boccia-signal','indiv-velo-arrivee','indiv-tricycle-arrivee','indiv-saut-elan']) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','indiv') && !yhExerciseImageMatchesMode('${key}','collectif')`,ctx));
for (const [d,ids,key] of [['tricycle200',[6,9],'tricycle-ligne-v5-collectif-actif'],['course100',[11,12],'course-signal-v5-collectif-actif'],['courseMarchee50',[0],'course-signal-v5-collectif-actif']]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'collectif')`,ctx),key);
for (const key of ['tricycle-ligne-v5-collectif-actif','course-signal-v5-collectif-actif']) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','collectif') && !yhExerciseImageMatchesMode('${key}','indiv')`,ctx));
for (const [d,ids,key] of [['cyclisme200',[6],'velo-ligne-v11-collectif-actif'],['course100',[0],'course-reperes-v11-collectif-actif'],['boccia',[1],'boccia-zones-v11-collectif-actif'],['sautLongueur',[5],'saut-elan-v11-collectif-actif']]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'collectif')`,ctx),key);
for (const key of ['velo-ligne-v11-collectif-actif','course-reperes-v11-collectif-actif','boccia-zones-v11-collectif-actif','saut-elan-v11-collectif-actif']) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','collectif') && !yhExerciseImageMatchesMode('${key}','indiv')`,ctx));
assert.strictEqual(vm.runInContext("yhGameImageKey(yhGamesForDiscipline('javelotFusee')[11],'indiv')",ctx),'indiv-javelot-couloirs-v10');
for (const [d,n,key] of [['tricycle2400',6,'tricycle-couleurs-v10-collectif-actif'],['courseFauteuil50',5,'fauteuil-ralentissement-v10-collectif-actif']]) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'collectif')`,ctx),key);
for (const [key,mode,other] of [['indiv-javelot-couloirs-v10','indiv','collectif'],['tricycle-couleurs-v10-collectif-actif','collectif','indiv'],['fauteuil-ralentissement-v10-collectif-actif','collectif','indiv']]) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','${mode}') && !yhExerciseImageMatchesMode('${key}','${other}')`,ctx));
for (const [d,ids,key] of [['cyclisme200',[10],'indiv-velo-signal-piste-v9'],['tricycle200',[10],'indiv-tricycle-signal-piste-v9']]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'indiv')`,ctx),key);
for (const key of ['indiv-velo-signal-piste-v9','indiv-tricycle-signal-piste-v9']) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','indiv') && !yhExerciseImageMatchesMode('${key}','collectif')`,ctx));
assert.strictEqual(vm.runInContext("yhGameImageKey(yhGamesForDiscipline('vortex')[11],'indiv')",ctx),'indiv-vortex-trois-zones-v8');
for (const [d,n] of [['cyclisme200',9],['cyclisme2400',6],['cyclisme2400',8]]) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'collectif')`,ctx),'velo-circuit-v8-collectif-actif');
for (const [key,mode,other] of [['indiv-vortex-trois-zones-v8','indiv','collectif'],['velo-circuit-v8-collectif-actif','collectif','indiv']]) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','${mode}') && !yhExerciseImageMatchesMode('${key}','${other}')`,ctx));
assert.strictEqual(vm.runInContext("yhGameImageKey(yhGamesForDiscipline('tricycle2400')[6],'indiv')",ctx),'indiv-tricycle-circuit-couleurs-v7');
assert(vm.runInContext("yhExerciseImageMatchesMode('indiv-tricycle-circuit-couleurs-v7','indiv') && !yhExerciseImageMatchesMode('indiv-tricycle-circuit-couleurs-v7','collectif')",ctx));
for (const [d,ids,key] of [['sautLongueur',[6],'indiv-saut-zone-v6'],['cyclisme200',[8],'indiv-velo-couleur-v6'],['tricycle200',[8],'indiv-tricycle-couleur-v6']]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'indiv')`,ctx),key);
for (const key of ['indiv-saut-zone-v6','indiv-velo-couleur-v6','indiv-tricycle-couleur-v6']) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','indiv') && !yhExerciseImageMatchesMode('${key}','collectif')`,ctx));
for (const [d,ids,key] of [['vortex',[10],'indiv-vortex-couloirs-v4'],['javelotFusee',[3,10],'indiv-javelot-couleurs-v4'],['tricycle200',[6,9],'indiv-tricycle-ligne-v4'],['cyclisme200',[12],'indiv-velo-couleurs-v4'],['cyclisme2400',[6],'indiv-velo-couleurs-v4']]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'indiv')`,ctx),key);
for (const key of ['indiv-vortex-couloirs-v4','indiv-javelot-couleurs-v4','indiv-tricycle-ligne-v4','indiv-velo-couleurs-v4']) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','indiv') && !yhExerciseImageMatchesMode('${key}','collectif')`,ctx));
for (const [d,ids,key] of [['vortex',[1,7],'indiv-vortex-deux-zones'],['javelotFusee',[1,5,6],'indiv-javelot-deux-zones'],['balleLestee',[5],'indiv-balle-deux-distances'],['course100',[8],'indiv-course-sections'],['courseMarchee50',[9],'indiv-course-sections']]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'indiv')`,ctx),key);
for (const key of ['indiv-vortex-deux-zones','indiv-javelot-deux-zones','indiv-balle-deux-distances','indiv-course-sections']) assert(vm.runInContext(`yhExerciseImageMatchesMode('${key}','indiv') && !yhExerciseImageMatchesMode('${key}','collectif')`,ctx));
for (const n of [1,3,6,10]) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('balleLestee')[${n}],'indiv')`,ctx),'indiv-balle-zones');
for (const [d,ids] of [['course100',[1,4,7]],['courseMarchee50',[3,5,12]]]) for (const n of ids) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('${d}')[${n}],'collectif')`,ctx),'course-signal-collectif-actif');
assert(vm.runInContext(`yhExerciseImageMatchesMode('indiv-balle-zones','indiv') && !yhExerciseImageMatchesMode('indiv-balle-zones','collectif') && yhExerciseImageMatchesMode('course-signal-collectif-actif','collectif') && !yhExerciseImageMatchesMode('course-signal-collectif-actif','indiv')`,ctx));
for (const n of [0,2,7,8,12]) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('developpeCouche')[${n}],'indiv')`,ctx),'indiv-developpe-illustration');
assert(vm.runInContext(`yhGameCardHTML(yhGamesForDiscipline('developpeCouche')[0],'indiv').includes('ne pas utiliser ce dessin comme modèle technique') && yhExerciseImageMatchesMode('indiv-developpe-illustration','indiv') && !yhExerciseImageMatchesMode('indiv-developpe-illustration','collectif')`,ctx));
for (const n of [1,4,9]) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('courseFauteuil50')[${n}],'collectif')`,ctx),'fauteuil-signal-collectif-actif');
assert(vm.runInContext(`yhExerciseImageMatchesMode('fauteuil-signal-collectif-actif','collectif') && !yhExerciseImageMatchesMode('fauteuil-signal-collectif-actif','indiv')`,ctx));
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('tricycle2400')[0],'collectif')`,ctx),'tricycle-collectif-actif');
for (const n of [1,6]) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('boccia')[${n}],'indiv')`,ctx),'indiv-boccia-distances');
for (const n of [2,4,7,12]) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('cyclisme2400')[${n}],'collectif')`,ctx),'velo-virage-collectif-actif');
assert(vm.runInContext(`yhExerciseImageMatchesMode('velo-virage-collectif-actif','collectif') && !yhExerciseImageMatchesMode('velo-virage-collectif-actif','indiv') && yhExerciseImageMatchesMode('indiv-boccia-distances','indiv')`,ctx));
for (const n of [2,4,7,12]) assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('tricycle2400')[${n}],'collectif')`,ctx),'tricycle-virage-collectif-actif');
assert(vm.runInContext(`yhImageExists('tricycle-virage-collectif-actif') && yhExerciseImageMatchesMode('tricycle-virage-collectif-actif','collectif') && !yhExerciseImageMatchesMode('tricycle-virage-collectif-actif','indiv')`,ctx));
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('balleLestee')[0],'collectif')`,ctx),'balle-lestee-collectif-actif');
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('cyclisme200')[0],'indiv')`,ctx),'indiv-velo-couloir');
assert(vm.runInContext(`yhGameCardHTML(yhGamesForDiscipline('course100')[1],'indiv').includes('Pas encore d’image spécifique')`,ctx));
assert(vm.runInContext(`yhImageExists('indiv-saut-longueur') && yhImageExists('groupe-tricycle-tour')`,ctx));
assert(vm.runInContext(`yhExerciseImageMatchesMode('indiv-saut-longueur','indiv') && !yhExerciseImageMatchesMode('indiv-saut-longueur','collectif') && yhExerciseImageMatchesMode('tricycle-collectif-actif','collectif') && !yhExerciseImageMatchesMode('groupe-tricycle-tour','collectif')`,ctx));
const personalImage=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const a=state.athletes[0]; a.objectifSaison='Saut vers la fosse';
 const e=yhSavePersonalExercise({nom:'Saut vers la fosse',disc:'sautLongueur',consignes:'Sauter vers la fosse.',dureeMin:8,mode:'individuel',image:'indiv-saut-longueur'});
 const s=yhCreateIndividualSession({athleteId:a.id,discipline:'sautLongueur',warm:10,tabata:15,atelier:20,relax:8,work:20,rest:30});
 const ix=yhSuggestedExercises(s).findIndex(x=>x.id===e.id); yhAddSuggestedExercise(s.id,ix);
 const saved=JSON.parse(localStorage.getItem(STORAGE_KEY)).prepa.seances.find(x=>x.id===s.id);
 return {id:e.id,index:ix,image:saved.plan5Etapes.find(st=>st.disc==='sautLongueur').aiIllustrations.at(-1).key};
})())`,ctx));
assert(personalImage.id && personalImage.index>=0); assert.strictEqual(personalImage.image,'indiv-saut-longueur');
vm.runInContext(`yhAiImageChoices({mode:'collectif'},{disc:'boccia'})`,ctx);
assert(els.yhAiImage.innerHTML.includes('boccia-collectif-actif'));
assert(els.yhAiImage.innerHTML.includes('javelot-preparation-collectif-actif') && els.yhAiImage.innerHTML.includes('echauffement-rollator-collectif-actif'));
assert.strictEqual(vm.runInContext(`yhGameImageKey(yhGamesForDiscipline('javelotFusee')[8],'collectif')`,ctx),'', 'La préparation ne doit pas illustrer automatiquement un lancer');
assert(!els.yhAiImage.innerHTML.includes('indiv-boccia-couloir'));
vm.runInContext(`yhAiImageChoices({mode:'indiv'},{disc:'balleLestee'})`,ctx);
assert(els.yhAiImage.innerHTML.includes('indiv-balle-lestee-zone'));
assert.strictEqual(newImages.course,''); assert.strictEqual(newImages.tricycle,'indiv-tricycle-couloir');
console.log('GAME_IMAGE_COVERAGE',JSON.stringify(newImages));
const rotationCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const a=state.athletes[0], base={athleteId:a.id,discipline:'sarbacane',warm:10,tabata:15,atelier:20,relax:8,work:20,rest:30};
 const s1=yhCreateIndividualSession({...base,date:'2040-01-03'}), s2=yhCreateIndividualSession({...base,date:'2040-01-10'}), s3=yhCreateIndividualSession({...base,date:'2040-01-17'});
 const gs=[s1,s2,s3].map(s=>s.plan5Etapes.find(st=>st.disc==='sarbacane').yhGame.id);
 const select=document.getElementById('yh_game_2'); select.value='sarbacane:0'; yhReplaceSessionGame(s3.id,2);
 const persisted=JSON.parse(localStorage.getItem(STORAGE_KEY)).prepa.seances.find(x=>x.id===s3.id);
 return {gs,chosen:s3.plan5Etapes[2].yhGame.id,persisted:persisted.plan5Etapes[2].yhGame.id,printed:yhIllustrated5StepHTML(s3).includes('Viser le centre')};
})())`,ctx));
assert.strictEqual(new Set(rotationCheck.gs).size,3); assert.strictEqual(rotationCheck.chosen,'sarbacane:0'); assert.strictEqual(rotationCheck.persisted,'sarbacane:0'); assert(rotationCheck.printed);
const progGameCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const a=state.athletes[0]; const prog={yhGameCycles:{}}, ss=[];
 for(let w=0;w<6;w++){ const s=buildSession({mode:'indiv',sportifIds:[a.id],objectifs:['precision'],discipline:'boccia',date:'2041-0'+(1+Math.floor(w/4))+'-'+String(1+7*(w%4)).padStart(2,'0'),dureeCible:60}); yhAssignPlannedGame(s,w,prog); prepa().seances.push(s); ss.push(s); }
 return {ids:ss.map(s=>s.yhPlannedGame.id),stages:ss.map(s=>s.yhPlannedGame.stage),html:fichePrintHTML(ss[0])};
})())`,ctx));
assert.strictEqual(progGameCheck.ids[0],progGameCheck.ids[1]); assert.strictEqual(progGameCheck.ids[1],progGameCheck.ids[2]);
assert.notStrictEqual(progGameCheck.ids[2],progGameCheck.ids[3]); assert.deepStrictEqual(progGameCheck.stages,[0,1,2,0,1,2]);
assert(progGameCheck.html.includes('Jeu proposé') && progGameCheck.html.includes('Réussite'));
const buildProgCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const a=state.athletes[0], oldRender=renderPrepa; renderPrepa=()=>{};
 selSportifs=[a.id];selJours=[1];selObjectifs=['precision'];
 for(const [k,v] of Object.entries({progNom:'Cycle test',progDebut:'2042-01-06',progNbSem:'4',progDuree:'60',progDisc:'boccia',progComp:'',progCompDate:''}))document.getElementById(k).value=v;
 try{buildProgFromForm();}finally{renderPrepa=oldRender;}
 const prog=prepa().programmations.at(-1), sessions=prog.semaines.map(w=>getSeance(w.seances[0]));
 const first=sessions[0], select=document.getElementById('yh_prog_game_'+first.id), stage=document.getElementById('yh_prog_stage_'+first.id);
 select.value='boccia:2';stage.value='1';yhChangeProgramGame(first.id);
 return {n:prog.semaines.length,ids:sessions.map(s=>s.yhPlannedGame.id),stage:sessions.map(s=>s.yhPlannedGame.stage),detail:seanceDetailHTML(first.id),print:progPrintHTML(prog.id)};
})())`,ctx));
assert.strictEqual(buildProgCheck.n,4); assert.strictEqual(buildProgCheck.ids[0],'boccia:2'); assert.strictEqual(buildProgCheck.stage[0],1);
assert(buildProgCheck.detail.includes('La balle à déplacer') && buildProgCheck.print.includes('étape'));
const gameImageCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const a=yhGameSnapshot(yhGamesForDiscipline('courseFauteuil50')[0],0), other=yhGameSnapshot(yhGamesForDiscipline('course100')[11],0);
 return {solo:yhGameImageKey(a,'indiv'),group:yhGameImageKey(a,'collectif'),missing:yhGameImageKey(other,'indiv'),html:yhGameCardHTML(other,'indiv')};
})())`,ctx));
assert.strictEqual(gameImageCheck.solo,'individuel-course-fauteuil-couloir'); assert.strictEqual(gameImageCheck.group,'fauteuil-collectif-actif');
assert.strictEqual(gameImageCheck.missing,''); assert(gameImageCheck.html.includes('Pas encore d’image spécifique'));
// L'IA est demandée explicitement, ne touche pas la séance avant validation, et conserve son texte.
const aiCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const s=yhCreate5StepSession({nbJeunes:3,disciplines:['boccia','vortex']});
 const ix=s.plan5Etapes.findIndex(st=>st.disc==='boccia'), st=s.plan5Etapes[ix], before=st.points.length;
 const select=document.getElementById('yhAiStep'), input=document.getElementById('yhAiInput'), output=document.getElementById('yhAiOutput');
 select.value=String(ix); select.dataset.session=String(s.id);
 yhPrepareAiSession(String(s.id));
 let sent=null; window.YanisNative={requestSessionAi:(id,text)=>{sent={id,text}}};
 yhRequestAiSession(String(s.id));
 const unchanged=st.points.length===before;
 yhOnSessionAiResult('reponse-ancienne',{ok:true,text:'À ignorer'});
 const staleIgnored=output.value==='';
 yhOnSessionAiResult(sent.id,{ok:true,text:'Idée à vérifier'});
 const received=output.value;
 const unchangedAfterReply=st.points.length===before;
 output.value='Idée corrigée par Yanis'; yhAcceptAiSession(String(s.id));
 const persisted=JSON.parse(localStorage.getItem(STORAGE_KEY)).prepa.seances.find(x=>x.id===s.id).plan5Etapes[ix].points;
 delete window.YanisNative;
 return {sent:!!sent,containsDisc:sent.text.includes('Boccia'),unchanged,staleIgnored,received,unchangedAfterReply,
 added:st.points.at(-1),persisted:persisted.at(-1)};
})())`,ctx));
assert(aiCheck.sent && aiCheck.containsDisc && aiCheck.unchanged && aiCheck.staleIgnored && aiCheck.unchangedAfterReply);
assert.strictEqual(aiCheck.received,'Idée à vérifier');
assert(aiCheck.added.includes('Idée corrigée par Yanis') && aiCheck.persisted===aiCheck.added);
const tabataAi=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const s=yhCreateIndividualSession({discipline:'boccia',warm:10,tabata:15,atelier:20,relax:8,work:20,rest:30,format:'jeu'});
 const st=s.plan5Etapes[1], before=st.points.length, sel=document.getElementById('yhAiStep'), input=document.getElementById('yhAiInput'), output=document.getElementById('yhAiOutput');
 sel.value='1'; sel.dataset.session=String(s.id); yhPrepareAiSession(String(s.id));
 let sent=null; window.YanisNative={requestSessionAi:(id,text)=>sent={id,text}};
 yhRequestAiSession(String(s.id)); const unchanged=st.points.length===before;
 yhOnSessionAiResult(sent.id,{ok:true,text:'Jeu à relire'}); const beforeAccept=st.points.length===before;
 output.value='Jeu corrigé'; yhAcceptAiSession(String(s.id));
 const html=yhIllustrated5StepHTML(s);
 delete window.YanisNative;
 return {sent:sent.text,unchanged,beforeAccept,added:st.points.at(-1),img:st.svgKey,html};
})())`,ctx));
assert(tabataAi.sent.includes('fractionné') && tabataAi.sent.includes('Sous forme de jeu') && tabataAi.sent.includes('20 secondes') && tabataAi.sent.includes('30 secondes'));
assert(tabataAi.unchanged && tabataAi.beforeAccept && tabataAi.added.includes('Jeu corrigé'));
assert.strictEqual(tabataAi.img,'fractionne-collectif'); assert(tabataAi.html.includes('leur propre image'));
const imageCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const s=yhCreateIndividualSession({discipline:'boccia',warm:10,tabata:15,atelier:20,relax:8,work:20,rest:30,format:'individuel'});
 const st=s.plan5Etapes[2], sel=document.getElementById('yhAiStep'), image=document.getElementById('yhAiImage'), output=document.getElementById('yhAiOutput');
 sel.value='2'; sel.dataset.session=String(s.id); yhPrepareAiSession(String(s.id));
 const available=image.innerHTML.includes('individuel-boccia'), startsEmpty=image.value==='';
 image.value='individuel-boccia'; output.value='Lancer la balle vers le jack'; yhAcceptAiSession(String(s.id));
 const saved=JSON.parse(localStorage.getItem(STORAGE_KEY)).prepa.seances.find(x=>x.id===s.id).plan5Etapes[2];
 const html=yhIllustrated5StepHTML(s), index=saved.aiIllustrations[0].pointIndex;
 return {available,startsEmpty,attachment:saved.aiIllustrations[0],point:saved.points[index],html,indiv:html.includes('Jeu proposé') || html.includes('Évolution proposée')};
})())`,ctx));
assert(imageCheck.available && imageCheck.startsEmpty && imageCheck.indiv);
assert.strictEqual(imageCheck.attachment.key,'individuel-boccia'); assert(imageCheck.point.includes('Lancer la balle vers le jack'));
assert(imageCheck.html.includes('Illustration choisie pour la proposition') && imageCheck.html.includes('data:image/jpeg;base64,'));
assert.strictEqual(vm.runInContext(`YH_ILLUSTRATIONS['fractionne-individuel'].startsWith('data:image/jpeg') && YH_ILLUSTRATIONS['fractionne-collectif'].startsWith('data:image/jpeg')`,ctx),true);
// Exercices personnels, objectifs, recommandations, édition et bilan : aucun envoi IA automatique.
const personalCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const a=state.athletes[0]; a.objectifSaison='Améliorer la précision'; a.objectifsPrincipaux='Précision';
 const e=yhSavePersonalExercise({nom:'Cible courte',disc:'boccia',objectif:'Précision',materiel:'plots',consignes:'Viser le jack.\\nLancer doucement.',securite:'Zone dégagée.',individuel:'Un lancer.',collectif:'Chacun son tour.',dureeMin:8,mode:'les-deux',image:'individuel-boccia'});
 yhFavoriteExercise(e.id);
 const s=yhCreateIndividualSession({athleteId:a.id,discipline:'boccia',warm:10,tabata:15,atelier:20,relax:8,work:20,rest:30});
 const before=s.plan5Etapes[2].points.length, suggestions=yhSuggestedExercises(s), ix=suggestions.findIndex(x=>x.id===e.id);
 const noChange=s.plan5Etapes[2].points.length===before;
 yhAddSuggestedExercise(s.id,ix); const added=s.plan5Etapes[2];
 const attached=added.aiIllustrations[0], html=yhIllustrated5StepHTML(s);
 document.getElementById('ys_success').value='Réussite précise';document.getElementById('ys_difficulty').value='Fatigue';document.getElementById('ys_next').value='Changer de cible';yhSaveSessionBilan(s.id);
 const saved=JSON.parse(localStorage.getItem(STORAGE_KEY));
 const sel=document.getElementById('yhAiStep'), input=document.getElementById('yhAiInput');sel.value='2';yhPrepareAiSession(s.id);
 const withoutGoal=!input.value.includes('Améliorer la précision');yhAddGoalsToAi(s.id);
 const withGoal=input.value.includes('Améliorer la précision');
 const merged=yhMergeStates({athletes:[],settings:{},yhPersonalExercises:[]},{athletes:[],settings:{},yhPersonalExercises:saved.yhPersonalExercises,prepa:{seances:[s]}});
 const oldSession=JSON.parse(JSON.stringify(s)), updated=JSON.parse(JSON.stringify(s));oldSession.yhUpdatedAt='2020-01-01';updated.yhUpdatedAt='2030-01-01';updated.yhBilan.next='Nouvelle idée';
 const mergedSession=yhMergeUpdatedSessions([oldSession],[updated])[0];
 return {created:!!e,favorite:saved.yhPersonalExercises.find(x=>x.id===e.id).favori,ix,noChange,point:added.points[attached.pointIndex],image:attached.key,html,bilan:saved.prepa.seances.find(x=>x.id===s.id).yhBilan,withoutGoal,withGoal,merged:merged.yhPersonalExercises.some(x=>x.id===e.id),updated:mergedSession.yhBilan.next};
})())`,ctx));
assert(personalCheck.created && personalCheck.favorite && personalCheck.ix>=0 && personalCheck.noChange);
assert(personalCheck.point.includes('Cible courte') && personalCheck.image==='individuel-boccia');
assert(personalCheck.html.includes('Illustration choisie pour la proposition'));
assert.strictEqual(personalCheck.bilan.next,'Changer de cible'); assert(personalCheck.withoutGoal && personalCheck.withGoal && personalCheck.merged);
assert.strictEqual(personalCheck.updated,'Nouvelle idée');
const mergeLocalNew=JSON.parse(vm.runInContext(`JSON.stringify((()=>{const a={id:'merge-jeu-test',date:'2026-01-01',yhUpdatedAt:'2030-01-01',yhBilan:{next:'local'}}; const b={id:a.id,date:a.date,yhUpdatedAt:'2020-01-01',yhBilan:{next:'ancien'}};return yhMergeUpdatedSessions([a],[b])[0];})())`,ctx));
assert.strictEqual(mergeLocalNew.yhBilan.next,'local');
const groupExerciseCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const a=state.athletes[0], s=yhCreate5StepSession({nbJeunes:2,sportifIds:[a.id],disciplines:['boccia','vortex']});
 const idx=yhSuggestedExercises(s).findIndex(x=>x.nom==='Cible courte');
 const before=s.plan5Etapes.find(x=>x.disc==='boccia').points.length; yhAddSuggestedExercise(s.id,idx);
 const st=s.plan5Etapes.find(x=>x.disc==='boccia'); return {idx,added:st.points.length===before+1,point:st.points.at(-1),mode:s.mode,attached:(st.aiIllustrations||[]).some(a=>a.pointIndex===st.points.length-1)};
})())`,ctx));
assert(groupExerciseCheck.idx>=0 && groupExerciseCheck.added && groupExerciseCheck.point.includes('Chacun son tour.') && !groupExerciseCheck.attached);
const editCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const s=yhCreateIndividualSession({disciplines:['boccia','vortex'],warm:10,tabata:15,atelier:20,relax:8,work:20,rest:30});
 document.getElementById('ys_points_2').value='Viser.\\nLancer.'; document.getElementById('ys_mat_2').value='Balles';
 document.getElementById('ys_title_2').value='Précision'; document.getElementById('ys_duration_2').value='12';
 yhEditSessionStep(s.id,2); const edited={title:s.plan5Etapes[2].titre,points:s.plan5Etapes[2].points,duration:s.dureeCible};
 yhMoveSessionStep(s.id,2,1);
 return {edited,discs:s.plan5Etapes.filter(x=>x.disc).map(x=>x.disc),minutes:s.plan5Etapes.filter(x=>x.disc).map(x=>x.dureeMin),hasUpdated:!!s.yhUpdatedAt};
})())`,ctx));
assert.strictEqual(editCheck.edited.title,'Précision'); assert.deepStrictEqual(editCheck.edited.points,['Viser.','Lancer.']); assert.strictEqual(editCheck.edited.duration,65);
assert.deepStrictEqual(editCheck.discs,['vortex','boccia']); assert.deepStrictEqual(editCheck.minutes,[12,20]); assert(editCheck.hasUpdated);
// Pointage : distinction période, persistence, annulation et fusion sans écraser le plus récent.
const attendanceCheck=JSON.parse(vm.runInContext(`JSON.stringify((()=>{
 const a=state.athletes[0],id=String(a.id), date="2026-10-12";
 const ok=yhSetAttendance(date,"matin",id,"present") && yhSetAttendance(date,"apres-midi",id,"absent");
 const stored=JSON.parse(localStorage.getItem(STORAGE_KEY)).yhAttendance;
 const old={id:yhAttendanceKey(date,"matin",id),date,period:"matin",athleteId:id,status:"absent",updatedAt:"2020-01-01T00:00:00.000Z"};
 const merged=yhMergeStates(state,{athletes:[],yhAttendance:[old]});
 const morning=merged.yhAttendance.find(r=>r.period==="matin").status;
 yhSetAttendance(date,"matin",id,"unset");
 const current=state.yhAttendance.find(r=>r.period==="matin").status;
 return {ok, count:stored.length, morning,current,invalid:yhSetAttendance(date,"matin",id,"inventé")};
})())`,ctx));
assert(attendanceCheck.ok); assert.strictEqual(attendanceCheck.count,2); assert.strictEqual(attendanceCheck.morning,"present"); assert.strictEqual(attendanceCheck.current,"unset"); assert.strictEqual(attendanceCheck.invalid,false);

// 7. Test fusion non-destructive Téléphone <-> Ordinateur (backupPayload string JSON valide)
const mergeCheck = vm.runInContext(`
  const rawPayload = backupPayload();
  const parsedPayload = JSON.parse(rawPayload); // Vérifie que backupPayload() est bien une chaîne JSON valide
  const phoneCopy = JSON.parse(JSON.stringify(state));
  const pcCopy = JSON.parse(JSON.stringify(state));
  phoneCopy.athletes[0].performances.vortex.push({ id: "perf_phone_only", date: "2026-11-05", valeur: 17.5, details: {} });
  pcCopy.prepa.seances.push({ id: "seance_pc_only", titre: "Séance préparée sur PC", date: "2026-11-05" });
  const merged = yhMergeStates(pcCopy, phoneCopy);
  ({
    payloadValid: Array.isArray(parsedPayload.athletes),
    hasPhonePerf: merged.athletes[0].performances.vortex.some(p=>p.id==="perf_phone_only"),
    hasPcSeance: merged.prepa.seances.some(s=>s.id==="seance_pc_only")
  });
`, ctx);
assert.strictEqual(mergeCheck.payloadValid, true);
assert.strictEqual(mergeCheck.hasPhonePerf, true, "Fusion doit conserver les performances saisies sur téléphone");
assert.strictEqual(mergeCheck.hasPcSeance, true, "Fusion doit conserver les séances préparées sur PC");
assert.strictEqual(typeof ctx.window.yhOnVoiceDictation, "function", "Hook de dictée vocale 1-clic requis");
assert.strictEqual(typeof ctx.yhStartVoiceDictation, "function", "Bouton de dictée vocale 1-clic requis");
assert.strictEqual(typeof ctx.enterApp, "function", "Bouton Entrer sur la page photo de bienvenue requis");
assert.strictEqual(els["welcomeScreen"].hidden, false, "La page photo de bienvenue NE DOIT PAS disparaître toute seule au démarrage !");
vm.runInContext(`enterApp();`, ctx);
assert.strictEqual(els["welcomeScreen"].hidden, true, "enterApp() doit masquer welcomeScreen uniquement au clic sur Entrer");
assert.strictEqual(store["ss_yh_welcome_ok"], "1", "enterApp() doit valider l'entrée depuis la page de bienvenue");

console.log("ALL_HANDISPORT_JS_TESTS_PASSED", JSON.stringify({ dcScores, f50Best, s5Check, mergeCheck }));
"""
    with tempfile.NamedTemporaryFile("w", suffix=".js", delete=False, encoding="utf-8") as f_js, \
         tempfile.NamedTemporaryFile("w", suffix=".js", delete=False, encoding="utf-8") as f_test:
        f_js.write(app_js)
        js_path = f_js.name
        f_test.write(node_harness)
        test_path = f_test.name

    r = subprocess.run(["node", test_path, js_path], capture_output=True, text=True)
    if r.returncode != 0:
        print("STDERR:", r.stderr)
        raise SystemExit(r.returncode)
    print(r.stdout.strip())

    # Test standalone PC packaging
    with tempfile.TemporaryDirectory() as td:
        pc_out = Path(td) / "yanis-handisport.html"
        r2 = subprocess.run(["python3", str(ROOT / "tools/build_handisport_app.py"), "--pack-pc", str(pc_out)], capture_output=True, text=True)
        assert r2.returncode == 0, r2.stderr
        pc_txt = pc_out.read_text(encoding="utf-8")
        assert '<script src="chart.umd.js">' not in pc_txt
        assert 'id="welcomeScreen"' in pc_txt and 'class="welcome-bg-img" alt="" src="data:image/' in pc_txt
        assert 'id="welcomeEnterBtn"' in pc_txt and '>Entrer</button>' in pc_txt
        assert 'id="lockPin"' not in pc_txt and 'id="lockUser"' not in pc_txt
        assert pc_out.stat().st_size > 1_100_000
        print(f"PC_STANDALONE_OK ({pc_out.stat().st_size:,} bytes)")


if __name__ == "__main__":
    main()
