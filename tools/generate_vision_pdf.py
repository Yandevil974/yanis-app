#!/usr/bin/env python3
"""Génère le PDF de suivi à partir de VISION_ET_SUIVI_YANIS.md (reportlab requis)."""
from html import escape
from pathlib import Path
import re

from reportlab.lib import colors
from reportlab.lib.styles import ParagraphStyle, getSampleStyleSheet
from reportlab.lib.units import mm
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.platypus import SimpleDocTemplate, Paragraph

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / "VISION_ET_SUIVI_YANIS.md"
OUTPUT = ROOT / "documents" / "Vision_et_feuille_de_route_YANIS.pdf"
FONT_DIR = Path('/usr/share/fonts/truetype/dejavu')
pdfmetrics.registerFont(TTFont('DejaVu', str(FONT_DIR / 'DejaVuSans.ttf')))
pdfmetrics.registerFont(TTFont('DejaVuBold', str(FONT_DIR / 'DejaVuSans-Bold.ttf')))
pdfmetrics.registerFontFamily('DejaVu', normal='DejaVu', bold='DejaVuBold', italic='DejaVu', boldItalic='DejaVuBold')

styles = getSampleStyleSheet()
body = ParagraphStyle('YanisBody', parent=styles['Normal'], fontName='DejaVu', fontSize=9,
                      leading=13.3, spaceAfter=5, textColor=colors.HexColor('#263442'), splitLongWords=True)
title = ParagraphStyle('YanisTitle', parent=body, fontName='DejaVuBold', fontSize=19,
                       leading=25, spaceAfter=13, textColor=colors.HexColor('#076578'))
h1 = ParagraphStyle('YanisHeading', parent=body, fontName='DejaVuBold', fontSize=13,
                    leading=18, spaceBefore=12, spaceAfter=7, textColor=colors.HexColor('#076578'), keepWithNext=True)
h2 = ParagraphStyle('YanisSubheading', parent=body, fontName='DejaVuBold', fontSize=10.5,
                    leading=15, spaceBefore=7, spaceAfter=4, keepWithNext=True)
bullet = ParagraphStyle('YanisBullet', parent=body, leftIndent=12, firstLineIndent=-9, spaceAfter=4)


def markup(text: str) -> str:
    text = escape(text)
    text = re.sub(r'\*\*(.+?)\*\*', r'<b>\1</b>', text)
    return re.sub(r'`(.+?)`', r'\1', text)


def footer(canvas, doc):
    canvas.saveState()
    canvas.setStrokeColor(colors.HexColor('#b6d8dd'))
    canvas.line(18 * mm, 16 * mm, 192 * mm, 16 * mm)
    canvas.setFont('DejaVu', 7.5)
    canvas.setFillColor(colors.HexColor('#526771'))
    canvas.drawString(18 * mm, 11 * mm, 'YANIS — vision et suivi du projet')
    canvas.drawRightString(192 * mm, 11 * mm, str(doc.page))
    canvas.restoreState()


story = []
for raw in SOURCE.read_text(encoding='utf-8').splitlines():
    line = raw.strip()
    if not line:
        continue
    if line.startswith('# '):
        story.append(Paragraph(markup(line[2:]), title))
    elif line.startswith('## '):
        story.append(Paragraph(markup(line[3:]), h1))
    elif line.startswith('### '):
        story.append(Paragraph(markup(line[4:]), h2))
    elif line.startswith('- '):
        story.append(Paragraph('• ' + markup(line[2:]), bullet))
    elif re.match(r'^\d+\. ', line):
        story.append(Paragraph(markup(line), bullet))
    else:
        story.append(Paragraph(markup(line), body))

doc = SimpleDocTemplate(str(OUTPUT), pagesize=(210 * mm, 297 * mm),
                        leftMargin=18 * mm, rightMargin=18 * mm,
                        topMargin=18 * mm, bottomMargin=22 * mm,
                        title='YANIS — vision et suivi du projet', author='YANIS')
doc.build(story, onFirstPage=footer, onLaterPages=footer)
print(f'PDF créé : {OUTPUT}')
