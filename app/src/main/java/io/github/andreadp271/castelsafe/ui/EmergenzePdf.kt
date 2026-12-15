package io.github.andreadp271.castelsafe.ui

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlin.math.roundToInt

/**
 * Righe di testo di un PDF, come righePdf() della pagina web: il testo è raggruppato per altezza
 * (una riga a video = una riga qui) e uno spazio largo tra due pezzi di testo, cioè un cambio di colonna, diventa « | ».
 */
internal fun righePdf(ctx: Context, uri: Uri): List<String> {
    PDFBoxResourceLoader.init(ctx.applicationContext)
    class Pezzo(val x: Float, val w: Float, val s: String, val font: Float)
    val pagine = sortedMapOf<Int, MutableMap<Int, MutableList<Pezzo>>>()
    val stripper = object : PDFTextStripper() {
        override fun processTextPosition(t: TextPosition) {
            val y = (t.yDirAdj / 3).roundToInt()
            pagine.getOrPut(currentPageNo) { sortedMapOf() }.getOrPut(y) { mutableListOf() }.add(Pezzo(t.xDirAdj, t.widthDirAdj, t.unicode ?: "", t.fontSizeInPt))
        }
    }
    val doc = ctx.contentResolver.openInputStream(uri)?.use { PDDocument.load(it) } ?: error("Impossibile aprire il file.")
    doc.use { stripper.getText(it) }
    val righe = mutableListOf<String>()
    pagine.values.forEach { righePagina ->
        righePagina.values.forEach { v ->
            v.sortBy { it.x }
            val sb = StringBuilder()
            v.forEachIndexed { i, p ->
                if (i > 0) {
                    val prima = v[i - 1]
                    val vuoto = p.x - (prima.x + prima.w)
                    if (vuoto > 12) sb.append(" | ") else if (vuoto > p.font * 0.2f) sb.append(' ')
                }
                sb.append(p.s)
            }
            righe.add(sb.toString())
        }
    }
    return righe
}
