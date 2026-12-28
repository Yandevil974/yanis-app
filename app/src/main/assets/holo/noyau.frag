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

vec3 nc,v5,v3,ve;
// Coque en 92 plaques (12 pentagones, 80 hexagones). x : distance au joint, yzw : centre de la plaque
vec4 shell(vec3 p){
  float sx[5];float sy[5];float re[5];
  for(int i=0;i<5;i++){
    sx[i]=p.x<0.?-1.:1.;sy[i]=p.y<0.?-1.:1.;p.xy=abs(p.xy);
    float t=min(0.,dot(p,nc));re[i]=t<0.?1.:0.;p-=2.*t*nc;
  }
  float a=dot(p,v5),b=dot(p,v3),c=dot(p,ve);
  // les voisines du même type passent par les plans de symétrie
  vec3 q=v5;float m=a;float s=-2.;
  if(b>m){s=m;m=b;q=v3;}else s=max(s,b);
  if(c>m){s=m;m=c;q=ve;}else s=max(s,c);
  vec3 m1=ve*vec3(-1,1,1),m2=ve*vec3(1,-1,1),m3=ve-2.*dot(ve,nc)*nc;
  float o=-2.;
  if(length(m1-q)>.01)o=max(o,dot(p,m1));if(length(m2-q)>.01)o=max(o,dot(p,m2));if(length(m3-q)>.01)o=max(o,dot(p,m3));
  s=max(s,o);
  for(int i=4;i>=0;i--){if(re[i]>.5)q-=2.*dot(q,nc)*nc;q.xy*=vec2(sx[i],sy[i]);}
  return vec4(m-s,q);
}
vec3 spin(vec3 n,float a){n.yz=rot(.36+uTilt.y*.5)*n.yz;n.xz=rot(a+uTilt.x*.7)*n.xz;return n;}
void main(){
  float cp=cos(PI/5.),sp=sqrt(.75-cp*cp);
  nc=vec3(-.5,-cp,sp);v5=normalize(vec3(sp,0,.5));v3=normalize(vec3(0,sp,cp));ve=normalize(mix(v5,vec3(0,0,.8507),.6667));
  float sc=min(uSize.x,uSize.y*.6);
  vec2 p=(gl_FragCoord.xy*2.-uSize)/sc;float asp=uSize.y/sc;
  vec2 q=p-vec2(0.,.24+.012*sin(uTime*.8));
  float gl=step(.985,h1(floor(uTime*9.)))*step(abs(fract(q.y*3.+uTime)-.5),.06);q.x+=gl*.05;
  vec3 C=uColor,W=vec3(1.),A=mix(C,vec3(.35,.75,1.),.45);
  vec3 col=vec3(0.);
  float r=length(q),a=atan(q.y,q.x),wk=smoothstep(0.,1.,uWake);
  float R=.47*(.55+.45*smoothstep(.1,.6,uWake))+uLevel*.012*sin(uTime*9.);

  // --- atmosphère
  col+=C*exp(-r*2.6)*.10*(1.+uLevel);
  // --- coque
  if(r<R){
    float z=sqrt(R*R-r*r);vec3 f=vec3(q,z)/R,b=vec3(q,-z)/R;
    float fr=pow(1.-z/R,2.2);
    vec4 k=shell(spin(b,uPhase*.35));
    col+=A*smoothstep(.022,.0,k.x)*.20;
    k=shell(spin(f,uPhase*.35));
    float id=h1(dot(k.yzw,vec3(17.1,31.7,53.3)));
    float joint=smoothstep(.016,.002,k.x),biseau=smoothstep(.05,.016,k.x)*(1.-joint);
    // plaques : onde partant du bas en parole, balayage en réflexion, réaction diffuse en écoute
    float w=pow(.5+.5*sin(k.z*7.-uTime*6.),6.)*uMode.w*uLevel*1.5;
    w+=step(.72,fract(id*7.+floor(uTime*3.+id*5.)*.37))*uMode.z*.85;
    w+=step(.8-uLevel*.55,id)*uMode.y*(.2+uLevel);
    w+=pow(max(0.,sin(uTime*.6+id*TAU)),12.)*.35;
    float ouvert=smoothstep(id*.6+.25,id*.6+.4,uWake);
    float spec=pow(max(0.,dot(f,normalize(vec3(-.45,.7,.6)))),18.);
    col+=ouvert*(C*w*.42*(.4+.6*smoothstep(0.,.09,k.x))+A*biseau*(.10+w*.5)+mix(C,W,.35)*joint*(.55+w)+W*spec*.20*(1.-joint));
    col+=C*fr*.95+W*pow(1.-z/R,7.)*.5;
    // --- seconde sphère, en sens inverse
    float R2=R*.66;
    if(r<R2){vec3 g=vec3(q,sqrt(R2*R2-r*r))/R2;g=spin(g,-uPhase*.9);
      float lon=atan(g.x,g.z)/TAU*16.,lat=asin(clamp(g.y,-1.,1.))/PI*10.;
      vec2 e=abs(fract(vec2(lon,lat))-.5);float cell=h2(floor(vec2(lon,lat))+floor(uTime*2.));
      col+=C*(smoothstep(.45,.5,max(e.x*step(abs(g.y),.95),e.y))*.30+step(.86,cell)*step(max(e.x,e.y),.36)*.30);
      col+=C*pow(1.-sqrt(1.-r*r/(R2*R2)),2.)*.35;}
    // --- cœur de plasma et filaments
    vec2 u=q*rot(uPhase*.4);float n=fbm(u*9.+vec2(uTime*.7,-uTime*.5)),rc=r/(R*(.26+uLevel*.12)*(.8+.4*n));
    col+=mix(C,W,exp(-rc*rc*1.8))*exp(-rc*rc*1.3)*(.75+uLevel*.5);
    col+=C*exp(-r*11.)*.32*(1.+uLevel);
    for(int i=0;i<6;i++){float fi=float(i),an=fi*TAU/6.+uPhase*.6+sin(uTime*.7+fi)*.5;
      vec2 e=rot(an)*q;float j=(fbm(vec2(e.x*9.-uTime*3.,fi*7.+uTime*.8))-.47)*.30*smoothstep(0.,.18,e.x);
      float d=abs(e.y-j);col+=mix(C,W,.4)*line(d,.0016)*step(0.,e.x)*smoothstep(R,R*.75,r)*(.10+.75*band(fi+2.)+uMode.z*.22);}
  }
  // --- contour vivant
  float ond=R+.008+uLevel*.030*(sin(a*6.+uTime*5.)*sin(a*3.-uTime*2.)+.5*sin(a*17.-uTime*9.));
  col+=mix(C,W,.3)*line(abs(r-ond),.0022)*(.45+uLevel*.6);
  col+=C*exp(-max(r-R,0.)*13.)*.20*step(R,r);

  // --- trois anneaux gyroscopiques en vraie 3D : gradués, avec satellite, masqués derrière la sphère
  for(int i=0;i<3;i++){
    float fi=float(i),dir=i==1?-1.:1.;
    vec3 N=vec3(0,0,1);
    N.yz=rot(1.18+.10*sin(uTime*.4+fi)+uTilt.y*.4)*N.yz;N.xy=rot(fi*TAU/6.+.3+uPhase*.13*dir+uTilt.x*.3)*N.xy;
    vec3 U=normalize(cross(N,vec3(.13,.2,1.))),V=cross(N,U);
    float z=-(dot(N.xy,q))/N.z;vec3 P=vec3(q,z);
    float rr=length(P),RR=(.66+fi*.075)*mix(1.5,1.,smoothstep(.2,.8,uWake)),ang=atan(dot(P,V),dot(P,U));
    float px=max(abs(N.z)+.25*(1.-abs(N.z)),.3);
    float d=abs(rr-RR),cache=(z<0.&&r<R)?.12:1.,prof=.55+.45*smoothstep(-.6,.6,z);
    float t=fract(ang/TAU*(72.)+uPhase*dir*1.4),lg=step(.5,fract(floor(ang/TAU*72.+uPhase*dir*1.4)/6.)*1.18);
    float segm=step(.18,fract(ang/TAU*3.+uPhase*.25*dir+fi*.2));
    float v=line(d*px,.0018)*.55*segm;
    v+=smoothstep(.030+.012*lg,.026+.012*lg,d)*smoothstep(.32,.22,abs(t-.5))*(.16+.20*lg+band(floor(ang/TAU*72.)+fi*80.)*.8);
    v+=line(abs(rr-RR-.045)*px,.0011)*.30;
    float sa=mod(ang-uPhase*1.7*dir-fi*2.1+PI,TAU)-PI;
    v+=exp(-(sa*sa*300.*RR*RR+d*d*900.))*2.4+exp(-max(-sa*dir,0.)*2.6)*step(sa*dir,0.)*line(d*px,.004)*.55;
    col+=mix(C,W,.18)*v*cache*prof*smoothstep(.15,.6,uWake);
  }
  // --- cadran fixe : spectre de la voix
  float n=180.,k=floor(a/TAU*n),cx=abs(fract(a/TAU*n)-.5),am=.012+.095*band(min(abs(k+.5),n)+3.);
  float rad=.885;col+=C*step(cx,.20)*smoothstep(rad-.004,rad,r)*smoothstep(rad+am+.004,rad+am,r)*(.30+uLevel*.9);
  col+=C*line(abs(r-.868),.0009)*.32*step(.08,abs(fract(a/TAU*4.+.125)-.5));

  // --- socle projecteur (absent quand le noyau sort du cercle de la photo)
  if(uCut<.5){
  float by=-.98;vec2 e=vec2(p.x,(p.y-by)*4.4);float br=length(e),ba=atan(e.y,e.x);
  for(int i=0;i<4;i++){float fi=float(i),rb=.17+fi*.105,sg=step(.12+.1*fi,fract(ba/TAU*(3.+fi)+uPhase*(.2+.1*fi)*(mod(fi,2.)<.5?1.:-1.)));
    col+=mix(C,W,.2)*line(abs(br-rb),.0045)*(.42-.05*fi)*sg;}
  col+=C*smoothstep(.565,.55,br)*smoothstep(.51,.525,br)*step(.5,fract(ba/TAU*60.+uPhase))*.55;
  col+=mix(C,W,.6)*exp(-br*br*42.)*(.9+uLevel);
  float ph=fract(uTime*.45);col+=C*line(abs(br-ph*.7),.006)*(1.-ph)*.35;
  // sol
  col+=C*exp(-br*1.9)*.10*step(p.y,by+.12);
  // faisceau et particules montantes
  float hh=clamp((p.y-by)/(.24-by),0.,1.),lar=mix(.13,.36,hh),in1=step(by,p.y)*smoothstep(lar,lar*.55,abs(p.x));
  col+=C*in1*pow(1.-hh,1.5)*(.16+.10*noise(vec2(p.x*22.,p.y*3.-uTime*1.2)))*(1.+uLevel);
  for(int l=0;l<2;l++){float fl=float(l);vec2 g=vec2(p.x*(16.+fl*9.),p.y*(5.+fl*3.)-uTime*(.7+fl*.5));vec2 gi=floor(g);
    float rn=h2(gi+fl*31.);vec2 gf=(fract(g)-vec2(.2+.6*h1(rn*91.),.5))*vec2(1.,1.4);
    col+=mix(C,W,.4)*step(.80,rn)*exp(-dot(gf,gf)*60.)*in1*(1.-hh*.8)*1.1;}
  }
  // --- finition
  col*=.90+.10*sin(gl_FragCoord.y*1.5-uTime*6.);
  col*=mix(.15,1.,wk);
  float edge=smoothstep(asp,asp*.72,abs(p.y));col*=mix(.4,1.,edge);
  gl_FragColor=vec4(col,1.-uCut);
}
