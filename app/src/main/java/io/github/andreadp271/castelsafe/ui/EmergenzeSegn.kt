package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

// Emergenze dei cittadini (segnalazioni): stesse chiavi, nomi e colori del portale web (squadre/static/index.html) e di server.py.

/** Gravità: nome, lettera (il colore da solo non basta), colore di sfondo e colore del testo sopra. */
internal class Grav(val nome: String, val lettera: String, val colore: Color, val inchiostro: Color, val aiuto: String)

internal val ORD_GRAV = listOf("rosso", "arancione", "giallo", "verde")
private val GRAV_NORMALI = mapOf(
    "verde" to Grav("Verde", "V", Color(0xFF15803D), Color.White, "Da verificare, nessun pericolo immediato."),
    "giallo" to Grav("Giallo", "G", Color(0xFFFACC15), Color(0xFF422006), "Disagio o rischio che cresce: da gestire."),
    "arancione" to Grav("Arancione", "A", Color(0xFFF97316), Color(0xFF431407), "Danni in corso o persone in difficoltà: intervento a breve."),
    "rosso" to Grav("Rosso", "R", Color(0xFFDC2626), Color.White, "Pericolo per le persone: intervento subito."),
)
// palette per chi ha problemi coi colori (daltonismo): tonalità distinguibili anche senza vedere il rosso e il verde
private val GRAV_DALTONICI = mapOf(
    "verde" to Grav("Verde", "V", Color(0xFF009E73), Color.Black, GRAV_NORMALI.getValue("verde").aiuto),
    "giallo" to Grav("Giallo", "G", Color(0xFFF0E442), Color(0xFF3B2F00), GRAV_NORMALI.getValue("giallo").aiuto),
    "arancione" to Grav("Arancione", "A", Color(0xFFD55E00), Color.White, GRAV_NORMALI.getValue("arancione").aiuto),
    "rosso" to Grav("Rosso", "R", Color(0xFF6B0F1A), Color.White, GRAV_NORMALI.getValue("rosso").aiuto),
)

/** Palette scelta in Impostazioni: false = colori dell'allerta, true = per daltonismo. */
internal var coloriDaltonici by mutableStateOf(false)
internal fun gcol(v: String): Grav = (if (coloriDaltonici) GRAV_DALTONICI else GRAV_NORMALI)[v] ?: GRAV_NORMALI.getValue("giallo")
internal fun Color.hex(): String = "#%06X".format(0xFFFFFF and toArgb())

/** Tipo di emergenza: nome, icona, gravità di partenza (il COC la cambia), esempio per chi la inserisce. Chiavi di server.py. */
internal class TipoSegn(val nome: String, val icona: String, val gravita: String, val esempio: String)
internal val TIPI_SEGN = linkedMapOf(
    "persona" to TipoSegn("Persona in difficoltà", "persona", "rosso", "es. persona bloccata in auto, caduta, che sta male…"),
    "isolati" to TipoSegn("Persone isolate o da evacuare", "casa", "arancione", "es. famiglia con anziani circondata dall'acqua…"),
    "allagamento" to TipoSegn("Allagamento", "acqua", "giallo", "es. acqua in cantina o nel garage, piano terra allagato…"),
    "strada" to TipoSegn("Strada allagata o interrotta", "cantiere", "giallo", "es. sottopasso pieno d'acqua, strada chiusa…"),
    "argine" to TipoSegn("Argine o corso d'acqua", "protezione", "arancione", "es. fiume che sale, infiltrazioni, argine che cede…"),
    "frana" to TipoSegn("Frana o smottamento", "pericolo", "arancione", "es. terreno che scivola, strada coperta dal fango…"),
    "albero" to TipoSegn("Albero o ramo caduto", "albero", "giallo", "es. albero sulla strada o su una casa, cavi a terra…"),
    "blackout" to TipoSegn("Blackout", "energia", "giallo", "es. senza luce da ore, quante famiglie, persone con apparecchi…"),
    "altro" to TipoSegn("Altro", "pin", "giallo", "descrivi cosa succede…"),
)
internal fun tipoDi(k: String): TipoSegn = TIPI_SEGN[k] ?: TIPI_SEGN.getValue("altro")

/** Forze dell'ordine che presidiano una postazione o prendono in carico un'emergenza (come FDO in server.py). */
internal val FDO = listOf("Carabinieri", "Polizia Locale", "Polizia di Stato", "Guardia di Finanza", "Altre forze dell'ordine")

internal fun JsonObject.segnNome() = "${tipoDi(s("tipo")).nome} · ${s("indirizzo").ifBlank { "senza indirizzo" }}"

/**
 * Un'emergenza vista come una destinazione, come una postazione: le squadre ci vanno, ci arrivano e ne ripartono con gli
 * stessi automatismi del server (il suo id può essere il postazione_id di una squadra).
 */
internal fun JsonObject.comeDestinazione(): JsonObject {
    val g = this
    return buildJsonObject {
        put("id", g.s("id")); put("segn", true); put("gravita", g.s("gravita")); put("nome", g.segnNome()); put("note", g.s("testo"))
        put("colore", gcol(g.s("gravita")).colore.hex()); put("icona", tipoDi(g.s("tipo")).icona)
        g.d("lat")?.let { put("lat", it) }; g.d("lon")?.let { put("lon", it) }
        g.obj("contatto")?.let { put("contatto", it) }
    }
}

internal fun JsonObject.isSegn() = this["segn"] != null

/** Orario di turno come si mostra: «dalle 12:00 fino alle 18:00». */
internal fun JsonObject.turnoTxt(): String =
    listOfNotNull(n("turno_inizio")?.let { "dalle ${ora(it)}" }, n("turno_fine")?.let { "fino alle ${ora(it)}" }).joinToString(" ")

/** Giorni di impiego letti dal modulo regionale (AAAA-MM-GG → gg/mm/aaaa). */
internal fun JsonObject.impiegoTxt(): String {
    fun g(x: String) = x.split("-").reversed().joinToString("/")
    val a = s("impiego_dal"); val b = s("impiego_al")
    return if (a.isEmpty()) "" else if (b.isEmpty() || a == b) g(a) else "${g(a)} – ${g(b)}"
}

@Composable
internal fun GravBadge(gravita: String, size: Dp = 22.dp) {
    val g = gcol(gravita)
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(g.colore), contentAlignment = Alignment.Center) {
        Text(g.lettera, color = g.inchiostro, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.55f).sp)
    }
}

@Composable
internal fun GravTag(gravita: String) {
    val g = gcol(gravita)
    Surface(color = g.colore, contentColor = g.inchiostro, shape = RoundedCornerShape(6.dp)) {
        Text(g.nome.uppercase(), Modifier.padding(horizontal = 7.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.ExtraBold)
    }
}
