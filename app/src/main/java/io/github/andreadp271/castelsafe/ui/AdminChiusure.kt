package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Admin
import io.github.andreadp271.castelsafe.data.Config
import io.github.andreadp271.castelsafe.data.Gestione
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*

private val DATA = Regex("""\d{4}-\d{2}-\d{2}""")
private val ORA = Regex("""([01]\d|2[0-3]):[0-5]\d""")

internal fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
internal fun JsonElement.props() = (this as? JsonObject)?.get("properties") as? JsonObject ?: JsonObject(emptyMap())

/**
 * Chiusure native: elenco, modifica di testo, date e notifica, eliminazione.
 * shortcut: la geometria (strade/aree) non si modifica qui, e un avviso nuovo richiede la mappa: restano sul sito.
 */
@Composable
fun AdminChiusure(g: Gestione, onScaduta: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var avvisi by remember { mutableStateOf<List<JsonObject>?>(null) }
    var errore by remember { mutableStateOf<String?>(null) }
    var nonSalvato by remember { mutableStateOf<String?>(null) }
    var modifica by remember { mutableStateOf<JsonObject?>(null) }
    var nuovo by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<JsonObject?>(null) } // avviso di cui cambiare il tracciato
    var condividi by remember { mutableStateOf<JsonObject?>(null) }
    var elimina by remember { mutableStateOf<List<JsonObject>?>(null) }
    var lavoro by remember { mutableStateOf(false) }

    fun gestisci(e: Throwable) { if (e is Admin.NonAutorizzato) onScaduta() else errore = e.message ?: "Operazione non riuscita" }
    fun carica() = scope.launch {
        errore = null
        runCatching { g.chiusure() }.onSuccess { avvisi = it }.onFailure(::gestisci)
    }
    /** Salva o elimina e ricarica: insieme alla propria modifica arrivano quelle degli altri. */
    fun esegui(blocco: suspend () -> Unit) = scope.launch {
        lavoro = true
        runCatching { blocco() }.onSuccess { modifica = null; editor = null; nuovo = false }
            .onFailure { if (it is Admin.NonAutorizzato) onScaduta() else nonSalvato = it.message ?: "Operazione non riuscita" }
        carica().join()
        lavoro = false
    }
    LaunchedEffect(Unit) { carica() }

    val lista = avvisi
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        errore?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Panel {
            Text("Avvisi sulla mappa", fontWeight = FontWeight.SemiBold)
            Muted("Vie e corsi d'acqua si scelgono toccandoli sulla mappa (dati OpenStreetMap).")
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ nuovo = true }, enabled = !lavoro) { Text("Nuovo avviso") }
                if (g === Admin.gestione) TextButton({ openUrl(ctx, Config.SITE_URL + "admin.html") }) { Text("Pagina web") }
            }
        }
        when {
            lista == null -> if (errore == null) Muted("Caricamento…") else Button({ carica() }) { Text("Riprova") }
            lista.isEmpty() -> Muted("Nessun avviso presente.")
            else -> {
                lista.forEachIndexed { i, f ->
                    val p = f.props()
                    Panel {
                        Text(p.str("title").ifBlank { "Avviso ${i + 1}" }, fontWeight = FontWeight.SemiBold)
                        Muted((if (p["daily"]?.jsonPrimitive?.booleanOrNull == true) "dal ${p.str("startDate")} al ${p.str("endDate")}, ogni giorno ${p.str("startTime")}–${p.str("endTime")}" else "${p.str("startDate")} ${p.str("startTime")} → ${p.str("endDate")} ${p.str("endTime")}") + if (p["silent"]?.jsonPrimitive?.booleanOrNull == true) " · senza notifica" else "")
                        if (p.str("description").isNotBlank()) Text(p.str("description"), Modifier.padding(top = 4.dp))
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ modifica = f }, enabled = !lavoro) { Text("Testi") }
                            OutlinedButton({ editor = f }, enabled = !lavoro) { Text("Tracciato") }
                            OutlinedButton({ condividi = f }) { Text("Condividi") }
                            OutlinedButton({ elimina = listOf(f) }, enabled = !lavoro) { Text("Elimina") }
                        }
                    }
                }
                TextButton({ elimina = lista }, enabled = !lavoro) { Text("Elimina tutti gli avvisi", color = MaterialTheme.colorScheme.error) }
            }
        }
    }

    condividi?.let { CondividiChiusura(it) { condividi = null } }
    if (nuovo || editor != null) EditorChiusura(editor, lavoro, { editor = null; nuovo = false }) { f -> esegui { g.salvaChiusura(f, editor) } }
    modifica?.let { f ->
        ModificaAvviso(f.props(), "Modifica avviso", lavoro, { modifica = null }) { props -> esegui { g.salvaChiusura(JsonObject(f + ("properties" to props)), f) } }
    }
    elimina?.let { quali ->
        val uno = quali.singleOrNull()
        ConfermaDialog(if (uno != null) "Eliminare questo avviso?" else "Eliminare TUTTI gli avvisi?", uno?.props()?.str("title") ?: "Sono ${quali.size} avvisi.", "Elimina", true,
            { esegui { quali.forEach { g.eliminaChiusura(it) } } }) { elimina = null }
    }
    // per ultimo: resta sopra l'editor, che non perde quanto scritto
    nonSalvato?.let { AlertDialog({ nonSalvato = null }, title = { Text("Modifica non riuscita") }, text = { Text(it) }, confirmButton = { TextButton({ nonSalvato = null }) { Text("OK") } }) }
}

