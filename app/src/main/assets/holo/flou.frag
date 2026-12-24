precision mediump float;uniform sampler2D uT;uniform vec2 uD;uniform float uS;varying vec2 v;
void main(){vec3 c=vec3(0.);float s=0.;for(int i=-5;i<=5;i++){float f=float(i),w=exp(-f*f/11.);vec3 k=texture2D(uT,v+uD*f).rgb;
 if(uS>0.)k=max(k-uS,0.)*1.5;c+=k*w;s+=w;}gl_FragColor=vec4(c/s,1.);}
