precision highp float;
uniform vec2 uSize,uTilt; uniform float uTime,uPhase,uLevel,uWake,uCut; uniform vec4 uMode; uniform vec3 uColor;
#define PI 3.14159265
#define TAU 6.2831853
float h1(float n){return fract(sin(n*12.9898)*43758.5453);}
float h2(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float noise(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h2(i),h2(i+vec2(1,0)),f.x),mix(h2(i+vec2(0,1)),h2(i+vec2(1,1)),f.x),f.y);}
float fbm(vec2 p){float v=0.,a=.5;for(int i=0;i<4;i++){v+=a*noise(p);p=mat2(1.6,1.2,-1.2,1.6)*p;a*=.5;}return v;}
mat2 rot(float a){float c=cos(a),s=sin(a);return mat2(c,-s,s,c);}
float line(float d,float w){return w/(d+w*.6);}
// Niveau simulé d'une bande de fréquence
float band(float i){return uLevel*(.25+.75*abs(sin(uTime*(3.+h1(i)*7.)+h1(i+9.)*TAU)));}

uniform sampler2D uImg,uMap;
// position écran -> photo (0..1, y vers le bas), cadrage couvrant
vec2 toImg(vec2 f){vec2 s=uSize;float z=max(s.x/864.,s.y/1152.);z=min(z,s.x/600.);vec2 c=(f-s*.5)/z;c.y=-c.y;
  float reste=max(0.,1152.-s.y/z);return vec2(c.x/864.+.5,.5+(c.y-reste*.12)/1152.);}