@Composable
internal fun ModificaAvviso(p: JsonObject, intestazione: String, lavoro: Boolean, onChiudi: () -> Unit, onProva: ((JsonObject) -> Unit)? = null, onSalva: (JsonObject) -> Unit) {
    var titolo by remember { mutableStateOf(p.str("title")) }
    var descr by remember { mutableStateOf(p.str("description")) }
    var d1 by remember { mutableStateOf(p.str("startDate")) }
    var o1 by remember { mutableStateOf(p.str("startTime")) }
    var d2 by remember { mutableStateOf(p.str("endDate")) }
    var o2 by remember { mutableStateOf(p.str("endTime")) }
    var silenzio by remember { mutableStateOf(p["silent"]?.jsonPrimitive?.booleanOrNull == true) }
    var giornaliera by remember { mutableStateOf(p["daily"]?.jsonPrimitive?.booleanOrNull == true) }
    val ok = titolo.isNotBlank() && descr.isNotBlank() && DATA.matches(d1) && DATA.matches(d2) && ORA.matches(o1) && ORA.matches(o2)
    AlertDialog(
        onDismissRequest = onChiudi,
        title = { Text(intestazione) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(titolo, { titolo = it }, Modifier.fillMaxWidth(), label = { Text("Titolo") })
                OutlinedTextField(descr, { descr = it }, Modifier.fillMaxWidth(), label = { Text("Descrizione") }, minLines = 2)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(d1, { d1 = it }, Modifier.weight(1f), label = { Text("Dal (aaaa-mm-gg)") }, singleLine = true, isError = !DATA.matches(d1))
                    OutlinedTextField(o1, { o1 = it }, Modifier.weight(0.6f), label = { Text("Ora") }, singleLine = true, isError = !ORA.matches(o1))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(d2, { d2 = it }, Modifier.weight(1f), label = { Text("Al (aaaa-mm-gg)") }, singleLine = true, isError = !DATA.matches(d2))
                    OutlinedTextField(o2, { o2 = it }, Modifier.weight(0.6f), label = { Text("Ora") }, singleLine = true, isError = !ORA.matches(o2))
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(giornaliera, { giornaliera = it })
                    Text("Fascia giornaliera: l'orario vale ogni giorno del periodo (es. una settimana, dalle 8 alle 10)")
                }
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(silenzio, { silenzio = it })
                    Text("Non inviare la notifica push (solo sulla mappa)")
                }
            }
        },
        confirmButton = {
            val corrente = { JsonObject(p + mapOf(
                "title" to JsonPrimitive(titolo.trim()), "description" to JsonPrimitive(descr.trim()),
                "startDate" to JsonPrimitive(d1), "startTime" to JsonPrimitive(o1),
                "endDate" to JsonPrimitive(d2), "endTime" to JsonPrimitive(o2),
                "silent" to JsonPrimitive(silenzio), "daily" to JsonPrimitive(giornaliera), "updatedAt" to JsonPrimitive(java.time.Instant.now().toString()),
            )) }
            Row {
                if (onProva != null) TextButton({ onProva(corrente()) }) { Text("Prova condividi") }
                TextButton({ onSalva(corrente()) }, enabled = ok && !lavoro) { Text(if (lavoro) "Salvo…" else "Salva") }
            }
        },
        dismissButton = { TextButton(onChiudi) { Text("Annulla") } },
    )
}
