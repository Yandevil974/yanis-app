import argparse
import imageio.v2 as imageio
import numpy as np

parser = argparse.ArgumentParser()
parser.add_argument("--dore", action="store_true", help="Version plus dorée de l'aperçu")
parser.add_argument("--traits", action="store_true", help="Inclure les petits traits lumineux à droite du cœur doré")
parser.add_argument("--reveil", action="store_true", help="Repos tamisé puis allumage du cœur, scénario simulé")
args = parser.parse_args()
if args.reveil and not (args.dore and args.traits):
 parser.error("--reveil nécessite --dore --traits")
if args.traits and not args.dore:
 parser.error("--traits nécessite --dore")
src='apercus/hologramme-scene/essai-boucle-en-vol.mp4'
out=('apercus/hologramme-coeur-jaune/apercu-reveil-simule.mp4' if args.reveil
     else 'apercus/hologramme-coeur-jaune/apercu-assis-coeur-dore-traits.mp4' if args.traits
     else 'apercus/hologramme-coeur-jaune/apercu-assis-coeur-dore.mp4' if args.dore
     else 'apercus/hologramme-coeur-jaune/apercu-assis-coeur-jaune.mp4')
r=imageio.get_reader(src, 'ffmpeg')
w=imageio.get_writer(out, fps=25, codec='libx264', quality=8, macro_block_size=None, ffmpeg_params=['-pix_fmt','yuv420p','-movflags','+faststart'])
y,x=np.mgrid[0:640,0:360]
for frame in range(19*25, int(21.48*25)):
 t=frame/25
 im=r.get_data(frame).astype(np.float32)
 # Repère manuel sur ce seul plan assis ; interpolation, aucun suivi automatique.
 cx=np.interp(t,[19,20,21,21.48],[207,207,204,204]);cy=np.interp(t,[19,20,21,21.48],[290,290,288,288])
 dist=((x-cx)/27)**2+((y-cy)/30)**2
 region=np.clip((1.0-dist)*2.4,0,1)
 if args.traits:
  # Bande suivant les pointillés montants à droite, sur ce plan uniquement.
  # Les limites douces préservent le reste des éléments bleus de l'armure.
  ax, ay = cx+12, cy-13
  bx, by = cx+50, cy-35
  fraction=np.clip(((x-ax)*(bx-ax)+(y-ay)*(by-ay))/((bx-ax)**2+(by-ay)**2),0,1)
  distance=np.sqrt((x-(ax+fraction*(bx-ax)))**2+(y-(ay+fraction*(by-ay)))**2)
  band=np.clip((6.0-distance)/2.0,0,1)
  region=np.maximum(region,band)
 red,green,blue=im[:,:,0],im[:,:,1],im[:,:,2]
 cyan=np.clip((np.minimum(green,blue)-red-8)/55,0,1)*np.clip((green+blue-80)/150,0,1)
 fade=min(1.,(t-19)/0.45,(21.48-t)/0.45);fade=max(0.,fade)
 lum=np.maximum(green,blue)
 if args.reveil:
  # Repos : neutralisation des reflets cyan ciblés. L'allumage est un
  # scénario précomposé, et non une détection de voix ou de mouvement.
  glow=np.clip((t-20.65)/0.45,0,1)
  dormant=np.stack([lum*0.32,lum*0.28,lum*0.22],axis=2)
  mask=(region*cyan*0.96)[:,:,None]
 else:
  mask=(region*cyan*fade*0.96)[:,:,None]
 if args.dore:
  gold=np.stack([np.minimum(255,lum*1.14),np.minimum(255,lum*0.88),lum*0.22],axis=2)
 else:
  gold=np.stack([np.minimum(255,lum*1.14),np.minimum(255,lum*1.06),lum*0.12],axis=2)
 if args.reveil:
  gold=dormant*(1-glow)+gold*glow
 im=np.clip(im*(1-mask)+gold*mask,0,255).astype(np.uint8)
 w.append_data(im)
w.close();r.close()
