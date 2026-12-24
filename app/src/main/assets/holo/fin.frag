precision mediump float;uniform sampler2D uT,uB;uniform float uF;varying vec2 v;
void main(){vec3 c=texture2D(uT,v).rgb+texture2D(uB,v).rgb*uF;c=mix(c,1.-exp(-c*1.25),.55);gl_FragColor=vec4(c,1.);}
