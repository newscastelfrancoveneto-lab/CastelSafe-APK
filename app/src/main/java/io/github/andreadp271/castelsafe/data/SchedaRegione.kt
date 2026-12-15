package io.github.andreadp271.castelsafe.data

import android.content.Context
import android.net.Uri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Scheda «Modulo accreditamento squadra» della Regione: dal PDF ricava i dati della squadra.
 * Codici fiscali e telefoni dei singoli volontari restano nel PDF: il server non li conserva.
 */
object SchedaRegione {
    data class Scheda(
        val provenienza: String, val capo: String, val telefono: String,
        val membri: List<String>, val mezzi: List<String>, val attrezzi: List<String>,
    )

    private val riga = Regex("""^\d+\s+(.+?)\s+[A-Z0-9]{16}\s+\S+\s+\d{2}/\d{2}/\d{4}""")
    private val targa = Regex("""\b[A-Z]{2}\d{3}[A-Z]{2}\b""")
    private val data = Regex("""\d{1,2}/\d{1,2}/\d{2,4}""")

    suspend fun leggi(ctx: Context, uri: Uri): Scheda? = withContext(Dispatchers.IO) {
        PDFBoxResourceLoader.init(ctx.applicationContext)
        val testo = ctx.contentResolver.openInputStream(uri)!!.use { PDDocument.load(it).use { d -> PDFTextStripper().getText(d) } }
        parse(testo)
    }

    /** null se il testo non è una scheda di accreditamento. */
    fun parse(testo: String): Scheda? {
        val r = testo.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val membriRaw = r.mapNotNull { riga.find(it)?.groupValues?.get(1) }
        val iCapo = r.indexOfFirst { it.equals("Caposquadra", true) }
        if (membriRaw.isEmpty() && iCapo < 0) return null

        val iAss = r.indexOfFirst { it.startsWith("Associazione", true) }
        val provenienza = if (iAss < 0) "" else r.drop(iAss).takeWhile { !it.startsWith("Caposquadra", true) }
            .joinToString(" ").substringAfter(":").trim().take(80)
        val capoRaw = r.getOrNull(iCapo + 1).orEmpty().takeIf { iCapo >= 0 }.orEmpty()
        val iRec = r.indexOfFirst { it.startsWith("Recapito", true) }
        val telefono = r.getOrNull(iRec + 1).orEmpty().takeIf { iRec >= 0 }.orEmpty().filter { it.isDigit() || it == '+' }

        // nel modulo il caposquadra è «Nome Cognome», in tabella «Cognome Nome»: si usa la scrittura della tabella
        val parole = { s: String -> s.lowercase().split(' ').filter { it.isNotEmpty() }.sorted() }
        val capo = membriRaw.firstOrNull { parole(it) == parole(capoRaw) } ?: capoRaw

        val iMezzi = r.indexOfFirst { it.startsWith("TIPO", true) && it.contains("TARGA", true) }
        val mezzi = mutableListOf<String>()
        val attrezzi = mutableListOf<String>()
        if (iMezzi >= 0) {
            var coda = mutableListOf<String>()
            for (l in r.drop(iMezzi + 1)) {
                val pulita = data.replace(l, "").replace(Regex("""^\d{1,2}$"""), "").replace(Regex("""\b(DAL|AL)\b"""), "").trim()
                when {
                    pulita.isEmpty() || pulita.startsWith("PERIODO", true) || pulita.startsWith("SPECIFICHE", true) -> {}
                    targa.containsMatchIn(pulita) -> {
                        mezzi += (coda + pulita).joinToString(" ").replace(Regex("""\s+"""), " ")
                        coda = mutableListOf()
                    }
                    pulita.startsWith("Dispositivi", true) -> { attrezzi += coda.joinToString(" "); attrezzi += pulita; coda = mutableListOf() }
                    else -> coda += pulita
                }
            }
            if (coda.isNotEmpty()) attrezzi += coda.joinToString(" ")
        }
        return Scheda(provenienza, capo, telefono, membriRaw, mezzi, attrezzi.filter { it.isNotBlank() })
    }
}
