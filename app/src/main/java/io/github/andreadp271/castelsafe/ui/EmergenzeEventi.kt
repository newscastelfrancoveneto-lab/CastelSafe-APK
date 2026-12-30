package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Emergenze
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun dataOra(t: Long?) = t?.let { SimpleDateFormat("d MMM yyyy HH:mm", Locale.ITALY).format(Date(it * 1000)) } ?: "—"
private fun JsonObject.titolo() = s("nome").ifBlank { "Emergenza senza nome" }

/** Nessuna emergenza in corso (solo COC): apri una nuova emergenza oppure rileggi il log delle passate. */
@Composable
internal fun EmergenzeChiusa(em: Em) {
    val scope = rememberCoroutineScope()
    var lista by remember { mutableStateOf<List<JsonObject>?>(null) }
    var det by remember { mutableStateOf<Pair<JsonObject, JsonObject>?>(null) } // (voce dell'elenco, log)
    fun passate() = scope.launch {
        runCatching { Emergenze.eventiPassati().list("lista") }.onSuccess { lista = it }.onFailure { em.avviso(it.message ?: "Impossibile leggere l'archivio") }
    }
    val l = lista
    val d = det
    when {
        d != null -> LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { TextButton({ det = null }) { Text("‹ Emergenze del passato") } }
            item {
                Text(d.first.titolo(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Muted("${dataOra(d.first.n("inizio"))} → ${dataOra(d.first.n("fine"))}")
            }
            val diario = d.second.list("diario")
            if (diario.isEmpty()) item { Muted("Il diario è vuoto.") }
            items(diario) { v ->
                Panel(padding = 12.dp) {
                    Muted(listOf(v.s("squadra").ifBlank { "COC" }, dataOra(v.n("t")), v.s("operatore")).filter { it.isNotEmpty() }.joinToString(" · "))
                    Text(v.s("testo"))
                }
            }
        }
        l != null -> LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { TextButton({ lista = null }) { Text("‹ Indietro") } }
            if (l.isEmpty()) item { Muted("Nessuna emergenza archiviata.") }
            items(l) { e ->
                Panel(onClick = {
                    scope.launch { runCatching { Emergenze.eventoPassato(e.s("file")) }.onSuccess { det = e to it }.onFailure { x -> em.avviso(x.message ?: "Impossibile aprire il log") } }
                }) {
                    Text(e.titolo(), fontWeight = FontWeight.SemiBold)
                    Muted("${dataOra(e.n("inizio"))} → ${dataOra(e.n("fine"))} · ${e.n("n") ?: 0} voci")
                }
            }
        }
        else -> Column(Modifier.fillMaxSize().padding(screenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel {
                Text("Nessuna emergenza in corso", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Muted("Aprendo il COC le squadre possono entrare col loro codice.")
                Spacer(Modifier.height(12.dp))
                Button({
                    em.mostra { c -> CampoDialog("Apri COC, emergenza", "Come si chiama l'emergenza? Il nome resta nell'archivio.", maiuscole = true, ok = "Apri",
                        onOk = { n -> if (n.isNotBlank()) em.esegui { Emergenze.apriEvento(n) } }, onChiudi = c) }
                }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Apri COC, emergenza") }
                OutlinedButton({ passate() }, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Emergenze del passato") }
            }
        }
    }
}
