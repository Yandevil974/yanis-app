#!/usr/bin/env python3
"""
Builds the enhanced offline Yanis Handisport HTML app from the base file:
- Removes PIN gate (#welcomeScreen + PIN/logout buttons + security panel)
- Removes Cloudflare beacon & switches Chart.js 4.4.1 to local offline bundle
- Injects Z Fold 5 responsive CSS, 18 pedagogical SVG exercise illustrations,
  5-step Group Session generator (with snack break + PC A4 export/Wi-Fi link),
  Saisie YANIS & Terrain view (written/dictated parser, Plateau, 1-click Undo),
  Field Stopwatch on timed disciplines, Android native bridge, PC auto-reread
  of linked JSON backup, and non-destructive Phone <-> PC merge.
"""
import base64
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = Path("/tmp/arena-coding-uploads/yanis-handisport.html")
OUT_ASSET = ROOT / "handisport/src/main/assets/yanis-handisport.html"

def must_replace(text: str, old: str, new: str, label: str) -> str:
    if old not in text:
        raise RuntimeError(f"Anchor not found for [{label}]")
    return text.replace(old, new, 1)

def pack_pc_standalone(out_path: Path):
    asset_html = OUT_ASSET.read_text(encoding="utf-8")
    chart_js = (ROOT / "handisport/src/main/assets/chart.umd.js").read_text(encoding="utf-8")
    safe_chart = chart_js.replace("</script", "<\\/script")
    pc_html = must_replace(
        asset_html,
        '<script src="chart.umd.js"></script>',
        f"<script>\n{safe_chart}\n</script>",
        "Inline Chart.js for standalone PC HTML",
    )
    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text(pc_html, encoding="utf-8")
    print(f"Packed standalone PC HTML {out_path} ({out_path.stat().st_size:,} bytes)")

