package com.yanis.arc.analysis

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

enum class TagKind { MAX, MIN, NORMAL, UNREADABLE }

/** Ce qu'on dessine sur une ligne du tableau vue par la caméra. */
data class RowTag(val row: OcrRow, val kind: TagKind, val label: String)

data class BarcodeHit(val value: String, val left: Int, val top: Int, val right: Int, val bottom: Int)

/** Résultat d'une lecture de la caméra : analyse, étiquettes par ligne, codes lus. */
data class ArRead(val analysis: Analysis, val tags: List<RowTag>, val barcodes: List<BarcodeHit>) {
    val isEmpty: Boolean get() = analysis.readings.isEmpty() && analysis.unreadable.isEmpty() && barcodes.isEmpty()
}

object ArReader {
    /** Calcul pur : à partir des lignes lues (avec leur position), prépare les étiquettes et l'analyse. */
    fun build(rows: List<OcrRow>, barcodes: List<BarcodeHit>): ArRead {
        val parsed = DataAnalysis.parseLines(rows.map { it.text })
        val a = DataAnalysis.analyze(parsed.readings, parsed.unreadable, ordered = false)
        val tags = ArrayList<RowTag>()
        fun rowOf(source: String): OcrRow? = source.removePrefix("ligne ").toIntOrNull()?.let { rows.getOrNull(it - 1) }
        val stats = a.stats
        for (r in parsed.readings) {
            val row = rowOf(r.source) ?: continue
            val kind = when {
                stats == null || stats.count < 2 -> TagKind.NORMAL
                r.source == stats.maxSource -> TagKind.MAX
                r.source == stats.minSource -> TagKind.MIN
                else -> TagKind.NORMAL
            }
            val label = DataAnalysis.fmt(r.value) + when (kind) { TagKind.MAX -> " · max"; TagKind.MIN -> " · min"; else -> "" }
            tags.add(RowTag(row, kind, label))
        }
        for (u in parsed.unreadable) rowOf(u.source)?.let { tags.add(RowTag(it, TagKind.UNREADABLE, "illisible")) }
        return ArRead(a, tags, barcodes)
    }

    /** Lit le texte et les codes d'une image, dans le téléphone (sans réseau). Le résultat arrive sur le fil principal. */
    fun recognize(bitmap: Bitmap, onDone: (ArRead?) -> Unit) {
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val textClient = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val codeClient = BarcodeScanning.getClient()
            textClient.process(image)
                .addOnSuccessListener { text ->
                    val pieces = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
                        line.boundingBox?.let { b -> OcrPiece(line.text, b.left, b.top, b.bottom, b.right) }
                    }
                    val rows = OcrRows.groupRows(pieces)
                    textClient.close()
                    codeClient.process(image)
                        .addOnSuccessListener { codes ->
                            val hits = codes.mapNotNull { c ->
                                val v = c.rawValue ?: return@mapNotNull null
                                c.boundingBox?.let { b -> BarcodeHit(v, b.left, b.top, b.right, b.bottom) }
                            }
                            codeClient.close()
                            onDone(build(rows, hits))
                        }
                        .addOnFailureListener { codeClient.close(); onDone(build(rows, emptyList())) }
                }
                .addOnFailureListener { textClient.close(); codeClient.close(); onDone(null) }
        } catch (e: Exception) {
            onDone(null)
        }
    }
}
