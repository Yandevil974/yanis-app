precision mediump float;uniform sampler2D uT,uB;uniform float uF,uCut;varying vec2 v;
void main(){vec3 c=texture2D(uT,v).rgb+texture2D(uB,v).rgb*uF;c=mix(c,1.-exp(-c*1.25),.55);float a=max(max(max(c.r,c.g),c.b),texture2D(uT,v).a);gl_FragColor=vec4(c,mix(1.,clamp(a,0.,1.),uCut));}
