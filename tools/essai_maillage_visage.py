#!/usr/bin/env python3
"""Essai de surface faciale depuis une photo, PAS un personnage 3D animé.

Les fichiers image, modèle MediaPipe et résultat sont fournis explicitement :
rien n'est téléchargé et aucune photo n'est ajoutée au dépôt par cet outil.
Prérequis : mediapipe 0.10.21, numpy < 2, scipy, trimesh, Pillow et un
face_landmarker.task compatible. Le GLB contient une texture issue de l'image :
il doit être traité comme une donnée personnelle et ne pas être publié sans avis.
"""
import argparse
from pathlib import Path
import numpy as np
from PIL import Image, ImageOps
from scipy.spatial import Delaunay
import trimesh
import mediapipe as mp
from mediapipe.tasks import python
from mediapipe.tasks.python import vision


def load_oriented_rgb(path):
    """Respecte la rotation EXIF, fréquente sur les photos de téléphone."""
    with Image.open(path) as image:
        return ImageOps.exif_transpose(image).convert('RGB')


def load_canonical_template(path):
    """Lit uniquement sommets et triangles du gabarit facial MediaPipe à 468 points."""
    vertices, faces = [], []
    for line in Path(path).read_text(encoding='utf-8').splitlines():
        fields = line.split()
        if not fields:
            continue
        if fields[0] == 'v' and len(fields) == 4:
            vertices.append([float(value) for value in fields[1:]])
        elif fields[0] == 'f' and len(fields) == 4:
            indices = [int(value.split('/')[0]) - 1 for value in fields[1:]]
            faces.append(indices)
    vertices = np.asarray(vertices, dtype=float)
    faces = np.asarray(faces, dtype=int)
    if (vertices.shape != (468, 3) or not np.isfinite(vertices).all()
            or faces.ndim != 2 or faces.shape[1:] != (3,) or len(faces) == 0
            or np.any(faces < 0) or np.any(faces >= 468)):
        raise ValueError('Gabarit facial incompatible : 468 sommets et triangles valides requis.')
    return vertices, faces


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--photo', required=True, help='Image locale de référence')
    parser.add_argument('--detecteur', required=True, help='Chemin local du fichier face_landmarker.task')
    parser.add_argument('--sortie', required=True, help='GLB expérimental à créer')
    parser.add_argument('--gabarit', help='OBJ canonique MediaPipe facultatif, 468 sommets ; pas une tête personnalisée')
    args = parser.parse_args()
    img = load_oriented_rgb(args.photo)
    width, height = img.size
    options = vision.FaceLandmarkerOptions(
        base_options=python.BaseOptions(model_asset_path=args.detecteur),
        running_mode=vision.RunningMode.IMAGE,
    )
    with vision.FaceLandmarker.create_from_options(options) as detector:
        result = detector.detect(mp.Image(image_format=mp.ImageFormat.SRGB, data=np.asarray(img)))
    if len(result.face_landmarks) != 1:
        raise SystemExit('Aucun visage unique détecté : aucun fichier créé.')
    points = np.array([[v.x, v.y, v.z] for v in result.face_landmarks[0][:468]])
    if points.shape != (468, 3) or not np.isfinite(points).all():
        raise SystemExit('Repères incomplets : aucun fichier créé.')
    xmin = max(0, int(points[:, 0].min() * width) - 10)
    xmax = min(width, int(points[:, 0].max() * width) + 10)
    ymin = max(0, int(points[:, 1].min() * height) - 10)
    ymax = min(height, int(points[:, 1].max() * height) + 10)
    if xmin >= xmax or ymin >= ymax:
        raise SystemExit('Repères hors image : aucun fichier créé.')
    uvs = points[:, :2].copy()
    uvs[:, 0] = (uvs[:, 0] * width - xmin) / (xmax - xmin)
    uvs[:, 1] = 1 - (uvs[:, 1] * height - ymin) / (ymax - ymin)
    if args.gabarit:
        # Le volume est celui d'un gabarit générique ; il n'est pas reconstruit de la photo.
        vertices, faces = load_canonical_template(args.gabarit)
    else:
        vertices = np.column_stack(((points[:, 0] - .5) * width / height,
                                    .5 - points[:, 1], -points[:, 2] * width / height * .15))
        faces = Delaunay(points[:, :2]).simplices.copy()
        for face in faces:
            a, b, c = vertices[face, :2]
            if np.cross(b - a, c - a) < 0:
                face[1], face[2] = face[2], face[1]
    visual = trimesh.visual.texture.TextureVisuals(uv=uvs, image=img.crop((xmin, ymin, xmax, ymax)))
    mesh = trimesh.Trimesh(vertices=vertices, faces=faces, visual=visual, process=False)
    mesh.export(args.sortie)
    print(f'Surface expérimentale : {len(vertices)} points, {len(faces)} triangles.')
    print('Attention : ni tête complète, ni visage animé, ni ressemblance garantie.')


if __name__ == '__main__':
    main()
