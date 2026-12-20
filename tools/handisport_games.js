/* Jeux prédéfinis hors ligne : chaque ligne décrit un jeu distinct, jamais une adaptation imposée. */
const YH_GAME_SETS={
 boccia:{materiel:'Balles de boccia, jack et repères',securite:'Lancer à tour de rôle ; récupérer les balles au signal.',tags:['precision','technique','coordination'],jeux:[
 ['Approcher le jack','Lancer une balle vers le jack.','La balle s’arrête près du jack.','Éloigner progressivement le jack si le geste reste maîtrisé.','Comparer ses propres lancers.','Cumuler les balles proches, chacun son tour.'],
 ['Deux distances','Lancer vers une zone proche, puis une zone plus éloignée.','Une balle s’arrête dans chaque zone.','Rapprocher les limites des zones.','Alterner les deux zones.','Chacun essaie une zone, puis l’autre.'],
 ['La balle à déplacer','Viser une balle posée au sol pour la déplacer.','La balle cible bouge.','Changer doucement la position de la balle cible.','Répéter depuis la même position.','Chacun essaie une fois à tour de rôle.']]},
 sarbacane:{materiel:'Sarbacane, embouts personnels, cible et ligne de tir',securite:'Au signal, une seule direction de tir ; récupérer les fléchettes après arrêt de tous les tirs.',tags:['precision','technique','coordination'],jeux:[
 ['Viser le centre','Viser la cible. Souffler au signal.','La fléchette touche la cible.','Choisir ensuite une zone plus petite.','Comparer ses séries.','Cumuler les touches à tour de rôle.'],
 ['Les couleurs de la cible','Annoncer une couleur. Viser cette zone.','La zone annoncée est touchée.','Changer de couleur entre les tirs.','Choisir une couleur pour chaque tir.','Chaque joueur annonce sa couleur.'],
 ['Séries régulières','Faire deux séries sur la même cible.','Les touches restent regroupées.','Comparer ensuite trois séries.','Observer son propre regroupement.','Additionner les séries sans comparer les jeunes.']]},
 vortex:{materiel:'Vortex mousse, plots et zones balisées',securite:'Zone de lancer libre ; tous récupèrent uniquement au signal.',tags:['precision','technique','coordination'],jeux:[
 ['Le couloir de lancer','Lancer le vortex vers la zone balisée.','Le vortex arrive dans la zone.','Modifier la largeur de la zone.','Comparer ses propres essais.','Additionner les zones atteintes à tour de rôle.'],
 ['Deux zones de réception','Choisir une zone. Lancer vers cette zone.','Le vortex arrive dans la zone choisie.','Alterner les zones.','Choisir sa zone avant chaque lancer.','Chaque jeune choisit une zone.'],
 ['Lancers réguliers','Effectuer plusieurs lancers vers la même zone.','Les points de chute sont proches.','Déplacer les repères de la zone.','Observer les points de chute.','Construire une série commune à tour de rôle.']]},
 balleLestee:{materiel:'Balle adaptée et repères de zone',securite:'Zone libre ; récupérer uniquement au signal ; charge choisie par l’encadrant.',tags:['technique','precision','force'],jeux:[
 ['Pousser vers la zone','Pousser la balle vers une zone libre.','La balle arrive dans la zone.','Modifier la zone cible.','Observer sa trajectoire.','Cumuler les zones atteintes à tour de rôle.'],
 ['Deux zones','Choisir une zone et pousser vers elle.','La balle atteint la zone choisie.','Changer de zone entre les essais.','Alterner les zones.','Chaque jeune choisit sa zone.'],
 ['Geste régulier','Répéter une poussée contrôlée.','Le geste et la direction restent réguliers.','Ajouter un repère de direction.','Comparer ses propres gestes.','Observer les gestes à tour de rôle.']]},
 javelotFusee:{materiel:'Javelot mousse et plots',securite:'Personne dans la zone de réception ; récupération au signal.',tags:['precision','technique','coordination'],jeux:[
 ['Fusée dans le couloir','Lancer la fusée vers le couloir libre.','La fusée arrive dans le couloir.','Modifier la largeur du couloir.','Comparer ses essais.','Additionner les réussites à tour de rôle.'],
 ['Choisir une zone','Annoncer une zone puis lancer.','La fusée atteint la zone annoncée.','Changer de zone entre les lancers.','Viser deux zones successivement.','Chacun annonce sa zone.'],
 ['Trajectoire régulière','Répéter le lancer vers la même zone.','Les trajectoires restent proches.','Ajouter un repère visuel.','Observer sa régularité.','Faire une série commune à tour de rôle.']]},
 developpeCouche:{materiel:'Banc sécurisé, barre adaptée, supports et pareur',securite:'Pareur présent ; charge et installation validées par l’encadrant ; arrêter en cas de douleur.',tags:['technique','force','coordination'],jeux:[
 ['Les repères du geste','Suivre les repères de l’encadrant avec une charge adaptée.','Le mouvement reste contrôlé.','Ajouter un repère technique si le geste est maîtrisé.','Observer sa régularité.','Passer à tour de rôle avec pareur.'],
 ['Pause et contrôle','Effectuer un geste contrôlé selon les consignes de l’encadrant.','La barre reste stable.','Modifier le repère de rythme avec l’encadrant.','Observer son propre rythme.','Chacun passe avec un pareur.'],
 ['Régularité technique','Répéter le geste prévu par l’encadrant.','Les gestes restent réguliers.','Ajouter une observation technique.','Repérer un geste réussi.','Observer un repère, puis passer à son tour.']]},
 courseFauteuil50:{materiel:'Fauteuil adapté, plots et piste',securite:'Piste libre, espace de freinage et départs espacés.',tags:['vitesse','technique','coordination'],jeux:[
 ['Le couloir fauteuil','Avancer droit dans le couloir balisé.','Le fauteuil reste dans le couloir.','Modifier la largeur du couloir.','Rechercher une trajectoire régulière.','Passages espacés à tour de rôle.'],
 ['Départ au signal','Partir au signal puis atteindre le repère.','Le départ suit le signal.','Varier le signal avec l’encadrant.','Répéter son départ.','Chacun part après dégagement du couloir.'],
 ['Repères de parcours','Passer les repères puis ralentir dans la zone prévue.','Les repères sont franchis et l’arrêt est maîtrisé.','Modifier l’espacement des repères.','Observer sa trajectoire.','Relais avec passages espacés.']]},
 courseMarchee50:{materiel:'Piste, plots et repères de départ et d’arrivée',securite:'Piste dégagée ; prévoir une zone de ralentissement.',tags:['vitesse','technique','coordination'],jeux:[
 ['Départ et course','Partir au signal. Courir jusqu’au repère.','Le départ et la trajectoire sont maîtrisés.','Changer le signal de départ.','Répéter son départ.','Chacun passe à tour de rôle.'],
 ['Les portes de course','Courir entre les portes de plots.','Les portes sont franchies sans toucher les plots.','Modifier l’espacement des portes.','Chercher sa régularité.','Relais avec passages espacés.'],
 ['Course régulière','Courir jusqu’au repère à une allure choisie.','La trajectoire reste stable.','Ajouter un second repère.','Comparer deux passages.','Chacun effectue son passage.']]},
 course100:{materiel:'Piste et plots',securite:'Piste dégagée et zone de ralentissement ; départs espacés.',tags:['vitesse','endurance','technique'],jeux:[
 ['Les repères de course','Courir vers les repères du parcours.','Les repères sont franchis dans l’ordre.','Modifier l’espacement des repères.','Chercher une allure régulière.','Relais à passages espacés.'],
 ['Départ au signal','Partir au signal et garder son couloir.','Le départ suit le signal et le couloir est respecté.','Varier le signal.','Répéter son départ.','Chacun part à son tour.'],
 ['Allure régulière','Parcourir une distance choisie à allure régulière.','L’allure reste régulière.','Ajouter un repère intermédiaire.','Comparer ses passages.','Additionner les passages.']]},
 sautLongueur:{materiel:'Repère d’appel, fosse ou zone de réception adaptée',securite:'Réception préparée et dégagée ; encadrement rapproché.',tags:['technique','coordination','puissance'],jeux:[
 ['La zone de réception','Sauter depuis le repère vers la zone prévue.','La réception est stable.','Modifier le repère d’appel.','Observer sa réception.','Chacun saute à son tour.'],
 ['L’appel repéré','Prendre son élan et poser le pied sur le repère.','L’appel se fait dans la zone.','Modifier l’approche si l’encadrant le souhaite.','Répéter son appel.','Observer les appels à tour de rôle.'],
 ['Réceptions régulières','Répéter le saut vers la zone préparée.','Les réceptions sont maîtrisées.','Changer le repère visuel.','Comparer ses réceptions.','Cumuler les passages maîtrisés.']]},
 cyclisme200:{materiel:'Vélo adapté, casque et plots sur piste',securite:'Casque ; parcours libre et zone de freinage ; passages espacés.',tags:['technique','coordination','vitesse'],jeux:[
 ['Le couloir vélo','Rouler dans le couloir puis ralentir.','La trajectoire et le freinage sont maîtrisés.','Modifier la largeur du couloir.','Comparer ses passages.','Passer à tour de rôle.'],
 ['Départ vélo','Partir au signal sur la piste libre.','Le départ est maîtrisé.','Varier le signal.','Répéter le départ.','Départs espacés.'],
 ['Repères vélo','Suivre les repères sans quitter la piste.','Les repères sont franchis.','Modifier l’espacement des repères.','Observer sa trajectoire.','Passages espacés.']]},
 cyclisme2400:{materiel:'Vélo adapté, casque et piste balisée',securite:'Casque ; circuit dégagé et circulation organisée par l’encadrant.',tags:['endurance','technique','coordination'],jeux:[
 ['Tours réguliers','Faire un tour à allure régulière.','Le parcours est suivi sans arrêt imprévu.','Ajouter un repère de rythme.','Observer son allure.','Cumuler les tours.'],
 ['Repères de piste','Suivre les repères du circuit.','Les repères sont suivis dans l’ordre.','Modifier les repères.','Compter ses passages.','Cumuler les passages.'],
 ['Virages maîtrisés','Suivre le circuit et prendre les virages larges.','La trajectoire reste stable.','Ajouter un repère avant le virage.','Observer sa trajectoire.','Passages espacés.']]},
 tricycle200:{materiel:'Tricycle adapté, casque et plots sur piste',securite:'Casque ; piste dégagée et zone de freinage ; passages espacés.',tags:['technique','coordination','vitesse'],jeux:[
 ['Couloir tricycle','Rouler dans le couloir puis ralentir.','La trajectoire et le freinage sont maîtrisés.','Modifier la largeur du couloir.','Observer ses passages.','Passer à tour de rôle.'],
 ['Départ tricycle','Partir au signal sur la piste libre.','Le départ est maîtrisé.','Varier le signal.','Répéter le départ.','Départs espacés.'],
 ['Portes de plots','Rouler entre les portes de plots.','Les portes sont franchies sans contact.','Modifier l’écart des portes.','Observer sa trajectoire.','Passages espacés.']]},
 tricycle2400:{materiel:'Tricycle adapté, casque et piste balisée',securite:'Casque ; circuit dégagé et virages larges.',tags:['endurance','technique','coordination'],jeux:[
 ['Circuit régulier','Suivre un tour du circuit à allure régulière.','Le parcours est suivi sans arrêt imprévu.','Ajouter un repère de rythme.','Observer son allure.','Cumuler les tours.'],
 ['Repères tricycle','Suivre les repères sur la piste.','Les repères sont suivis dans l’ordre.','Modifier les repères.','Compter ses passages.','Cumuler les passages.'],
 ['Virages tricycle','Suivre le circuit et prendre les virages larges.','La trajectoire reste stable.','Ajouter un repère avant le virage.','Observer sa trajectoire.','Passages espacés.']]}
};
function yhGamesForDiscipline(d){
  const set=YH_GAME_SETS[d];if(!set)return [];
  return [...set.jeux,...(YH_GAME_EXTRA[d]||[]),...(YH_GAME_PLUS[d]||[])].map((r,i)=>({id:d+':'+i,disc:d,nom:r[0],consigne:r[1],critere:r[2],evolution:r[3],individuel:r[4],collectif:r[5],materiel:set.materiel,securite:set.securite,tags:set.tags,
    etapes:[r[1],r[3],'Reprendre le jeu et observer la régularité. Adapter si nécessaire.']}));
}
function yhGameSnapshot(g,stage){ return {...g,etapes:g.etapes.slice(),tags:g.tags.slice(),stage:Math.max(0,Math.min(2,Number(stage)||0))}; }
function yhGameScope(s){return (s.mode||'indiv')+'|'+(s.sportifIds||[]).map(String).sort().join('|');}
function yhFindRecentGames(s,disc){
  return (prepa().seances||[]).slice().reverse().filter(x=>x && x.id!==s.id && yhGameScope(x)===yhGameScope(s) && (!x.date || !s.date || x.date<=s.date))
    .sort((a,b)=>String(b.date||'').localeCompare(String(a.date||'')))
    .flatMap(x=>[...(x.plan5Etapes||[]).filter(st=>st.disc===disc&&st.yhGame).map(st=>st.yhGame.id),...(x.yhPlannedGame&&x.yhPlannedGame.disc===disc?[x.yhPlannedGame.id]:[])]);
}
function yhChooseGame(s,disc,offset=0){
  let games=yhGamesForDiscipline(disc);if(!games.length)return null;
  const goalText=[...(s.objectifs||[]).map(x=>typeof objLabel==='function'?objLabel(x):x),...(typeof yhSessionGoals==='function'?yhSessionGoals(s):[])].join(' ');
  const words=typeof yhGoalWords==='function'?yhGoalWords(goalText):[];
  const compatible=games.filter(g=>words.some(w=>g.tags.some(tag=>yhNorm(objLabel(tag)).includes(w)||yhNorm(tag)===w)));
  if(compatible.length)games=compatible;
  const recent=yhFindRecentGames(s,disc); const order=games.slice().sort((a,b)=>{
    const ai=recent.indexOf(a.id),bi=recent.indexOf(b.id);return (bi<0?999:bi)-(ai<0?999:ai);
  });
  return order[((offset%order.length)+order.length)%order.length];
}
function yhAssignSessionGames(s){
  const selected=[];
  (s.plan5Etapes||[]).forEach(st=>{if(!st.disc)return;let g=yhChooseGame(s,st.disc,selected.filter(x=>x===st.disc).length);if(!g)return;selected.push(st.disc);st.yhGame=yhGameSnapshot(g,0);});
}
function yhAssignPlannedGame(s,week,prog){
  const disc=s.discipline || (s.disciplines||[])[0]; if(!disc || !prog)return;
  // Une progression de trois semaines, puis un autre jeu. Proposition, jamais performance supposée.
  prog.yhGameCycles=prog.yhGameCycles||{};
  const cycle=String(Math.floor(week/3))+'|'+disc;
  let g=yhGamesForDiscipline(disc).find(x=>x.id===prog.yhGameCycles[cycle]);
  if(!g){g=yhChooseGame(s,disc);if(g)prog.yhGameCycles[cycle]=g.id;}
  if(g) s.yhPlannedGame=yhGameSnapshot(g,week%3);
}
function yhGameImageKey(game,mode){
  if(!game)return ''; const map={
    'javelotFusee:11':{indiv:'indiv-javelot-couloirs-v10'},
    'cyclisme200:10':{indiv:'indiv-velo-signal-piste-v9'},
    'tricycle200:10':{indiv:'indiv-tricycle-signal-piste-v9'},
    'vortex:11':{indiv:'indiv-vortex-trois-zones-v8'},
    'tricycle2400:6':{indiv:'indiv-tricycle-circuit-couleurs-v7'},
    'sautLongueur:6':{indiv:'indiv-saut-zone-v6'},
    'cyclisme200:8':{indiv:'indiv-velo-couleur-v6'},
    'tricycle200:8':{indiv:'indiv-tricycle-couleur-v6'},
    'vortex:10':{indiv:'indiv-vortex-couloirs-v4'},
    'javelotFusee:3':{indiv:'indiv-javelot-couleurs-v4'},
    'javelotFusee:10':{indiv:'indiv-javelot-couleurs-v4'},
    'tricycle200:6':{indiv:'indiv-tricycle-ligne-v4'},
    'tricycle200:9':{indiv:'indiv-tricycle-ligne-v4'},
    'cyclisme200:12':{indiv:'indiv-velo-couleurs-v4'},
    'cyclisme2400:6':{indiv:'indiv-velo-couleurs-v4'},
    'vortex:1':{indiv:'indiv-vortex-deux-zones'},
    'vortex:7':{indiv:'indiv-vortex-deux-zones'},
    'javelotFusee:1':{indiv:'indiv-javelot-deux-zones'},
    'javelotFusee:5':{indiv:'indiv-javelot-deux-zones'},
    'javelotFusee:6':{indiv:'indiv-javelot-deux-zones'},
    'balleLestee:5':{indiv:'indiv-balle-deux-distances'},
    'course100:8':{indiv:'indiv-course-sections'},
    'courseMarchee50:9':{indiv:'indiv-course-sections'},
    'boccia:7':{indiv:'indiv-boccia-deux-balles'},
    'boccia:10':{indiv:'indiv-boccia-deux-balles'},
    'boccia:11':{indiv:'indiv-boccia-signal'},
    'cyclisme2400:9':{indiv:'indiv-velo-arrivee'},
    'cyclisme2400:10':{indiv:'indiv-velo-arrivee'},
    'cyclisme200:5':{indiv:'indiv-velo-arrivee'},
    'tricycle2400:9':{indiv:'indiv-tricycle-arrivee'},
    'tricycle2400:10':{indiv:'indiv-tricycle-arrivee'},
    'tricycle200:5':{indiv:'indiv-tricycle-arrivee'},
    'sautLongueur:5':{indiv:'indiv-saut-elan'},
    'sautLongueur:8':{indiv:'indiv-saut-elan'},
    'boccia:4':{indiv:'indiv-boccia-jack-repere'},
    'boccia:8':{indiv:'indiv-boccia-jack-repere'},
    'boccia:9':{indiv:'indiv-boccia-jack-repere'},
    'courseFauteuil50:5':{indiv:'indiv-fauteuil-arrivee'},
    'boccia:2':{indiv:'indiv-boccia-balle-cible'},
    'courseMarchee50:7':{indiv:'indiv-course-arrivee'},
    'courseMarchee50:10':{indiv:'indiv-course-arrivee'},
    'course100:5':{indiv:'indiv-course-arrivee'},
    'courseFauteuil50:7':{indiv:'indiv-fauteuil-porte'},
    'cyclisme2400:5':{indiv:'indiv-velo-reperes'},
    'cyclisme2400:8':{indiv:'indiv-velo-reperes'},
    'cyclisme2400:11':{indiv:'indiv-velo-reperes'},
    'cyclisme200:6':{indiv:'indiv-velo-reperes'},
    'cyclisme200:9':{indiv:'indiv-velo-reperes'},
    'tricycle200:1':{indiv:'indiv-tricycle-signal'},
    'tricycle200:3':{indiv:'indiv-tricycle-signal'},
    'tricycle2400:1':{indiv:'indiv-tricycle-reperes'},
    'tricycle2400:3':{indiv:'indiv-tricycle-reperes'},
    'tricycle2400:5':{indiv:'indiv-tricycle-reperes'},
    'tricycle2400:8':{indiv:'indiv-tricycle-reperes'},
    'tricycle2400:11':{indiv:'indiv-tricycle-reperes'},
    'courseFauteuil50:10':{indiv:'indiv-fauteuil-signal-couleur'},
    'balleLestee:12':{indiv:'indiv-balle-signal'},
    'tricycle200:2':{indiv:'indiv-tricycle-portes'},
    'tricycle200:4':{indiv:'indiv-tricycle-portes'},
    'tricycle200:7':{indiv:'indiv-tricycle-portes'},
    'tricycle200:12':{indiv:'indiv-tricycle-portes'},
    'cyclisme200:1':{indiv:'indiv-velo-signal'},
    'cyclisme200:3':{indiv:'indiv-velo-signal'},
    'sautLongueur:1':{indiv:'indiv-saut-appel'},
    'sautLongueur:3':{indiv:'indiv-saut-appel'},
    'sautLongueur:7':{indiv:'indiv-saut-appel'},
    'sautLongueur:10':{indiv:'indiv-saut-appel'},
    'sautLongueur:12':{indiv:'indiv-saut-appel'},
    'balleLestee:1':{indiv:'indiv-balle-zones'},
    'balleLestee:3':{indiv:'indiv-balle-zones'},
    'balleLestee:6':{indiv:'indiv-balle-zones'},
    'balleLestee:10':{indiv:'indiv-balle-zones'},
    'developpeCouche:0':{indiv:'indiv-developpe-illustration'},
    'developpeCouche:2':{indiv:'indiv-developpe-illustration'},
    'developpeCouche:7':{indiv:'indiv-developpe-illustration'},
    'developpeCouche:8':{indiv:'indiv-developpe-illustration'},
    'developpeCouche:12':{indiv:'indiv-developpe-illustration'},
    'course100:2':{indiv:'indiv-course100-repere'},
    'course100:9':{indiv:'indiv-course100-repere'},
    'course100:12':{indiv:'indiv-course100-repere'},
    'course100:10':{indiv:'indiv-course100-repere'},
    'cyclisme2400:0':{indiv:'indiv-velo-tour'},
    'cyclisme2400:2':{indiv:'indiv-velo-tour'},
    'cyclisme2400:4':{indiv:'indiv-velo-tour'},
    'cyclisme2400:7':{indiv:'indiv-velo-tour'},
    'cyclisme2400:12':{indiv:'indiv-velo-tour'},
    'boccia:0':{indiv:'individuel-boccia',collectif:'boccia'},
    'boccia:1':{indiv:'indiv-boccia-distances'},
    'boccia:6':{indiv:'indiv-boccia-distances'},
    'boccia:3':{indiv:'indiv-boccia-couloir',collectif:'groupe-boccia-couloir'},
    'boccia:5':{indiv:'indiv-boccia-deux-zones',collectif:'groupe-boccia-deux-zones'},
    'boccia:12':{indiv:'indiv-boccia-deux-zones',collectif:'groupe-boccia-deux-zones'},
    'courseFauteuil50:2':{indiv:'indiv-fauteuil-reperes'},
    'courseFauteuil50:3':{indiv:'indiv-fauteuil-reperes'},
    'courseFauteuil50:6':{indiv:'indiv-fauteuil-reperes'},
    'courseFauteuil50:8':{indiv:'indiv-fauteuil-reperes'},
    'courseFauteuil50:11':{indiv:'indiv-fauteuil-reperes'},
    'courseFauteuil50:12':{indiv:'indiv-fauteuil-reperes'},
    'courseFauteuil50:1':{indiv:'indiv-course-fauteuil-depart',collectif:'groupe-course-fauteuil-depart'},
    'courseFauteuil50:4':{indiv:'indiv-course-fauteuil-depart',collectif:'groupe-course-fauteuil-depart'},
    'courseFauteuil50:9':{indiv:'indiv-course-fauteuil-depart',collectif:'groupe-course-fauteuil-depart'},
    'course100:0':{indiv:'indiv-course-reperes',collectif:'groupe-course-100-reperes'},
    'course100:3':{indiv:'indiv-course-reperes',collectif:'groupe-course-100-reperes'},
    'courseMarchee50:6':{indiv:'indiv-course-reperes'},
    'tricycle2400:0':{indiv:'indiv-tricycle-tour',collectif:'groupe-tricycle-tour'},
    'tricycle2400:2':{indiv:'indiv-tricycle-virage',collectif:'groupe-tricycle-tour'},
    'tricycle2400:4':{indiv:'indiv-tricycle-tour',collectif:'groupe-tricycle-tour'},
    'tricycle2400:7':{indiv:'indiv-tricycle-tour',collectif:'groupe-tricycle-tour'},
    'tricycle2400:12':{indiv:'indiv-tricycle-tour',collectif:'groupe-tricycle-tour'},
    'balleLestee:0':{indiv:'indiv-balle-lestee-zone',collectif:'groupe-balle-lestee-zone'},
    'balleLestee:2':{indiv:'indiv-balle-lestee-zone',collectif:'groupe-balle-lestee-zone'},
    'balleLestee:7':{indiv:'indiv-balle-lestee-zone',collectif:'groupe-balle-lestee-zone'},
    'balleLestee:8':{indiv:'indiv-balle-lestee-zone',collectif:'groupe-balle-lestee-zone'},
    'balleLestee:9':{indiv:'indiv-balle-lestee-zone',collectif:'groupe-balle-lestee-zone'},
    'balleLestee:11':{indiv:'indiv-balle-lestee-zone',collectif:'groupe-balle-lestee-zone'},
    'javelotFusee:0':{indiv:'indiv-javelot-zone'},
    'javelotFusee:2':{indiv:'indiv-javelot-zone'},
    'javelotFusee:4':{indiv:'indiv-javelot-zone'},
    'javelotFusee:7':{indiv:'indiv-javelot-zone'},
    'javelotFusee:8':{indiv:'indiv-javelot-zone'},
    'javelotFusee:9':{indiv:'indiv-javelot-zone'},
    'javelotFusee:12':{indiv:'indiv-javelot-zone'},
    'sautLongueur:0':{indiv:'indiv-saut-longueur',collectif:'groupe-saut-longueur'},
    'sautLongueur:2':{indiv:'indiv-saut-longueur',collectif:'groupe-saut-longueur'},
    'sautLongueur:4':{indiv:'indiv-saut-longueur',collectif:'groupe-saut-longueur'},
    'sautLongueur:9':{indiv:'indiv-saut-longueur',collectif:'groupe-saut-longueur'},
    'sautLongueur:11':{indiv:'indiv-saut-longueur',collectif:'groupe-saut-longueur'},
    'cyclisme200:0':{indiv:'indiv-velo-couloir',collectif:'groupe-velo-couloir'},
    'cyclisme200:2':{indiv:'indiv-velo-couloir',collectif:'groupe-velo-couloir'},
    'cyclisme200:4':{indiv:'indiv-velo-couloir',collectif:'groupe-velo-couloir'},
    'cyclisme200:7':{indiv:'indiv-velo-couloir',collectif:'groupe-velo-couloir'},
    'cyclisme200:11':{indiv:'indiv-velo-couloir',collectif:'groupe-velo-couloir'},
    'courseMarchee50:1':{indiv:'indiv-course-portes',collectif:'groupe-course-portes'},
    'courseMarchee50:11':{indiv:'indiv-course-portes',collectif:'groupe-course-portes'},
    'tricycle200:0':{indiv:'indiv-tricycle-couloir',collectif:'groupe-tricycle-couloir'},
    'tricycle200:11':{indiv:'indiv-tricycle-couloir',collectif:'groupe-tricycle-couloir'},
    'sarbacane:0':{indiv:'individuel-sarbacane',collectif:'sarbacane'},
    'sarbacane:1':{indiv:'individuel-sarbacane',collectif:'sarbacane'},
    'sarbacane:2':{indiv:'individuel-sarbacane',collectif:'sarbacane'},
    'sarbacane:3':{indiv:'individuel-sarbacane',collectif:'sarbacane'},
    'sarbacane:4':{indiv:'individuel-sarbacane',collectif:'sarbacane'},
    'sarbacane:5':{indiv:'individuel-sarbacane',collectif:'sarbacane'},
    'sarbacane:6':{indiv:'individuel-sarbacane',collectif:'sarbacane'},
    'sarbacane:7':{indiv:'individuel-sarbacane',collectif:'sarbacane'},
    'sarbacane:8':{indiv:'individuel-sarbacane',collectif:'sarbacane'},
    'sarbacane:9':{indiv:'individuel-sarbacane',collectif:'sarbacane'},
    'vortex:0':{indiv:'individuel-vortex',collectif:'vortex'},
    'vortex:2':{indiv:'individuel-vortex',collectif:'vortex'},
    'vortex:3':{indiv:'individuel-vortex',collectif:'vortex'},
    'vortex:4':{indiv:'individuel-vortex',collectif:'vortex'},
    'vortex:5':{indiv:'individuel-vortex',collectif:'vortex'},
    'vortex:6':{indiv:'individuel-vortex',collectif:'vortex'},
    'vortex:8':{indiv:'individuel-vortex',collectif:'vortex'},
    'courseMarchee50:0':{indiv:'individuel-courseMarchee50',collectif:'courseMarchee50'},
    'courseMarchee50:2':{indiv:'individuel-courseMarchee50',collectif:'courseMarchee50'},
    'courseFauteuil50:0':{indiv:'individuel-course-fauteuil-couloir',collectif:'collectif-course-fauteuil-couloir'}
  };
  // Un collectif montre des jeunes qui pratiquent, et non un seul acteur devant des spectateurs.
  // Ces exemples montrent le geste général : l'organisation propre au jeu reste à suivre.
  const activeGroup={
    'cyclisme200:6':'velo-ligne-v11-collectif-actif',
    'course100:0':'course-reperes-v11-collectif-actif',
    'boccia:1':'boccia-zones-v11-collectif-actif',
    'sautLongueur:5':'saut-elan-v11-collectif-actif',
    'tricycle2400:6':'tricycle-couleurs-v10-collectif-actif',
    'courseFauteuil50:5':'fauteuil-ralentissement-v10-collectif-actif',
    'cyclisme200:9':'velo-circuit-v8-collectif-actif',
    'cyclisme2400:6':'velo-circuit-v8-collectif-actif',
    'cyclisme2400:8':'velo-circuit-v8-collectif-actif',
    'tricycle200:6':'tricycle-ligne-v5-collectif-actif',
    'tricycle200:9':'tricycle-ligne-v5-collectif-actif',
    'course100:11':'course-signal-v5-collectif-actif',
    'course100:12':'course-signal-v5-collectif-actif',
    'courseMarchee50:0':'course-signal-v5-collectif-actif',
    'tricycle2400:1':'tricycle-reperes-collectif-actif',
    'tricycle2400:3':'tricycle-reperes-collectif-actif',
    'tricycle2400:5':'tricycle-reperes-collectif-actif',
    'tricycle2400:8':'tricycle-reperes-collectif-actif',
    'tricycle2400:11':'tricycle-reperes-collectif-actif',
    'tricycle200:7':'tricycle-reperes-collectif-actif',
    'tricycle200:12':'tricycle-reperes-collectif-actif',
    'courseMarchee50:4':'course-couloirs-collectif-actif',
    'courseMarchee50:8':'course-couloirs-collectif-actif',
    'course100:6':'course-couloirs-collectif-actif',
    'sautLongueur:1':'saut-appel-collectif-actif',
    'sautLongueur:3':'saut-appel-collectif-actif',
    'sautLongueur:7':'saut-appel-collectif-actif',
    'sautLongueur:10':'saut-appel-collectif-actif',
    'sautLongueur:12':'saut-appel-collectif-actif',
    'tricycle200:1':'tricycle-signal-collectif-actif',
    'tricycle200:3':'tricycle-signal-collectif-actif',
    'cyclisme200:1':'velo-signal-collectif-actif',
    'cyclisme200:3':'velo-signal-collectif-actif',
    'course100:1':'course-signal-collectif-actif',
    'course100:4':'course-signal-collectif-actif',
    'course100:7':'course-signal-collectif-actif',
    'courseMarchee50:3':'course-signal-collectif-actif',
    'courseMarchee50:5':'course-signal-collectif-actif',
    'courseMarchee50:12':'course-signal-collectif-actif',
    'sarbacane:0':'sarbacane-collectif-actif',
    'sarbacane:1':'sarbacane-collectif-actif',
    'sarbacane:2':'sarbacane-collectif-actif',
    'sarbacane:3':'sarbacane-collectif-actif',
    'sarbacane:4':'sarbacane-collectif-actif',
    'sarbacane:5':'sarbacane-collectif-actif',
    'sarbacane:6':'sarbacane-collectif-actif',
    'sarbacane:7':'sarbacane-collectif-actif',
    'sarbacane:8':'sarbacane-collectif-actif',
    'sarbacane:9':'sarbacane-collectif-actif',
    'sarbacane:10':'sarbacane-collectif-actif',
    'sarbacane:11':'sarbacane-collectif-actif',
    'sarbacane:12':'sarbacane-collectif-actif',
    'boccia:0':'boccia-collectif-actif',
    'boccia:3':'boccia-couloir-collectif-actif',
    'boccia:5':'boccia-zones-collectif-actif',
    'boccia:12':'boccia-zones-collectif-actif',
    'vortex:0':'vortex-couloir-collectif-actif',
    'vortex:2':'vortex-couloir-collectif-actif',
    'vortex:5':'vortex-couloir-collectif-actif',
    'vortex:8':'vortex-couloir-collectif-actif',
    'vortex:9':'vortex-couloir-collectif-actif',
    'vortex:12':'vortex-couloir-collectif-actif',
    'balleLestee:4':'balle-couloir-collectif-actif',
    'sautLongueur:0':'saut-tapis-collectif-actif',
    'sautLongueur:2':'saut-tapis-collectif-actif',
    'sautLongueur:4':'saut-tapis-collectif-actif',
    'sautLongueur:9':'saut-tapis-collectif-actif',
    'sautLongueur:11':'saut-tapis-collectif-actif',
    'cyclisme200:2':'velo-reperes-collectif-actif',
    'cyclisme200:7':'velo-reperes-collectif-actif',
    'cyclisme2400:1':'velo-reperes-collectif-actif',
    'cyclisme2400:3':'velo-reperes-collectif-actif',
    'courseMarchee50:10':'course-repere-collectif-actif',
    'course100:10':'course-repere-collectif-actif',
    'courseFauteuil50:1':'fauteuil-signal-collectif-actif',
    'courseFauteuil50:4':'fauteuil-signal-collectif-actif',
    'courseFauteuil50:9':'fauteuil-signal-collectif-actif',
    'courseFauteuil50:6':'fauteuil-couloir-collectif-actif',
    'courseFauteuil50:8':'fauteuil-couloir-collectif-actif',
    'courseFauteuil50:11':'fauteuil-couloir-collectif-actif',
    'courseFauteuil50:12':'fauteuil-couloir-collectif-actif',
    'tricycle200:0':'tricycle-couloir-collectif-actif',
    'balleLestee:0':'balle-lestee-collectif-actif',
    'balleLestee:2':'balle-lestee-collectif-actif',
    'balleLestee:7':'balle-lestee-collectif-actif',
    'balleLestee:8':'balle-lestee-collectif-actif',
    'balleLestee:9':'balle-lestee-collectif-actif',
    'balleLestee:11':'balle-lestee-collectif-actif',
    'courseMarchee50:2':'course-collective-active',
    'course100:2':'course-collective-active',
    'courseFauteuil50:0':'fauteuil-collectif-actif',
    'cyclisme2400:0':'velo-collectif-actif',
    'cyclisme2400:2':'velo-virage-collectif-actif',
    'cyclisme2400:4':'velo-virage-collectif-actif',
    'cyclisme2400:7':'velo-virage-collectif-actif',
    'cyclisme2400:12':'velo-virage-collectif-actif',
    'tricycle2400:0':'tricycle-collectif-actif',
    'tricycle2400:2':'tricycle-virage-collectif-actif',
    'tricycle2400:4':'tricycle-virage-collectif-actif',
    'tricycle2400:7':'tricycle-virage-collectif-actif',
    'tricycle2400:12':'tricycle-virage-collectif-actif'
  };
  const key=mode==='indiv' ? (map[game.id]||{}).indiv : activeGroup[game.id];
  return key&&typeof YH_ILLUSTRATIONS!=='undefined'&&Object.prototype.hasOwnProperty.call(YH_ILLUSTRATIONS,key)?key:'';
}
function yhGameCardHTML(game,mode){
  if(!game)return ''; const stage=Math.max(0,Math.min(2,Number(game.stage)||0)), image=yhGameImageKey(game,mode);
  return `<div class="card" style="break-inside:avoid;margin:8px 0"><b>🎲 ${escapeHtml(game.nom)}</b><br><b>Objectif :</b> ${escapeHtml((game.tags||[]).map(objLabel).join(', '))}<br><b>Matériel :</b> ${escapeHtml(game.materiel||'—')}<br><b>Consigne :</b> ${escapeHtml(game.consigne||'')}<br><b>Réussite :</b> ${escapeHtml(game.critere||'')}<br><b>Évolution proposée ${stage+1}/3 :</b> ${escapeHtml((game.etapes||[])[stage]||game.evolution||'')}<br><b>Individuel :</b> ${escapeHtml(game.individuel||'')}<br><b>Collectif :</b> ${escapeHtml(game.collectif||'')}<br><b>Sécurité :</b> ${escapeHtml(game.securite||'')}
  ${image?`<div><img src="${YH_ILLUSTRATIONS[image]}" alt="Illustration de ${escapeHtml(game.nom)}" style="width:100%;max-width:280px;height:auto"><div class="muted">Geste principal illustré : les étapes et l’organisation du jeu ne sont pas toutes représentées. Respecter les tours de rôle, les distances et la sécurité indiqués.${image==='indiv-developpe-illustration'?' La perspective masque la prise et la barre : ne pas utiliser ce dessin comme modèle technique de sécurité.':''}</div></div>`:'<div class="muted">Pas encore d’image spécifique pour ce jeu.</div>'}</div>`;
}
function yhRenderProgramGame(s){return s.yhPlannedGame?`<h4>🎲 Jeu proposé — progression (à valider)</h4>${yhGameCardHTML(s.yhPlannedGame,s.mode)}<p class="muted">La progression est une proposition, pas une réussite supposée. Ajuste selon l’observation de l’encadrant. Intègre ce jeu dans le temps prévu ; sa durée n’est pas ajoutée automatiquement.</p>`:'';}
function yhProgramGameEditor(s){
  if(!s.yhPlannedGame)return '';
  const id=escapeHtml(String(s.id));
  return `${yhRenderProgramGame(s)}<label>Changer le jeu ou l'étape de cette séance</label><select id="yh_prog_game_${id}">${yhGamesForDiscipline(s.yhPlannedGame.disc).map(g=>`<option value="${escapeHtml(g.id)}" ${g.id===s.yhPlannedGame.id?'selected':''}>${escapeHtml(g.nom)}</option>`).join('')}</select><select id="yh_prog_stage_${id}">${[0,1,2].map(i=>`<option value="${i}" ${i===s.yhPlannedGame.stage?'selected':''}>Étape ${i+1}</option>`).join('')}</select><button class="btn small secondary" data-session="${id}" onclick="yhChangeProgramGame(this.dataset.session)">Enregistrer le jeu</button>`;
}
function yhChangeProgramGame(id){
  const s=getSeance(id), gameInput=document.getElementById('yh_prog_game_'+id), stageInput=document.getElementById('yh_prog_stage_'+id);
  if(!s||!s.yhPlannedGame||!gameInput||!stageInput)return;
  const game=yhGamesForDiscipline(s.yhPlannedGame.disc).find(x=>x.id===gameInput.value), stage=Number(stageInput.value);
  if(!game||![0,1,2].includes(stage)||!confirm('Modifier le jeu de cette séance uniquement ?'))return;
  s.yhPlannedGame=yhGameSnapshot(game,stage);yhTouchSession(s);saveState();const detail=document.getElementById('det_'+id);if(detail)detail.innerHTML=seanceDetailHTML(id);toast('Jeu de la séance enregistré.','success');
}
function yhReplaceSessionGame(id,idx){
  const s=getSeance(id), st=s && s.plan5Etapes && s.plan5Etapes[idx], sel=document.getElementById('yh_game_'+idx);if(!st||!st.disc||!sel)return;
  const game=yhGamesForDiscipline(st.disc).find(g=>g.id===sel.value);if(!game)return;
  if(!confirm('Remplacer le jeu proposé dans cet atelier ? Les autres consignes restent inchangées.'))return;
  st.yhGame=yhGameSnapshot(game,0);yhTouchSession(s);saveState();yhShow5StepPreviewCard(s);toast('Jeu remplacé.','success');
}
