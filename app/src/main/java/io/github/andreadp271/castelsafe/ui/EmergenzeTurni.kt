package io.github.andreadp271.castelsafe.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Emergenze
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// Turni delle squadre: inizio e fine li imposta il COC; quando il turno sta per finire il COC sceglie chi dà il cambio.
// La squadra a fine turno rientra SOLO quando la sostituta conferma di essere arrivata: lo fa il server (aggiorna()).

private val AMBRA = Color(0xFFB45309)
private const val TURNO_AVVISO = 30 * 60 // secondi prima della fine
private val fDataOra = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ITALY)

/** Squadre il cui turno finisce entro 30 minuti (o è già finito) e che sono in una postazione o su un'emergenza: alla sede COC il cambio non serve. */
internal fun Em.turniInScadenza() = squadre.filter { s ->
    val pid = s.s("postazione_id")
    s.n("turno_fine")?.let { it - adesso() < TURNO_AVVISO } == true && s.stato() != "fuori" && pid.isNotEmpty() && pid != "coc"
}

/** Riquadri «Turno di X in scadenza» in cima a ogni scheda del COC, con la scelta della sostituta. */
internal fun LazyListScope.turniAperti(em: Em) {
    items(em.turniInScadenza(), key = { "t" + it.s("id") }) { o ->
        val fine = o.n("turno_fine") ?: 0
        val min = ((fine - adesso()) / 60).toInt()
        val arriva = em.squadre.firstOrNull { it.s("sostituisce") == o.s("id") }
        val parole = (o.strs("mezzi") + o.strs("attrezzi")).map { it.lowercase() }
        fun punti(c: JsonObject) = parole.count { w -> (c.strs("mezzi") + c.strs("attrezzi")).any { it.lowercase() == w } }
        val cand = em.squadre.filter { it.s("id") != o.s("id") && it.stato() != "fuori" && it.s("sostituisce").isEmpty() && it.s("postazione_id") != o.s("postazione_id") }
            .sortedWith(compareBy({ it.stato() != "disponibile" }, { -punti(it) }))
        Scheda(AMBRA) {
            TestataScheda(ic("orologio"), AMBRA, "Turno di ${o.nome()} ${if (min > 0) "in scadenza" else "scaduto"}",
                (if (min > 0) "finisce alle ${ora(fine)} (tra $min min)" else "finito alle ${ora(fine)}") + " · ${em.nomePost(o.s("postazione_id"))}") {
                if (o.s("telefono").isNotEmpty()) ChiamaBtn(o.s("telefono"), "Chiama il capo di ${o.nome()}")
            }
            if (arriva != null) Text("${arriva.nome()} sta arrivando: al suo arrivo ${o.nome()} rientra alla sede COC.", style = MaterialTheme.typography.bodyMedium)
            else if (cand.isNotEmpty()) {
                Text("Chi dà il cambio?", fontWeight = FontWeight.SemiBold)
                Muted("Il cambio avviene quando la nuova squadra conferma di essere arrivata.")
                OutlinedButton({
                    em.mostra { c ->
                        ScegliDialog("Chi dà il cambio a ${o.nome()}?",
                            cand.map { it.s("id") to ((if (punti(it) > 0) "★ " else "") + it.nome()) },
                            note = cand.associate { it.s("id") to ((Emergenze.statiNomi[it.stato()] ?: "") + if (punti(it) > 0) " · stesse dotazioni" else "") },
                            onScelta = { sid -> em.esegui { Emergenze.squadra(sid, "postazione_id" to o.s("postazione_id"), "sostituisce" to o.s("id")) }; em.avviso("Sostituta in viaggio: il cambio avviene all'arrivo.") },
                            onChiudi = c)
                    }
                }, Modifier.fillMaxWidth()) { Text("Scegli la sostituta…") }
            } else Muted("Nessuna sostituta da mandare.")
            OutlinedButton({ modificaTurno(em, o) }) { Icon(ic("orologio"), null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Cambia turno") }
        }
    }
}

private fun Context.scegliDataOra(iniziale: Long?, onScelta: (Long) -> Unit) {
    val c = Calendar.getInstance().apply { if (iniziale != null) timeInMillis = iniziale * 1000 }
    DatePickerDialog(this, { _, a, m, g ->
        TimePickerDialog(this, { _, h, mi -> onScelta(Calendar.getInstance().apply { set(a, m, g, h, mi, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis / 1000) },
            c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
}

/** Giorno dal modulo regionale (AAAA-MM-GG) come istante: serve solo a proporre la data, l'ora la sceglie il COC. */
private fun giornoIn(v: String, ore: Int, minuti: Int): Long? = runCatching {
    val (a, m, g) = v.split("-").map { it.toInt() }
    Calendar.getInstance().apply { set(a, m - 1, g, ore, minuti, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis / 1000
}.getOrNull()

/** Inizio e fine del turno. Se la squadra ha solo i giorni di impiego del modulo regionale, il giorno è già scritto e si correggono gli orari. */
internal fun modificaTurno(em: Em, s: JsonObject) = em.mostra { chiudi ->
    val ctx = LocalContext.current
    var ini by remember { mutableStateOf(s.n("turno_inizio") ?: s.s("impiego_dal").takeIf { it.isNotEmpty() }?.let { giornoIn(it, 0, 0) }) }
    var fin by remember { mutableStateOf(s.n("turno_fine") ?: s.s("impiego_al").ifEmpty { s.s("impiego_dal") }.takeIf { it.isNotEmpty() }?.let { giornoIn(it, 23, 59) }) }
    AlertDialog(
        onDismissRequest = chiudi, title = { Text("Turno di ${s.nome()}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Muted("Quando comincia e quando finisce. Lascia vuoto per non indicarlo.")
                if (s.n("turno_fine") == null && s.impiegoTxt().isNotEmpty()) Text("Dal modulo regionale: impiego ${s.impiegoTxt()}. Il giorno è già scritto: correggi gli orari.", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ ctx.scegliDataOra(ini) { ini = it } }, Modifier.weight(1f)) { Text("Inizio: " + (ini?.let { fDataOra.format(Date(it * 1000)) } ?: "non indicato")) }
                    if (ini != null) TextButton({ ini = null }) { Text("Togli") }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton({ ctx.scegliDataOra(fin) { fin = it } }, Modifier.weight(1f)) { Text("Fine: " + (fin?.let { fDataOra.format(Date(it * 1000)) } ?: "non indicata")) }
                    if (fin != null) TextButton({ fin = null }) { Text("Togli") }
                }
            }
        },
        confirmButton = {
            TextButton({
                if (ini != null && fin != null && fin!! <= ini!!) em.avviso("La fine del turno deve essere dopo l'inizio.")
                else { em.esegui { Emergenze.squadra(s.s("id"), "turno_inizio" to ini, "turno_fine" to fin) }; chiudi() }
            }) { Text("Salva") }
        },
        dismissButton = { TextButton(chiudi) { Text("Annulla") } },
    )
}

/** Riga «Turno» di una squadra: l'orario, o i giorni di impiego del modulo se gli orari non sono ancora impostati. */
internal fun JsonObject.turnoRiga(): String = turnoTxt().ifEmpty { impiegoTxt().takeIf { it.isNotEmpty() }?.let { "orari da impostare · impiego $it" }.orEmpty() }

/** Richieste «Rientriamo» aperte: la squadra ha concluso e aspetta di sapere dove andare. */
internal fun JsonObject.aspettaRientro(em: Em) = em.richieste.any { it.s("sid") == s("id") && it.s("tipo") == "rientro" && (it["gestita"] == null || it["gestita"] is JsonNull) }
