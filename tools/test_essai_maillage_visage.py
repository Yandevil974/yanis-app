"""Tests de lecture de photo sans utiliser de visage ou de donnée personnelle."""
import tempfile
import unittest
from pathlib import Path
from PIL import Image
from tools.essai_maillage_visage import load_oriented_rgb, load_canonical_template


class OrientationPhotoTest(unittest.TestCase):
    def test_orientation_exif_est_appliquee(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'synthese.jpg'
            img = Image.new('RGB', (12, 8), 'red')
            exif = Image.Exif()
            exif[274] = 6
            img.save(path, exif=exif)
            self.assertEqual(load_oriented_rgb(path).size, (8, 12))

    def test_image_sans_orientation_est_inchangee(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'synthese.png'
            Image.new('RGB', (12, 8), 'blue').save(path)
            self.assertEqual(load_oriented_rgb(path).size, (12, 8))


class GabaritTest(unittest.TestCase):
    def test_accepte_maillage_canonique_de_taille_attendue(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'gabarit.obj'
            path.write_text('v 0 0 0\n' * 468 + 'f 1/1 2/2 468/3\n', encoding='utf-8')
            vertices, faces = load_canonical_template(path)
            self.assertEqual(vertices.shape, (468, 3))
            self.assertEqual(faces.tolist(), [[0, 1, 467]])

    def test_refuse_indices_hors_limites(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / 'erreur.obj'
            path.write_text('v 0 0 0\n' * 468 + 'f 1 2 469\n', encoding='utf-8')
            with self.assertRaises(ValueError):
                load_canonical_template(path)


if __name__ == '__main__':
    unittest.main()
