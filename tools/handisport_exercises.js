/* Exercices personnels et préparation : pas d'envoi externe sans geste de l'éducateur. */
let yhExerciseEditId='';
function yhPersonalExercises(){ if(!Array.isArray(state.yhPersonalExercises)) state.yhPersonalExercises=[]; return state.yhPersonalExercises; }
function yhTouchSession(s){ s.yhUpdatedAt=new Date().toISOString(); }
function yhMergePersonalExercises(a,b){
  const m=new Map(); [...(Array.isArray(a)?a:[]),...(Array.isArray(b)?b:[])].forEach(e=>{
    if(!e || !e.id) return; const old=m.get(e.id);
    if(!old || String(e.updatedAt||'')>String(old.updatedAt||'')) m.set(e.id,JSON.parse(JSON.stringify(e)));
  }); return [...m.values()];
}
function yhMergeUpdatedSessions(a,b){
  const localById=new Map((a||[]).filter(x=>x && x.id).map(x=>[x.id,x]));
  const remoteById=new Map((b||[]).filter(x=>x && x.id).map(x=>[x.id,x]));
  const out=yhMergeArraysById(a,b,s=>`${s.date||''}|${s.disciplineNom||''}|${s.numSeance||''}`);
  return out.map(s=>{const local=localById.get(s.id),remote=remoteById.get(s.id);if(!local||!remote||(!local.yhUpdatedAt&&!remote.yhUpdatedAt))return s;
    const winner=String(remote.yhUpdatedAt||'')>String(local.yhUpdatedAt||'')?remote:local;return JSON.parse(JSON.stringify(winner));});
}
function yhExerciseImages(){
  // Les anciens choix restent disponibles pour ne pas perdre les fiches enregistrées.
  // Ils sont étiquetés « ancien » lorsqu'ils montrent un seul jeune en action.
  const images={'':'Sans image', 'individuel-course-fauteuil-couloir':'Individuel : fauteuil dans le couloir', 'collectif-course-fauteuil-couloir':'Ancien : un seul jeune agit — fauteuil', 'boccia':'Ancien : boccia', 'sarbacane':'Ancien : sarbacane', 'vortex':'Ancien : vortex', ...YH_AI_IMAGE_LIBRARY};
  Object.keys(images).filter(k=>k.startsWith('groupe-')).forEach(k=>{images[k]='Ancien — un seul jeune en action : '+images[k];});
  return images;
}
function yhImageExists(key){ return !!key && typeof YH_ILLUSTRATIONS!=='undefined' && Object.prototype.hasOwnProperty.call(YH_ILLUSTRATIONS,key) && Object.prototype.hasOwnProperty.call(yhExerciseImages(),key); }
function yhExerciseImageMatchesMode(key,mode){ return mode==='indiv' ? key.startsWith('individuel-')||key.startsWith('indiv-')||key==='fractionne-individuel' : key.endsWith('-collectif-actif')||key==='course-collective-active'||key==='fractionne-collectif'; }
function yhExoImagePreview(){
  const box=document.getElementById('yx_image_preview'), sel=document.getElementById('yx_image'); if(!box||!sel) return;
  box.innerHTML=yhImageExists(sel.value)?`<img src="${YH_ILLUSTRATIONS[sel.value]}" alt="Aperçu de l'image choisie" style="width:100%;max-width:260px;height:auto">`:'';
}
function yhRenderMyExercises(root){
  const ex=yhPersonalExercises().find(e=>e.id===yhExerciseEditId) || {};
  const discOpts=Object.keys(DISCIPLINES).map(k=>`<option value="${escapeHtml(k)}" ${ex.disc===k?'selected':''}>${escapeHtml(DISCIPLINES[k].name)}</option>`).join('');
  const imgs=Object.entries(yhExerciseImages()).map(([k,v])=>`<option value="${escapeHtml(k)}" ${ex.image===k?'selected':''}>${escapeHtml(v)}</option>`).join('');
  root.innerHTML=`<div class="card"><h3>📝 Mes exercices</h3>
    <p class="muted">Crée tes fiches avec des consignes courtes. Elles restent sur cet appareil et dans les données synchronisées.</p>
    <div class="form-row"><div><label>Nom de l'exercice *</label><input id="yx_name" maxlength="100" value="${escapeHtml(ex.nom||'')}"></div><div><label>Discipline</label><select id="yx_disc">${discOpts}</select></div></div>
    <div class="form-row"><div><label>Objectif</label><input id="yx_goal" maxlength="200" value="${escapeHtml(ex.objectif||'')}" placeholder="Ex. précision"></div><div><label>Matériel</label><input id="yx_equipment" maxlength="200" value="${escapeHtml(ex.materiel||'')}" placeholder="Ex. balles et cible"></div><div><label>Durée (minutes)</label><input id="yx_duration" type="number" min="1" max="120" value="${escapeHtml(String(ex.dureeMin||10))}"></div></div>
    <label>Consignes simples * — une ligne par consigne</label><textarea id="yx_instructions" rows="3" maxlength="600">${escapeHtml(ex.consignes||'')}</textarea>
    <label>Sécurité</label><textarea id="yx_safety" rows="2" maxlength="300">${escapeHtml(ex.securite||'')}</textarea>
    <div class="form-row"><div><label>Variante individuelle</label><textarea id="yx_solo" rows="2" maxlength="300">${escapeHtml(ex.individuel||'')}</textarea></div><div><label>Variante collective</label><textarea id="yx_group" rows="2" maxlength="300">${escapeHtml(ex.collectif||'')}</textarea></div></div>
    <label>Forme de pratique</label><select id="yx_mode"><option value="les-deux" ${ex.mode==='les-deux'?'selected':''}>Individuel et collectif</option><option value="individuel" ${ex.mode==='individuel'?'selected':''}>Individuel seulement</option><option value="collectif" ${ex.mode==='collectif'?'selected':''}>Collectif seulement</option></select>
    <label>Image existante (facultative)</label><select id="yx_image" onchange="yhExoImagePreview()">${imgs}</select><div id="yx_image_preview"></div><p class="muted">Choisis une image seulement si elle montre bien l'exercice. La génération de nouvelles images n'est pas encore disponible.</p>
    <div class="btn-row"><button class="btn success" onclick="yhSaveExerciseForm()">💾 Enregistrer la fiche</button><button class="btn secondary" onclick="yhExerciseEditId='';yhRenderMyExercises(document.getElementById('yanisViewBody'))">Nouvelle fiche</button></div>
  </div>
  <div class="card"><h3>🔎 Retrouver mes exercices</h3><label>Recherche : nom, discipline, objectif ou matériel</label><input id="yx_search" oninput="yhListMyExercises()" placeholder="Ex. précision, plots, boccia"><label><input id="yx_favs" type="checkbox" onchange="yhListMyExercises()"> Favoris seulement</label><label><input id="yx_archived" type="checkbox" onchange="yhListMyExercises()"> Voir les fiches archivées</label><div id="yx_list"></div></div>
  <div class="card"><h3>🎯 Objectifs du jeune</h3><p class="muted">Ces champs utilisent la fiche existante du jeune. Les propositions sont des pistes, pas des adaptations automatiques.</p><label>Sportif</label><select id="yx_ath" onchange="yhLoadGoalsEditor()"><option value="">— Choisir —</option>${state.athletes.map(a=>`<option value="${escapeHtml(String(a.id))}">${escapeHtml(yhAthleteDisplayName(a))}</option>`).join('')}</select><div id="yx_goals"></div></div>`;
  yhExoImagePreview(); yhListMyExercises();
}
function yhSavePersonalExercise(data,id){
  const nom=String(data.nom||'').trim().slice(0,100), consignes=String(data.consignes||'').trim().slice(0,600), disc=data.disc;
  const duree=Number(data.dureeMin), mode=data.mode;
  if(!nom||!consignes||!Object.prototype.hasOwnProperty.call(DISCIPLINES,disc)||!Number.isInteger(duree)||duree<1||duree>120||!['les-deux','individuel','collectif'].includes(mode)) return null;
  if(data.image && !yhImageExists(data.image)) return null;
  const list=yhPersonalExercises(), old=id && list.find(e=>e.id===id); if(id && !old) return null;
  const obj={id:old?old.id:uid(),nom,disc,consignes,objectif:String(data.objectif||'').trim().slice(0,200),materiel:String(data.materiel||'').trim().slice(0,200),securite:String(data.securite||'').trim().slice(0,300),individuel:String(data.individuel||'').trim().slice(0,300),collectif:String(data.collectif||'').trim().slice(0,300),dureeMin:duree,mode,image:data.image||'',favori:!!(old&&old.favori),archive:!!(old&&old.archive),updatedAt:new Date().toISOString()};
  if(old) Object.assign(old,obj); else list.push(obj); saveState(); return old||obj;
}
function yhSaveExerciseForm(){
  const v=id=>(document.getElementById(id)||{}).value||'';
  const e=yhSavePersonalExercise({nom:v('yx_name'),disc:v('yx_disc'),objectif:v('yx_goal'),materiel:v('yx_equipment'),dureeMin:v('yx_duration'),consignes:v('yx_instructions'),securite:v('yx_safety'),individuel:v('yx_solo'),collectif:v('yx_group'),mode:v('yx_mode'),image:v('yx_image')},yhExerciseEditId);
  if(!e){toast('Vérifie le nom, les consignes et la durée.','warning');return;}
  yhExerciseEditId=''; yhRenderMyExercises(document.getElementById('yanisViewBody')); toast('Fiche enregistrée.','success');
}
function yhListMyExercises(){
  const box=document.getElementById('yx_list'); if(!box)return;
  const q=yhNorm((document.getElementById('yx_search')||{}).value||''), fav=!!(document.getElementById('yx_favs')||{}).checked, archived=!!(document.getElementById('yx_archived')||{}).checked;
  const items=yhPersonalExercises().filter(e=>!!e.archive===archived&&(!fav||e.favori)&&(!q||yhNorm([e.nom,e.objectif,e.materiel,(DISCIPLINES[e.disc]||{}).name].join(' ')).includes(q)));
  box.innerHTML=items.length?items.map(e=>`<div class="card"><b>${escapeHtml(e.nom)}</b> · ${escapeHtml((DISCIPLINES[e.disc]||{}).name||'')} · ${Number(e.dureeMin)||0} min
    <p><b>Objectif :</b> ${escapeHtml(e.objectif||'—')}<br><b>Matériel :</b> ${escapeHtml(e.materiel||'—')}<br><b>Consignes :</b> ${escapeHtml(e.consignes||'').replace(/\n/g,'<br>')}<br><b>Sécurité :</b> ${escapeHtml(e.securite||'—')}<br><b>Individuel :</b> ${escapeHtml(e.individuel||'—')}<br><b>Collectif :</b> ${escapeHtml(e.collectif||'—')}</p>
    ${yhImageExists(e.image)?`<img src="${YH_ILLUSTRATIONS[e.image]}" alt="Illustration choisie" style="max-width:220px;width:100%">`:''}
    <div class="btn-row"><button class="btn small" data-id="${escapeHtml(String(e.id))}" onclick="yhEditPersonalExercise(this.dataset.id)">Modifier</button><button class="btn small secondary" data-id="${escapeHtml(String(e.id))}" onclick="yhFavoriteExercise(this.dataset.id)">${e.favori?'★ Favori':'☆ Mettre en favori'}</button><button class="btn small secondary" data-id="${escapeHtml(String(e.id))}" onclick="yhArchiveExercise(this.dataset.id)">${e.archive?'Restaurer':'Archiver'}</button></div></div>`).join(''):'<p class="muted">Aucune fiche trouvée.</p>';
}
function yhEditPersonalExercise(id){yhExerciseEditId=id;yhRenderMyExercises(document.getElementById('yanisViewBody'));}
function yhFavoriteExercise(id){const e=yhPersonalExercises().find(x=>x.id===id);if(!e)return;e.favori=!e.favori;e.updatedAt=new Date().toISOString();saveState();yhListMyExercises();}
function yhArchiveExercise(id){const e=yhPersonalExercises().find(x=>x.id===id);if(!e||!confirm(e.archive?'Restaurer cette fiche ?':'Archiver cette fiche ? Elle ne sera plus proposée, mais les séances existantes restent inchangées.'))return;e.archive=!e.archive;e.updatedAt=new Date().toISOString();saveState();yhListMyExercises();}
function yhLoadGoalsEditor(){
  const a=getAthlete((document.getElementById('yx_ath')||{}).value), box=document.getElementById('yx_goals');if(!box)return;
  box.innerHTML=a?`<label>Objectif de saison</label><textarea id="yx_goal_season" rows="2" maxlength="800">${escapeHtml(a.objectifSaison||'')}</textarea><label>Objectifs principaux</label><textarea id="yx_goal_main" rows="2" maxlength="800">${escapeHtml(a.objectifsPrincipaux||'')}</textarea><button class="btn success" onclick="yhSaveGoalsEditor()">💾 Enregistrer les objectifs</button>`:'';
}
function yhSaveGoalsEditor(){
  const a=getAthlete((document.getElementById('yx_ath')||{}).value); if(!a)return;
  a.objectifSaison=(document.getElementById('yx_goal_season').value||'').trim().slice(0,800);
  a.objectifsPrincipaux=(document.getElementById('yx_goal_main').value||'').trim().slice(0,800);
  a.dateMaj=new Date().toISOString(); saveState(); toast('Objectifs enregistrés dans la fiche du sportif.','success');
}
function yhSessionGoals(s){
  return (s.sportifIds||[]).map(id=>getAthlete(id)).filter(Boolean).flatMap(a=>[a.objectifSaison,a.objectifsPrincipaux,a.objectifsCourtTerme,a.objectifsMoyenTerme,a.objectifCompetition].filter(x=>typeof x==='string' && x.trim()).map(x=>x.trim()));
}
function yhGoalWords(text){
  const excluded=new Set(['ameliorer','progresser','travail','objectif','jeune','sportif','developper','avec','pour','dans','plus','mieux']);
  return [...new Set(yhNorm(text).split(/[^a-z0-9]+/).filter(x=>x.length>=4&&!excluded.has(x)))];
}
function yhSuggestedExercises(s){
  const words=yhGoalWords(yhSessionGoals(s).join(' ')); if(!words.length)return [];
  const discs=[...new Set((s.plan5Etapes||[]).filter(st=>st.disc).map(st=>st.disc))];
  const personal=yhPersonalExercises().filter(e=>!e.archive && discs.includes(e.disc) && (e.mode==='les-deux'||(s.mode==='indiv'?e.mode==='individuel':e.mode==='collectif'))).map(e=>({...e,source:'Mes exercices'}));
  const built=discs.flatMap(d=>(DISC_EXO[d]||[]).map((e,i)=>({id:'catalogue:'+d+':'+i,nom:e.nom,disc:d,objectif:e.objectif||'',materiel:e.materiel||'',consignes:e.consignes||'',dureeMin:Number(e.dureeMin)||10,source:'Catalogue',mode:'les-deux'})));
  return [...personal,...built].map(e=>{const tokens=new Set(yhGoalWords([e.nom,e.objectif,e.consignes].join(' ')));return {...e,score:words.filter(w=>tokens.has(w)).length};}).filter(e=>e.score>0).sort((a,b)=>b.score-a.score || Number(!!b.favori)-Number(!!a.favori)).slice(0,10);
}
function yhSessionWorkshopPanel(s){
  const id=escapeHtml(String(s.id)), suggestions=yhSuggestedExercises(s), goals=yhSessionGoals(s);
  return `<div class="card"><h4>🎯 Objectifs et idées d'exercices</h4><p class="muted">${goals.length?'Objectifs trouvés dans les fiches des jeunes sélectionnés.':'Aucun objectif trouvé : sélectionne des sportifs et renseigne leurs objectifs.'} Suggestions locales par mots communs, à vérifier ; aucune adaptation n'est imposée.</p>
    ${suggestions.length?suggestions.map((e,i)=>`<div><b>${escapeHtml(e.nom)}</b> · ${escapeHtml((DISCIPLINES[e.disc]||{}).name||'')} · ${escapeHtml(e.source)}<br><span class="muted">Objectif : ${escapeHtml(e.objectif||'—')} · Matériel : ${escapeHtml(e.materiel||'—')}</span><br><button class="btn small secondary" data-session="${id}" data-index="${i}" onclick="yhAddSuggestedExercise(this.dataset.session,Number(this.dataset.index))">Ajouter à l'atelier</button></div>`).join(''):'<p class="muted">Aucune correspondance par mots pour ces disciplines. Ajoute ou complète tes fiches dans « Mes exercices & objectifs ».</p>'}
    </div><div class="card"><h4>🎲 Choisir le jeu de chaque atelier</h4><p class="muted">La proposition tient compte des séances enregistrées pour les mêmes sportifs et des objectifs reconnus. Elle ne suppose pas que le jeu a été réalisé. Change-la librement.</p>
    ${(s.plan5Etapes||[]).map((st,i)=>st.disc&&st.yhGame?`<label>${escapeHtml(st.titre||'Atelier')}</label><select id="yh_game_${i}">${yhGamesForDiscipline(st.disc).map(g=>`<option value="${escapeHtml(g.id)}" ${g.id===st.yhGame.id?'selected':''}>${escapeHtml(g.nom)}</option>`).join('')}</select><button class="btn small secondary" data-session="${id}" data-index="${i}" onclick="yhReplaceSessionGame(this.dataset.session,Number(this.dataset.index))">Choisir ce jeu</button>`:'').join('')}
    </div><div class="card"><h4>✏️ Modifier les ateliers</h4><p class="muted">Une consigne par ligne. Enregistre chaque atelier et le bilan avant de changer d'écran ou d'utiliser les autres boutons. Les flèches échangent les ateliers, sans déplacer les horaires des créneaux.</p>
    ${(s.plan5Etapes||[]).map((st,i)=>st.disc?`<div class="card"><label>Nom de l’atelier</label><input id="ys_title_${i}" maxlength="160" value="${escapeHtml(st.titre||'Atelier')}"><label>Durée (minutes)</label><input id="ys_duration_${i}" type="number" min="1" max="120" value="${Number(st.dureeMin)||1}" ${st.heureDebut?'disabled':''}>${st.heureDebut?'<p class="muted">Créneau horaire fixé : recrée la séance pour modifier les horaires.</p>':''}<label>Consignes — une ligne par consigne</label><textarea id="ys_points_${i}" rows="4">${escapeHtml((st.points||[]).join('\n'))}</textarea><label>Matériel</label><input id="ys_mat_${i}" maxlength="500" value="${escapeHtml(st.materiel||'')}"><div class="btn-row"><button class="btn small" data-session="${id}" data-index="${i}" onclick="yhEditSessionStep(this.dataset.session,Number(this.dataset.index))">Enregistrer</button><button class="btn small secondary" data-session="${id}" data-index="${i}" onclick="yhMoveSessionStep(this.dataset.session,Number(this.dataset.index),-1)">↑ Atelier précédent</button><button class="btn small secondary" data-session="${id}" data-index="${i}" onclick="yhMoveSessionStep(this.dataset.session,Number(this.dataset.index),1)">↓ Atelier suivant</button></div></div>`:'').join('')}
    </div><div class="card"><h4>📋 Bilan de séance</h4><label>Réussites</label><textarea id="ys_success" rows="2" maxlength="1000">${escapeHtml((s.yhBilan||{}).success||'')}</textarea><label>Difficultés observées</label><textarea id="ys_difficulty" rows="2" maxlength="1000">${escapeHtml((s.yhBilan||{}).difficulty||'')}</textarea><label>Idées pour la prochaine fois</label><textarea id="ys_next" rows="2" maxlength="1000">${escapeHtml((s.yhBilan||{}).next||'')}</textarea><button class="btn" data-session="${id}" onclick="yhSaveSessionBilan(this.dataset.session)">💾 Enregistrer le bilan</button></div>`;
}
function yhAddSuggestedExercise(id,index){
  const s=getSeance(id), e=s && yhSuggestedExercises(s)[index]; if(!e)return;
  const st=(s.plan5Etapes||[]).find(x=>x.disc===e.disc); if(!st)return;
  if(!confirm(`Ajouter « ${e.nom} » à cet atelier ? Vérifie les consignes, la sécurité et le temps disponible.`))return;
  const mode=s.mode==='indiv'?'individuel':'collectif';
  st.points=Array.isArray(st.points)?st.points:[];
  const pointIndex=st.points.length;
  st.points.push([e.nom,e.consignes,e[mode],e.securite?'Sécurité : '+e.securite:''].filter(Boolean).join(' — '));
  if(e.image && yhImageExists(e.image) && yhExerciseImageMatchesMode(e.image,s.mode)){st.aiIllustrations=Array.isArray(st.aiIllustrations)?st.aiIllustrations:[]; st.aiIllustrations.push({pointIndex,key:e.image});}
  if(e.materiel)st.materiel=[st.materiel,e.materiel].filter(Boolean).join(' · ');
  yhTouchSession(s);saveState();yhShow5StepPreviewCard(s);toast(e.image && !yhExerciseImageMatchesMode(e.image,s.mode)?'Exercice ajouté sans image : elle ne correspond pas au format individuel ou collectif.':'Exercice ajouté : vérifie la durée du créneau.','success');
}
function yhEditSessionStep(id,i){
  const s=getSeance(id), st=s && s.plan5Etapes && s.plan5Etapes[i], field=document.getElementById('ys_points_'+i), mat=document.getElementById('ys_mat_'+i), title=document.getElementById('ys_title_'+i), dur=document.getElementById('ys_duration_'+i); if(!st||!st.disc||!field||!mat||!title||!dur)return;
  const minutes=st.heureDebut?Number(st.dureeMin):Number(dur.value); if(!title.value.trim()||!Number.isInteger(minutes)||minutes<1||minutes>120){toast('Vérifie le nom et la durée.','warning');return;}
  const points=field.value.split('\n').map(x=>x.trim()).filter(Boolean); if(!points.length){toast('Ajoute au moins une consigne.','warning');return;}
  if(!confirm('Enregistrer ces consignes ? Les images liées aux lignes modifiées seront retirées.'))return;
  const old=st.points||[]; st.aiIllustrations=(st.aiIllustrations||[]).filter(a=>points[a.pointIndex]===old[a.pointIndex]);
  st.points=points;st.titre=title.value.trim().slice(0,160);st.dureeMin=minutes;st.materiel=mat.value.trim().slice(0,500);
  s.dureeCible=s.plan5Etapes.reduce((n,x)=>n+(Number(x.dureeMin)||0),0);s.dureeEstimee=s.dureeCible;yhTouchSession(s);saveState();yhShow5StepPreviewCard(s);toast('Atelier enregistré.','success');
}
function yhMoveSessionStep(id,i,direction){
  const s=getSeance(id), steps=s && s.plan5Etapes; if(!steps||!steps[i]||!steps[i].disc)return;
  const indices=steps.map((st,j)=>st.disc?j:-1).filter(j=>j>=0), pos=indices.indexOf(i), j=indices[pos+direction]; if(j===undefined){toast('Pas d’autre atelier dans cette direction.','warning');return;}
  if(!confirm('Échanger ces ateliers ? Les horaires et durées des créneaux restent en place.'))return;
  const slots=['heureDebut','heureFin','dureeMin']; const a=steps[i],b=steps[j], aSlots={},bSlots={};
  slots.forEach(k=>{aSlots[k]=a[k];bSlots[k]=b[k];}); steps[i]={...b,...aSlots}; steps[j]={...a,...bSlots};
  s.disciplines=[...new Set(steps.filter(st=>st.disc).map(st=>st.disc))];
  yhTouchSession(s);saveState();yhShow5StepPreviewCard(s);toast('Ateliers échangés.','success');
}
function yhSaveSessionBilan(id){
  const s=getSeance(id);if(!s)return; const v=id=>String((document.getElementById(id)||{}).value||'').trim().slice(0,1000);
  s.yhBilan={success:v('ys_success'),difficulty:v('ys_difficulty'),next:v('ys_next')};yhTouchSession(s);saveState();toast('Bilan enregistré.','success');
}
function yhAddGoalsToAi(id){
  const s=getSeance(id), input=document.getElementById('yhAiInput'), goals=s?yhSessionGoals(s):[];
  if(!input||!goals.length){toast('Aucun objectif trouvé pour les sportifs sélectionnés.','warning');return;}
  if(!confirm('Ajouter les objectifs au texte modifiable ? Ils pourront être transmis au fournisseur IA si tu confirmes ensuite l’envoi. Retire les informations personnelles.'))return;
  input.value=(input.value+'\nObjectifs à prendre en compte (à vérifier et anonymiser) : '+goals.join(' ; ')+'\nPropose des exercices courts, avec consignes simples séparées et sécurité.').slice(0,6000);
}