def main():
    if "--pack-pc" in sys.argv:
        idx = sys.argv.index("--pack-pc")
        pack_pc_standalone(Path(sys.argv[idx + 1]))
        return
    if not SRC.exists():
        raise FileNotFoundError(f"Missing {SRC}")
    html = SRC.read_text(encoding="utf-8")
    # L'identifiant historique est conservé pour retrouver toutes les performances
    # existantes. Seuls le nom affiché et les nouveaux exercices changent.
    html = must_replace(html, 'courseMarchee50: { name:"Course marchée — 50 m", icon:"🚶"',
                        'courseMarchee50: { name:"Course — 50 m", icon:"🏃"', 'Nom course 50 m')
    html = must_replace(html, 'courseMarchee50:"Course marchée 50 m chronométrée"',
                        'courseMarchee50:"Course 50 m chronométrée"', 'Performance course 50 m')
    start = html.index(' courseMarchee50:[\n')
    end = html.index('\n course100:[', start)
    old_block = html[start:end]
    new_block = old_block
    for before, after in [
        ('Course marchée 50 m chronométrée', 'Course 50 m chronométrée'),
        ('Vitesse / technique de marche', 'Vitesse / technique de course'),
        ('Marche sportive chronométrée en respectant la technique.', 'Course chronométrée en contrôlant sa trajectoire.'),
        ('Technique de marche (lente)', 'Technique de course'),
        ('Marche lente, correction des appuis et de la posture.', 'Course à allure modérée, attention aux appuis et à la posture.'),
        ('Marche à rythme variable', 'Course à rythme variable'),
    ]:
        if before not in new_block:
            raise RuntimeError(f'Exercice course 50 m introuvable : {before}')
        new_block = new_block.replace(before, after)
    html = html[:start] + new_block + html[end:]
    css_add = (ROOT / "tools/handisport_enhancements.css").read_text(encoding="utf-8")
    js_svg = (ROOT / "tools/handisport_svg_and_5step.js").read_text(encoding="utf-8")
    js_yanis = (ROOT / "tools/handisport_yanis_and_sync.js").read_text(encoding="utf-8")
    js_yanis += "\n" + (ROOT / "tools/handisport_exercises.js").read_text(encoding="utf-8")
    js_yanis += "\n" + (ROOT / "tools/handisport_games_extra.js").read_text(encoding="utf-8")
    js_yanis += "\n" + (ROOT / "tools/handisport_games_plus.js").read_text(encoding="utf-8")
    js_yanis += "\n" + (ROOT / "tools/handisport_games.js").read_text(encoding="utf-8")
    # Inclure les illustrations directement dans le HTML : consultation, impression
    # et fiche exportée restent autonomes sans réseau ni chemin de fichiers externe.
    illustration_dir = ROOT / "tools/illustrations"
    sources = json.loads((illustration_dir / "sources.json").read_text(encoding="utf-8"))
    illustrations = {}
    for key in sources:
        data = (illustration_dir / f"{key}.jpg").read_bytes()
        if not data.startswith(b"\xff\xd8\xff"):
            raise ValueError(f"Illustration JPEG invalide : {key}")
        illustrations[key] = "data:image/jpeg;base64," + base64.b64encode(data).decode("ascii")
    js_svg = "const YH_ILLUSTRATIONS = " + json.dumps(illustrations, ensure_ascii=True) + ";\n" + js_svg

    # 1. Local offline Chart.js
    html = must_replace(
        html,
        '<script src="https://cdn.jsdelivr.net/npm/chart.js@4.4.1/dist/chart.umd.min.js"></script>',
        '<script src="chart.umd.js"></script>',
        "Chart.js offline script",
    )

    # 2. Inject enhancements CSS right before </style>
    html = must_replace(html, "</style>", "\n" + css_add + "\n</style>", "CSS injection")

    # 3. Keep #welcomeScreen with its original photo, remove PIN inputs, and replace with simple "Entrer" button + add PC sync banner
    html = must_replace(
        html,
        '<div id="welcomeScreen" class="gate-screen welcome-screen" hidden>',
        '<div id="welcomeScreen" class="gate-screen welcome-screen no-print">',
        "welcomeScreen visible by default without flash",
    )
    pin_form_old = """      <form class="welcome-login" onsubmit="event.preventDefault();doLogin();">
        <input id="lockUser" autocomplete="username" autocapitalize="off" spellcheck="false" placeholder="Identifiant" value="Yanis" required>
        <input id="lockPin" type="password" inputmode="numeric" pattern="[0-9]*" maxlength="6" autocomplete="current-password" placeholder="PIN" required>
        <button type="submit" class="enter">Connexion →</button>
      </form>
      <p class="lock-err" id="lockErr" aria-live="polite"></p>"""
    pin_form_new = """      <div class="welcome-login" style="margin:6px 0 10px">
        <button type="button" class="enter" id="welcomeEnterBtn" onclick="enterApp()">Entrer</button>
      </div>"""
    html = must_replace(html, pin_form_old, pin_form_new, "Replace PIN inputs with Entrer button")

    sync_banner = """<!-- Bannière Synchro Fichier Lié PC -->
<div id="yhSyncBanner" class="yh-sync-banner no-print">
  <span>🔄 Un fichier de sauvegarde lié (<b>yanis-handisport-sauvegarde.json</b>) est configuré : cliquez pour lire et fusionner les nouveautés du téléphone.</span>
  <button class="btn" onclick="yhAutoReadLinkedFile(true)">🔄 Synchroniser maintenant</button>
</div>
"""
    html = must_replace(
        html,
        '<a class="skip-link" href="#main">',
        sync_banner + '<a class="skip-link" href="#main">',
        "Insert PC sync banner after welcomeScreen",
    )

    # 4. Topbar quick button for Saisie YANIS
    html = must_replace(
        html,
        '<button class="topbtn" onclick="toggleTheme()" title="Basculer clair / sombre">🌓</button>',
        '<button class="topbtn yh-yanis-top" onclick="showView(\'yanis\')" title="Saisie YANIS &amp; Terrain">🎙️ Saisie YANIS</button>\n  <button class="topbtn" onclick="toggleTheme()" title="Basculer clair / sombre">🌓</button>',
        "Topbar Saisie YANIS button",
    )

    # 5. Sidebar: add Saisie YANIS & Terrain + remove PIN & Logout buttons
    html = must_replace(
        html,
        '<button class="nav-btn active" data-view="home"><span class="ic">🏠</span> Tableau de bord</button>',
        '<button class="nav-btn active" data-view="home"><span class="ic">🏠</span> Tableau de bord</button>\n    <button class="nav-btn" data-view="yanis"><span class="ic">🎙️</span> Saisie YANIS &amp; Terrain</button>',
        "Sidebar Saisie YANIS nav",
    )
    html = must_replace(
        html,
        '    <button class="nav-btn" type="button" onclick="showPinPanel()"><span class="ic">🔑</span> Changer le PIN</button>\n    <button class="nav-btn" type="button" onclick="logoutAdmin()"><span class="ic">🚪</span> Déconnexion</button>',
        "",
        "Sidebar PIN/logout removal",
    )

    # 6. Home hero buttons: replace PIN & Déconnexion with Saisie YANIS & Séance 5 étapes illustrée
    html = must_replace(
        html,
        '          <button class="btn" style="background:rgba(255,255,255,.2)" onclick="showPinPanel()">🔑 PIN</button>\n          <button class="btn" style="background:rgba(255,255,255,.2)" onclick="logoutAdmin()">🚪 DÉCONNEXION</button>',
        '          <button class="btn" style="background:#1f8a4c;color:#fff" onclick="showView(\'yanis\')">🎙️ SAISIE YANIS &amp; TERRAIN</button>\n          <button class="btn" style="background:rgba(255,255,255,.22)" onclick="yhYanisSubTab=\'seance5\';showView(\'yanis\')">🌟 SÉANCE 5 ÉTAPES + IMAGES</button>',
        "Home hero PIN removal + YANIS buttons",
    )

    # 7. Inject <section class="view" id="view-yanis"> right before Sportifs view
    view_yanis_html = """    <!-- ============ SAISIE YANIS (ORALE / ÉCRITE), PLATEAU & SÉANCE 5 ÉTAPES ============ -->
    <section class="view" id="view-yanis">
      <div class="card" style="background:linear-gradient(120deg,#1f4e79,#1f8a4c);color:#fff;border:0">
        <h1 style="color:#fff;margin:0">🎙️ SAISIE YANIS &amp; OUTILS TERRAIN</h1>
        <p style="margin:4px 0 0;opacity:.93;font-size:14px">Saisie écrite ou vocale multi-lignes avec vérification avant enregistrement, mode Plateau groupe, Séance 5 étapes illustrée (avec pause goûter + lien ordi) et journal d'annulation 1-clic.</p>
      </div>
      <div class="subnav" id="yanisSubnav"></div>
      <div id="yanisViewBody"></div>
    </section>

"""
    html = must_replace(html, "    <!-- ============ SPORTIFS ============ -->", view_yanis_html + "    <!-- ============ SPORTIFS ============ -->", "Inject view-yanis")

    # 8. Settings view: add Phone <-> PC Sync card + remove PIN security section
    sync_settings_card = """        <div class="card" style="background:var(--primary-soft);border-color:var(--primary-2);margin-bottom:14px">
          <h3>🔄 Synchronisation Téléphone (Z Fold 5) ↔ Ordinateur</h3>
          <p class="muted" style="margin:0 0 8px">Fusion intelligente sans perte : combine les résultats enregistrés sur le téléphone (ou dictés à YANIS) et les séances préparées sur l'ordinateur, sans jamais écraser l'autre.</p>
          <div id="yhNativeSyncControls" class="btn-row">
            <button class="btn" onclick="yhShowOrdiWifiLink('latest')">💻 Mode Ordi &amp; Lien Wi-Fi (:8788)</button>
            <button class="btn secondary" onclick="if(window.YanisNative&&window.YanisNative.pickJsonFile){window.YanisNative.pickJsonFile('merge');}else{document.getElementById('importFileMerge').click();}">📥 Importer &amp; Fusionner un JSON</button>
            <input type="file" id="importFileMerge" accept=".json" style="display:none" onchange="yhImportMergeFile(event)">
            <button class="btn secondary" onclick="yhAutoReadLinkedFile(true)">🔄 Relire le fichier lié (PC)</button>
          </div>
          <div class="form-row mt" id="yhPcWifiBox">
            <div><label>📡 Adresse Wi-Fi du téléphone (affichée dans Yanis Handisport sur le Z Fold 5)</label>
              <input id="yhPhoneIpInput" placeholder="ex : 192.168.1.25:8788"></div>
            <div style="display:flex;align-items:flex-end"><button class="btn success" onclick="yhSyncWithPhoneWifi()">📡 Synchroniser PC ↔ Téléphone</button></div>
          </div>
        </div>
"""
    html = must_replace(
        html,
        '        <div class="card" style="margin-bottom:14px">\n          <h3>📁 Sauvegarde automatique (sans y penser)</h3>',
        sync_settings_card + '        <div class="card" style="margin-bottom:14px">\n          <h3>📁 Sauvegarde automatique (sans y penser)</h3>',
        "Settings Sync card",
    )

    sec_re = re.compile(
        r'<hr class="hr">\s*<h3>🔐 Sécurité du compte</h3>.*?logoutAdmin\(\)">🚪 Se déconnecter</button></div>',
        re.DOTALL,
    )
    assert sec_re.search(html), "Security PIN section in settings not found"
    html = sec_re.sub("", html, count=1)

    # 9. Print view: add 5-step illustrated format as option #1 + PC Wi-Fi & HTML A4 buttons
    html = must_replace(
        html,
        '<option value="fiche">📝 Fiche séance complète</option>',
        '<option value="illustree5">🌟 Séance Groupe illustrée (5 étapes + Goûter + Images)</option>\n            <option value="fiche">📝 Fiche séance complète</option>',
        "Print format illustree5",
    )
    html = must_replace(
        html,
        '<button class="btn small secondary" onclick="impPrint()">🖨️ Imprimer / PDF</button></div>',
        '<button class="btn small secondary" onclick="impPrint()">🖨️ Imprimer / PDF</button>\n          <button class="btn small secondary" onclick="yhShowOrdiWifiLink(document.getElementById(\'impSeance\').value)">💻 Lien Ordi</button>\n          <button class="btn small secondary" onclick="yhExportSeanceOrdi(document.getElementById(\'impSeance\').value)">📤 Fichier A4 Ordi</button></div>',
        "Print Ordi buttons",
    )

    # 10. Prépa séances list: add direct button for illustrated 5-step print & Ordi export
    html = must_replace(
        html,
        '<button class="btn small secondary" onclick="openImpression(\'${s.id}\')">🖨️ Imprimer la séance</button>',
        '<button class="btn small secondary" onclick="openImpression(\'${s.id}\',\'illustree5\')">🌟 Fiche 5 étapes + Images</button><button class="btn small secondary" onclick="openImpression(\'${s.id}\',\'fiche\')">🖨️ Imprimer classique</button><button class="btn small secondary" onclick="yhShowOrdiWifiLink(\'${s.id}\')">💻 Sur Ordi</button>',
        "Prepa seance buttons",
    )
    # Also add quick shortcut button inside renderPrepaCreer
    html = must_replace(
        html,
        '<div class="form-actions"><button class="btn" onclick="genSeance()">⚙️ GÉNÉRER LA FICHE D\'ENTRAÎNEMENT</button></div>',
        '<div class="form-actions"><button class="btn" onclick="genSeance()">⚙️ GÉNÉRER LA FICHE D\'ENTRAÎNEMENT</button><button type="button" class="btn success" onclick="yhYanisSubTab=\'seance5\';showView(\'yanis\')">🌟 GÉNÉRATEUR GROUPE 5 ÉTAPES + GOÛTER + IMAGES</button></div>',
        "Prepa shortcut to 5-step generator",
    )

    # 11. Hook saveState() for Android Native file + Live Wi-Fi Web push
    html = must_replace(
        html,
        """const _saveStateCore=saveState;
saveState=function(){
  _saveStateCore();
  try{ scheduleDiskBackup(); }catch(e){}
};""",
        """const _saveStateCore=saveState;
saveState=function(){
  _saveStateCore();
  try{
    if(window.YanisNative && window.YanisNative.saveStateJson){
      window.YanisNative.saveStateJson(backupPayload());
    } else if(typeof YH_IS_WIFI_WEB!=="undefined" && YH_IS_WIFI_WEB){
      clearTimeout(yhWifiPushTimer);
      yhWifiPushTimer=setTimeout(()=>{
        fetch("/api/merge",{method:"POST",headers:{"Content-Type":"application/json"},body:backupPayload()}).catch(()=>{});
      }, 250);
    } else {
      scheduleDiskBackup();
    }
  }catch(e){}
};""",
        "saveState native/wifi hook",
    )

    # 12. Hook showView("yanis")
    html = must_replace(
        html,
        '  if(v==="impression") renderImpression();',
        '  if(v==="impression") renderImpression();\n  if(v==="yanis") renderYanisView();',
        "showView yanis",
    )

    # 13. Inject Field Stopwatch + Z Fold 5 responsive grid class into renderPerfZone
    html = must_replace(
        html,
        """        <fieldset style="margin-top:10px"><legend>📊 Essais (${conf.primary} en ${conf.unit}) — date / lieu / type remplis une seule fois</legend>
          <p class="muted" style="font-size:12.5px;margin:0 0 8px">Saisissez jusqu'à 5 essais. La <b>meilleure valeur</b> (${conf.dir==='down'?'le plus petit temps':'la plus grande valeur'}) alimente les graphiques.</p>
          <div class="form-row" style="grid-template-columns:repeat(5,1fr)">""",
        """        <fieldset style="margin-top:10px"><legend>📊 Essais (${conf.primary} en ${conf.unit}) — date / lieu / type remplis une seule fois</legend>
          ${conf.dir==='down'?`<div id="yhChronoBar" class="yh-chrono-bar no-print">
            <div><span class="muted" style="font-size:12px;display:block">⏱️ Chronomètre direct terrain</span><span id="yhChronoDigits" class="yh-chrono-digits">0.00 s</span></div>
            <div class="btn-row"><button type="button" id="yhChronoBtn" class="btn small success" onclick="yhFieldChronoToggle()">▶ DÉPART CHRONO</button><button type="button" class="btn small secondary" onclick="yhFieldChronoReset()">↺ Reset</button></div>
          </div>`:""}
          <p class="muted" style="font-size:12.5px;margin:0 0 8px">${disc==='sarbacane'?'Saisissez les points de chaque tir ou série : leur total est le résultat final. Une seule valeur représente un total déjà calculé.':'Ajoutez autant d’essais que nécessaire. La meilleure valeur alimente les graphiques.'}</p>
          <div id="yhEssaisInputs" class="form-row essais-grid-5" style="grid-template-columns:repeat(5,1fr)">""",
        "Field stopwatch + responsive trial grid",
    )

    html = must_replace(html,
        """            ${[1,2,3,4,5].map(i=>`<div><label>Essai ${i}</label><input type="text" inputmode="decimal" id="p_e${i}" placeholder="—"></div>`).join("")}
          </div>
        </fieldset>""",
        """            ${[1,2,3,4,5].map(i=>`<div><label>${disc==='sarbacane'?'Tir / série':'Essai'} ${i}</label><input type="text" inputmode="decimal" id="p_e${i}" placeholder="—"></div>`).join("")}
          </div>
          <button type="button" class="btn secondary" onclick="yhAddPerformanceTrial('${disc}')">➕ Ajouter un essai</button>
        </fieldset>""", "Add trials to performance form")
    html = must_replace(html,
        """  return [1,2,3,4,5].map(i=>({n:i, v:parseNum(document.getElementById("p_e"+i)&&document.getElementById("p_e"+i).value)}))
    .filter(e=>e.v!=null);""",
        """  return Array.from(document.querySelectorAll('#yhEssaisInputs input')).map((el,i)=>({n:i+1,v:parseNum(el.value)})).filter(e=>e.v!=null);""", "Read all trials")
    html = must_replace(html, '  const val=bestEssaiValue(essais, dir);',
        '  const val=disc==="sarbacane" && essais.length ? essais.reduce((sum,e)=>sum+e.v,0) : bestEssaiValue(essais, dir);', "Sarbacane total")
    html = must_replace(html, '  if(val===null){ toast("Saisissez au moins un essai.","warning"); return; }',
        '  if(val===null){ toast("Saisissez au moins un essai.","warning"); return; }\n  if(disc==="sarbacane" && essais.some(e=>e.v<0)){ toast("Les points ne peuvent pas être négatifs.","warning"); return; }', "Validate sarbacane")
    html = must_replace(html, '  const detailInputs = conf.details.map(d=>{',
        '  const detailInputs = conf.details.filter(d=>disc!=="sarbacane" || d.k!=="meilleurScore").map(d=>{', "Hide best shot field")
    html = must_replace(html, '  if(details.meilleurLancer==null || details.meilleurLancer==="") details.meilleurLancer=val;',
        '  if(disc!=="sarbacane" && (details.meilleurLancer==null || details.meilleurLancer==="")) details.meilleurLancer=val;', "No best throw for sarbacane")
    html = must_replace(html, '  if(details.meilleurScore==null || details.meilleurScore==="") details.meilleurScore=val;',
        '  if(disc!=="sarbacane" && (details.meilleurScore==null || details.meilleurScore==="")) details.meilleurScore=val;\n  if(disc==="sarbacane") details.score=val;', "Store sarbacane total")
    html = must_replace(html, '" essai"+(n>1?"s":"")+" · meilleur "+fmtNum(val)+" "+unitOf(disc)',
        '" essai"+(n>1?"s":"")+(disc==="sarbacane"?" · total ":" · meilleur ")+fmtNum(val)+" "+unitOf(disc)', "Sarbacane confirmation wording")

    # 14. Upgrade download() & importJSON() for Android WebView + non-destructive merge option
    html = must_replace(
        html,
        """function download(filename, content, mime){
  const blob=new Blob([content],{type:mime}); const url=URL.createObjectURL(blob);
  const a=document.createElement("a"); a.href=url; a.download=filename; document.body.appendChild(a); a.click(); a.remove(); URL.revokeObjectURL(url);
}""",
        """function download(filename, content, mime){
  if(window.YanisNative){
    const isSilentAuto = /^yanis-handisport-auto-/.test(filename);
    try{ if(window.YanisNative.saveToDownloads) window.YanisNative.saveToDownloads(filename, content, mime||"application/octet-stream"); }catch(e){}
    if(!isSilentAuto && window.YanisNative.shareFile){
      try{ window.YanisNative.shareFile(filename, content, mime||"application/octet-stream"); }catch(e){}
    }
    return;
  }
  const blob=new Blob([content],{type:mime}); const url=URL.createObjectURL(blob);
  const a=document.createElement("a"); a.href=url; a.download=filename; document.body.appendChild(a); a.click(); a.remove(); URL.revokeObjectURL(url);
}""",
        "Android-aware download()",
    )

    html = must_replace(
        html,
        """function importJSON(e){
  const file=e.target.files[0]; if(!file) return;
  const r=new FileReader();
  r.onload=()=>{ try{ const data=JSON.parse(r.result); if(!data.athletes) throw new Error("Format invalide"); state=data; state.prepa=prepaNorm(state.prepa); saveState(); toast("Données importées ✔","success"); showView("sportifs"); }catch(err){ toast("Import impossible : "+err.message,"danger"); } };
  r.readAsText(file);
  e.target.value="";
}""",
        """function yhImportMergeFile(e){
  const file=e.target.files[0]; if(!file) return;
  const r=new FileReader();
  r.onload=()=>{ try{ const data=JSON.parse(r.result); if(!data.athletes) throw new Error("Format invalide"); state=yhMergeStates(state, data); state.prepa=prepaNorm(state.prepa); saveState(); toast("Données fusionnées sans aucune perte ✔","success"); showView("sportifs"); }catch(err){ toast("Fusion impossible : "+err.message,"danger"); } };
  r.readAsText(file);
  e.target.value="";
}
function importJSON(e){
  if(window.YanisNative && window.YanisNative.pickJsonFile && (!e || !e.target || !e.target.files || !e.target.files.length)){
    window.YanisNative.pickJsonFile("merge"); return;
  }
  const file=e.target.files[0]; if(!file) return;
  const r=new FileReader();
  r.onload=()=>{ try{
    const data=JSON.parse(r.result); if(!data.athletes) throw new Error("Format invalide");
    const doMerge = confirm("Voulez-vous FUSIONNER ce fichier avec vos données actuelles sans rien écraser ?\\n\\n• OK = Fusion intelligente (recommandé : garde téléphone + ordinateur)\\n• Annuler = Remplacer entièrement par ce fichier");
    state = doMerge ? yhMergeStates(state, data) : data;
    state.prepa=prepaNorm(state.prepa); saveState();
    toast(doMerge ? "Données fusionnées avec succès ✔" : "Données importées ✔","success");
    showView("sportifs");
  }catch(err){ toast("Import impossible : "+err.message,"danger"); } };
  r.readAsText(file);
  e.target.value="";
}""",
        "Smart merge importJSON",
    )

    # Jeux de programmation : conserver les séances existantes, enrichir seulement les nouvelles.
    html = must_replace(html,
        '      s.progId=prog.id; s.semaine=w+1; s.type="prog";\n      prepa().seances.push(s);',
        '      s.progId=prog.id; s.semaine=w+1; s.type="prog";\n      yhAssignPlannedGame(s,w,prog);\n      prepa().seances.push(s);', 'Jeux progressifs programmation')
    html = must_replace(html,
        '    <h4>2. CORPS DE SÉANCE</h4>\n    ${s.corps.map((e,i)=>exoRowHTML(e,i,s)).join("")}',
        '    ${yhProgramGameEditor(s)}\n    <h4>2. CORPS DE SÉANCE</h4>\n    ${s.corps.map((e,i)=>exoRowHTML(e,i,s)).join("")}', 'Jeu de programmation dans le détail')
    html = must_replace(html,
        '  <h2>2. CORPS DE SÉANCE</h2>\n  <table class="p-table"><thead><tr><th>Exercice</th><th>Objectif</th>',
        '  ${yhRenderProgramGame(s)}\n  <h2>2. CORPS DE SÉANCE</h2>\n  <table class="p-table"><thead><tr><th>Exercice</th><th>Objectif</th>', 'Jeu de programmation à imprimer')
    html = must_replace(html,
        '  <h2>Sportifs et niveaux</h2>\n  <table class="p-table">',
        '  ${yhRenderProgramGame(s)}\n  <h2>Sportifs et niveaux</h2>\n  <table class="p-table">', 'Jeu à imprimer en collectif')
    html = must_replace(html,
        'if(ss) label+=`<span class="tag2">${escapeHtml(ss.objectifs.map(objLabel).join(", "))}</span>`;',
        'if(ss) label+=`<span class="tag2">${escapeHtml(ss.objectifs.map(objLabel).join(", "))}</span>${ss.yhPlannedGame?`<span class="tag2">🎲 ${escapeHtml(ss.yhPlannedGame.nom)} · étape ${ss.yhPlannedGame.stage+1}/3</span>`:""}`;', 'Calendrier de progression des jeux')
    html = must_replace(html,
        '${escapeHtml(jours)}${ss[0]?("<br>"+escapeHtml(ss[0].objectifs.map(objLabel).join(", "))):""}</td></tr>`;',
        '${escapeHtml(jours)}${ss[0]?("<br>"+escapeHtml(ss[0].objectifs.map(objLabel).join(", "))):""}${ss[0]&&ss[0].yhPlannedGame?("<br>🎲 "+escapeHtml(ss[0].yhPlannedGame.nom)+" · étape "+(ss[0].yhPlannedGame.stage+1)+"/3"):""}</td></tr>`;', 'Impression calendrier des jeux')

    # 15. Hook circuit chrono wake-lock + vibration on Android
    html = must_replace(
        html,
        "function chronoStart(){",
        "function chronoStart(){ try{yhSetWake(true);yhVibrate(50);}catch(e){}",
        "chronoStart wake",
    )
    html = must_replace(
        html,
        "function chronoPause(){ clearInterval(chrono.timer); chrono.timer=null; chrono.running=false;",
        "function chronoPause(){ try{yhSetWake(false);}catch(e){} clearInterval(chrono.timer); chrono.timer=null; chrono.running=false;",
        "chronoPause wake",
    )
    html = must_replace(
        html,
        "function chronoStop(){ if(chrono.timer) clearInterval(chrono.timer); chrono.timer=null; chrono.running=false;",
        "function chronoStop(){ try{yhSetWake(false);yhVibrate(80);}catch(e){} if(chrono.timer) clearInterval(chrono.timer); chrono.timer=null; chrono.running=false;",
        "chronoStop wake",
    )

    # 16. Hook impDocHTML + fix openImpression selection order
    html = must_replace(
        html,
        """function impDocHTML(v, fmt){
  if(fmt==="vierge") return feuilleViergeHTML();
  const s=getSeance(v); const g=getProg(v);
  if(fmt==="prog"||(!s&&g)) return progPrintHTML(v);
  if(!s) return "";
  if(fmt==="circuit") return circuitPrintHTML(s);""",
        """function impDocHTML(v, fmt){
  if(fmt==="vierge") return feuilleViergeHTML();
  const s=getSeance(v); const g=getProg(v);
  if(fmt==="prog"||(!s&&g)) return progPrintHTML(v);
  if(!s) return "";
  if(fmt==="illustree5") return yhIllustrated5StepHTML(s);
  if(fmt==="circuit") return circuitPrintHTML(s);""",
        "impDocHTML illustree5",
    )

    html = must_replace(
        html,
        """function openImpression(v, fmt){
  showView("impression");
  const sel=document.getElementById("impSeance"); if(sel){ sel.value=v; }
  const f=document.getElementById("impFormat"); if(f&&fmt) f.value=fmt;
  renderImpression();
}""",
        """function openImpression(v, fmt){
  showView("impression");
  const f=document.getElementById("impFormat"); if(f&&fmt) f.value=fmt;
  renderImpression();
  const sel=document.getElementById("impSeance");
  if(sel && v){ sel.value=v; }
  impPreview();
}""",
        "Fix openImpression selection",
    )

    # 17. Replace PIN bootApp() with direct unlock + inject our JS modules + remove Cloudflare tracker
    boot_old = """async function bootApp(){
  await ensureAuthDefaults();
  const hint=document.getElementById("authUserHint");
  const a=getAuth();
  if(hint && a) hint.textContent="Connecté en tant que « "+a.user+" ».";
  if(!isSessionOk()){ showWelcome(); return; }
  hideGates();
}"""
    boot_new = (
        js_svg
        + "\n\n"
        + js_yanis
        + """
window.addEventListener("keydown", function(ev){
  if(ev && ev.key === "Enter"){
    const w = document.getElementById("welcomeScreen");
    if(w && !w.hidden){
      ev.preventDefault();
      enterApp();
    }
  }
});

async function bootApp(){
  const w = document.getElementById("welcomeScreen");
  if(w){
    w.hidden = !!window.__YH_PRINT_SEANCE_ID__;
  }
  const ipInp = document.getElementById("yhPhoneIpInput");
  if(ipInp) ipInp.value = localStorage.getItem(YH_WIFI_HOST_KEY) || "";
  if(window.YanisNative){
    const pcBox = document.getElementById("yhPcWifiBox");
    if(pcBox) pcBox.style.display = "none";
  }
  await yhInitSyncAndNative();
}"""
    )
    html = must_replace(html, boot_old, boot_new, "Direct boot without PIN + JS modules")

    # Remove Cloudflare insights script
    cf_re = re.compile(r'<script[^>]+static\.cloudflareinsights\.com[^>]*></script>\s*', re.DOTALL)
    html = cf_re.sub("", html)

    OUT_ASSET.parent.mkdir(parents=True, exist_ok=True)
    OUT_ASSET.write_text(html, encoding="utf-8")
    print(f"Built {OUT_ASSET} ({OUT_ASSET.stat().st_size:,} bytes)")

    # Optional standalone single-file PC HTML with Chart.js 4.4.1 embedded inline (100% offline on PC)
    if "--pc-out" in sys.argv:
        idx = sys.argv.index("--pc-out")
        pc_out = Path(sys.argv[idx + 1])
        chart_js = (ROOT / "handisport/src/main/assets/chart.umd.js").read_text(encoding="utf-8")
        safe_chart = chart_js.replace("</script", "<\\/script")
        pc_html = html.replace(
            '<script src="chart.umd.js"></script>',
            f"<script>\n{safe_chart}\n</script>",
            1,
        )
        pc_out.parent.mkdir(parents=True, exist_ok=True)
        pc_out.write_text(pc_html, encoding="utf-8")
        print(f"Built standalone PC HTML {pc_out} ({pc_out.stat().st_size:,} bytes)")

if __name__ == "__main__":
    main()
