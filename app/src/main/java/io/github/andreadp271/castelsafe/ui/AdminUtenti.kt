package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Admin
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/** Gli account personali: il super admin attiva le funzioni, blocca o elimina; sotto, il registro delle modifiche. */
@Composable
internal fun AdminUtenti(onScaduta: () -> Unit) {
    val scope = rememberCoroutineScope()
    var dati by remember { mutableStateOf<JsonObject?>(null) }
    var errore by remember { mutableStateOf<String?>(null) }
    var attesa by remember { mutableStateOf(false) }
    var conferma by remember { mutableStateOf<Conferma?>(null) }
    fun esegui(blocco: suspend () -> Unit) {
        if (attesa) return
        attesa = true; errore = null
        scope.launch {
            runCatching { blocco(); dati = Admin.utenti() }.onFailure { if (it is Admin.NonAutorizzato) onScaduta() else errore = it.message ?: "Operazione non riuscita" }
            attesa = false
        }
    }
    LaunchedEffect(Unit) { esegui { } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        errore?.let { e -> item { Panel { Text(e, color = MaterialTheme.colorScheme.error); TextButton({ esegui { } }) { Text("Riprova") } } } }
        val d = dati ?: return@LazyColumn
        val funzioni = d.obj("funzioni").orEmpty().map { (k, v) -> k to v.jsonPrimitive.contentOrNull.orEmpty() }
        val utenti = d.list("utenti")
        if (utenti.isEmpty()) item { Muted("Nessun account. Compaiono qui quando qualcuno crea il suo.") }
        items(utenti, key = { it.s("id") }) { u ->
            val id = u.s("id"); val email = u.s("email"); val chi = u.s("nome").ifEmpty { email }
            val attive = u.strs("funzioni"); val bloccato = u.s("bloccato") == "true"
            Panel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(chi, fontWeight = FontWeight.SemiBold)
                        if (chi != email) Muted(email)
                        Muted("Ultimo accesso: ${dataOra(u.d("ultimo_accesso")?.toLong())}")
                    }
                    if (bloccato) Etichetta("bloccato", MaterialTheme.colorScheme.error)
                }
                funzioni.forEach { (f, nome) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Funzione $nome", Modifier.weight(1f))
                        Switch(f in attive, { on ->
                            conferma = if (on) Conferma("Attivare $nome?", "$chi ($email) potrà " + when (f) {
                                "chiusure" -> "aggiungere, cambiare e togliere le chiusure. Ogni nuova chiusura avvisa tutti gli utenti."
                                "messaggi" -> "inviare notifiche a tutti gli utenti."
                                "segnalazioni" -> "vedere chi ha inviato le segnalazioni e decidere quali mostrare sulla mappa. Riceve una mail quando ne arrivano."
                                "segnala" -> "inviare segnalazioni."
                                else -> "usare tutta l'area $nome."
                            }, "Attiva") { Admin.utenteFunzioni(id, attive + f) }
                            else Conferma("Togliere $nome?", if (f == "segnala") "$chi non potrà più inviare segnalazioni." else "$chi perderà subito l'accesso all'area $nome.", "Togli") { Admin.utenteFunzioni(id, attive - f) }
                        }, enabled = !attesa)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton({
                        conferma = if (bloccato) Conferma("Sbloccare $chi?", "Potrà di nuovo entrare con la sua password.", "Sblocca") { Admin.utenteBlocco(id, false) }
                        else Conferma("Bloccare $chi?", "Esce subito da tutti i telefoni e non può più rientrare.", "Blocca") { Admin.utenteBlocco(id, true) }
                    }, enabled = !attesa) { Text(if (bloccato) "Sblocca" else "Blocca") }
                    TextButton({
                        conferma = Conferma("Eliminare $chi?", "L'account sparisce dal server. Con la stessa mail potrà crearne uno nuovo, senza funzioni: per impedirlo, usa Blocca.", "Elimina") { Admin.utenteElimina(id) }
                    }, enabled = !attesa, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Elimina") }
                }
            }
        }
        val registro = d.list("registro")
        if (registro.isNotEmpty()) item {
            SectionTitle("Ultime modifiche")
            Panel { registro.take(30).forEach { r -> Muted("${dataOra(r.d("t")?.toLong())} · ${r.s("email").ifEmpty { "account eliminato" }}: ${r.s("azione")}") } }
        }
    }
    conferma?.let { c -> ConfermaDialog(c.titolo, c.testo, c.ok, c.ok in setOf("Blocca", "Elimina", "Togli"), { esegui(c.azione) }) { conferma = null } }
}

private class Conferma(val titolo: String, val testo: String, val ok: String, val azione: suspend () -> Unit)