void main(){
  vec2 uv=toImg(gl_FragCoord.xy),u0=uv;
  // relief : la profondeur décale la photo quand on penche le téléphone
  vec2 t=vec2(uTilt.x,-uTilt.y)*vec2(.030,.018);
  for(int i=0;i<3;i++)uv=u0+t*(texture2D(uMap,uv).g-.38);
  float m0=texture2D(uMap,uv).r;
  uv.y-=.0016*sin(uTime*1.1)*m0; // respiration
  float b0=floor(uv.y*46.),gt=step(.95-uMode.z*.05,h1(floor(uTime*8.)+1.))*step(.86,h1(b0+floor(uTime*16.)));
  uv.x+=gt*m0*(h1(b0+.3)-.5)*.05;
  vec3 M=texture2D(uMap,uv).rgb;float m=M.r;
  vec3 P=texture2D(uImg,uv).rgb;P=mix(P,vec3(P.r,texture2D(uImg,uv+vec2(.0025*(1.+gt*3.),0.)).g,texture2D(uImg,uv-vec2(.0025*(1.+gt*3.),0.)).b),m*.6);
  vec2 px=uv*vec2(864.,1152.);
  vec3 C=uColor,W=vec3(1.);
  // --- teinte de l'état : seulement là où la photo est déjà lumineuse et bleue
  float lum=dot(P,vec3(.3,.59,.11)),bleu=smoothstep(.06,.34,P.b-P.r*.9);
  float neon=smoothstep(.55,.95,P.b)*smoothstep(.10,.34,P.b-P.r);
  vec3 T=mix(C*lum*1.45,W,smoothstep(.72,1.,lum)*.7);
  float force=(1.-uMode.x*.8-uMode.y*.8)*mix(.42,1.,smoothstep(.4,.8,P.b));
  vec3 col=mix(P,T,bleu*force*(.55+.45*m));
  col*=mix(1.,m,uCut); // découpe : sans le décor de la salle
  col+=C*neon*(.04+uLevel*.42)*(.4+.6*m)*mix(1.,m,uCut);
  // éclairage du décor par l'hologramme
  float dist=length((px-vec2(432.,600.))/vec2(430.,560.));
  col*=mix(1.,.80+.32*uLevel+.12*sin(uTime*.7),1.-m);
  col+=C*(1.-m)*exp(-dist*2.6)*(.04+.12*uLevel)*(1.-uCut);
  // --- réveil : tracé filaire, puis la matière se remplit de bas en haut
  float front=mix(1010.,60.,smoothstep(.18,.95,uWake)),aEcrire=step(px.y,front)*m;
  vec3 plan=C*(M.b*1.15*smoothstep(.0,.35,uWake-(1.-px.y/1152.)*.25)+.035)+C*.10*step(.5,fract(px.y/6.));
  col=mix(col,plan+P*.06,aEcrire*step(uWake,.999));
  col+=mix(C,W,.6)*exp(-abs(px.y-front)*.10)*m*step(uWake,.97)*1.5;
  // --- lignes de scan
  col*=1.-m*.10*(.5+.5*sin(px.y*2.4-uTime*5.));
  float sy=mod(uTime*(150.+uMode.z*420.),1500.)-200.;
  float sc=exp(-abs(px.y-sy)*.05);col+=C*m*sc*(.16+M.b*.9);
  // contours qui s'allument
  col+=C*M.b*m*(uMode.z*(.25+.55*step(.55,noise(vec2(px.x*.03,px.y*.03-uTime*2.5))))+uLevel*.12);
  // --- emblème : battement
  vec2 em=(px-vec2(388.,496.))/vec2(46.,46.);float ee=exp(-dot(em,em)*1.1);
  float bat=pow(.5+.5*sin(uTime*(1.6+uMode.z*4.)),4.);
  col+=mix(C,W,.35)*ee*(lum*1.1+.12)*(.15*bat+uLevel*.95);
  // --- la voix : petits traits en face de la bouche
  vec2 bo=px-vec2(429.,308.);float bm=smoothstep(50.,40.,abs(bo.x))*smoothstep(22.,17.,abs(bo.y));
  float bi=floor(bo.x/6.),bh=1.8+17.*band(abs(bi)+.7)*smoothstep(8.,1.,abs(bi))*(uMode.y*.7+uMode.w);
  float bar=step(abs(fract(bo.x/6.)-.5),.27)*smoothstep(bh+1.5,bh,abs(bo.y));
  col+=mix(C,W,.55)*bar*bm*(uMode.y+uMode.w)*(.75+uLevel*.7);
  vec2 vi=px-vec2(432.,268.);float vm=smoothstep(74.,46.,abs(vi.x))*smoothstep(44.,30.,abs(vi.y));
  // réflexion : cercle qui cherche dans la visière
  float rv=length(vi),av=atan(vi.y,vi.x);
  col+=mix(C,W,.3)*uMode.z*vm*1.2*(smoothstep(2.6,.6,abs(rv-24.))*step(.35,fract(av/TAU*3.-uTime*.8))+smoothstep(2.,.5,abs(rv-14.))*step(.5,fract(av/TAU*2.+uTime*1.3)));
  // --- anneaux de données autour du corps : devant, puis cachés derrière lui
  for(int i=0;i<3;i++){float fi=float(i),dir=i==1?-1.:1.;
    vec2 c=vec2(432.,mix(1000.,i==0?345.:i==1?600.:790.,smoothstep(.3,.95,uWake))+6.*sin(uTime*.8+fi*2.));
    float rx=i==0?205.:i==1?330.:255.,ay=.17+.02*sin(uTime*.5+fi)+uTilt.y*.05;
    float ex=(px.x-c.x)/rx,on=i==1?(.55*uMode.y+uMode.z+uMode.w*.85+.18*uMode.x):(uMode.z*.95+uMode.w*.45*uLevel);
    if(abs(ex)<1.)for(int f=0;f<2;f++){float av2=float(f),sg=f==1?1.:-1.,an=acos(ex)*sg;
      float vis=mix(1.-m,1.,av2),pf=mix(.45,1.,av2),pos=an/TAU*90.+uPhase*2.2*dir,id=floor(pos),tx=fract(pos);
      float ky=px.y-(c.y+(px.x-c.x)*.05*dir+sg*rx*ay*sqrt(1.-ex*ex)),haut=8.+18.*band(id+fi*50.);
      float code=step(.45,h1(id+fi*100.))*step(abs(tx-.5),.30);
      float v=code*smoothstep(haut*.5+1.,haut*.5,abs(ky))*.6+smoothstep(2.2,.5,abs(ky-17.))*.5+smoothstep(1.6,.4,abs(ky+17.))*.25;
      col+=mix(C,W,.2)*v*vis*pf*on*smoothstep(1.,.93,abs(ex))*smoothstep(.5,1.,uWake);}}
  // --- socle : couronne en rotation et onde
  vec2 so=(px-vec2(430.,996.))/vec2(1.,.187);float sr=length(so),sa=atan(so.y,so.x),dv=(1.-m*.85)*(1.-uCut);
  col+=C*dv*(smoothstep(5.,1.,abs(sr-186.))*step(.3,fract(sa/TAU*5.+uPhase*.5))*.7+smoothstep(12.,9.,abs(sr-160.))*step(.5,fract(sa/TAU*56.-uPhase*1.5))*.45);
  float ph=fract(uTime*.5);col+=C*dv*smoothstep(16.,0.,abs(sr-60.-ph*330.))*(1.-ph)*(.25+uLevel*.6);
  col+=mix(C,W,.5)*exp(-sr*sr/5200.)*(.04+uLevel*.22)*(1.-uCut);
  // --- faisceau et poussière lumineuse
  float hh=clamp((1000.-px.y)/900.,0.,1.),fa=smoothstep(330.,60.,abs(px.x-432.)-hh*70.)*step(px.y,1000.);
  col+=C*fa*(1.-hh)*(.03+.06*noise(vec2(px.x*.035,px.y*.006+uTime*.7)))*(1.+uLevel);
  for(int l=0;l<2;l++){float fl=float(l);vec2 g=vec2(px.x/(34.-fl*13.),px.y/(110.-fl*40.)+uTime*(.45+fl*.4)+uPhase*.2);vec2 gi=floor(g);
    float rn=h2(gi+fl*17.);vec2 gf=(fract(g)-vec2(.2+.6*h1(rn*77.),.5))*vec2(1.,2.6);
    col+=mix(C,W,.45)*step(.84,rn)*exp(-dot(gf,gf)*80.)*fa*(1.-hh*.7);}
  col*=mix(.35,1.,smoothstep(0.,.25,uWake+.02));
  vec2 vg=gl_FragCoord.xy/uSize-.5;col*=1.-dot(vg,vg)*.55;
  // hors photo : fondu au noir
  col*=smoothstep(0.,.04,u0.y)*smoothstep(1.02,.94,u0.y)*smoothstep(-.01,.05,u0.x)*smoothstep(1.01,.95,u0.x);
  gl_FragColor=vec4(col,mix(1.,m*smoothstep(0.,.25,uWake+.02),uCut));
}
