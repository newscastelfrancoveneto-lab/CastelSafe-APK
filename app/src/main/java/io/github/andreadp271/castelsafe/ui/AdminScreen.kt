package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Admin
import io.github.andreadp271.castelsafe.data.AppSettings
import kotlinx.coroutines.launch

/** Amministrazione nativa: notifiche manuali, diagnostica e chiusure (il disegno sulla mappa resta sul sito). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(nav: Nav) {
    val scope = rememberCoroutineScope()
    var entrato by remember { mutableStateOf(AppSettings.adminToken.isNotEmpty()) }
    var tab by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Bar("Amministrazione", "Notifiche e diagnostica", onBack = nav::back, actions = {
            if (entrato) TextButton(onClick = { scope.launch { Admin.logout(); entrato = false } }) { Text("Esci") }
        })
        if (!entrato) {
            Column(Modifier.padding(screenPadding)) {
                Panel {
                    Text("Sessione non attiva", fontWeight = FontWeight.SemiBold)
                    Muted("Entra come Admin dalla pagina di accesso.")
                    Button({ nav.go("accesso") }, Modifier.padding(top = 8.dp)) { Text("Vai all'accesso") }
                }
            }
            return@Column
        }
        PrimaryTabRow(tab) {
            listOf("Notifiche", "Diagnostica", "Chiusure").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
        }
        val scaduta = { entrato = false }
        when (tab) {
            0 -> AdminNotifiche(scaduta)
            1 -> AdminDiagnostica(scaduta)
            else -> AdminChiusure(scaduta)
        }
    }
}

@Composable
private fun AdminNotifiche(onScaduta: () -> Unit) {
    val scope = rememberCoroutineScope()
    var iscritti by remember { mutableStateOf<Int?>(null) }
    var titolo by remember { mutableStateOf("") }
    var testo by remember { mutableStateOf("") }
    var tag by remember { mutableStateOf("") }
    var esito by remember { mutableStateOf<String?>(null) }
    var errore by remember { mutableStateOf(false) }
    var invio by remember { mutableStateOf(false) }
    var conferma by remember { mutableStateOf(false) }
    fun gestisci(e: Throwable) { if (e is Admin.NonAutorizzato) onScaduta() else { errore = true; esito = e.message ?: "Operazione non riuscita" } }
    LaunchedEffect(Unit) { runCatching { Admin.iscritti() }.onSuccess { iscritti = it }.onFailure(::gestisci) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel {
            Text("Notifica manuale", fontWeight = FontWeight.SemiBold)
            Muted("Arriva a tutti gli iscritti, anche ad app chiusa. Iscritti: ${iscritti ?: "…"}")
            OutlinedTextField(titolo, { titolo = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Titolo") }, singleLine = true)
            OutlinedTextField(testo, { testo = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Messaggio") }, minLines = 3)
            OutlinedTextField(tag, { tag = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Tag (facoltativo)") }, singleLine = true,
                supportingText = { Text("Stesso tag = sostituisce la notifica precedente. Vuoto: admin-manuale.") })
            esito?.let { Text(it, Modifier.padding(top = 8.dp), color = if (errore) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
            Button({ conferma = true }, Modifier.padding(top = 8.dp).fillMaxWidth(), enabled = !invio && titolo.isNotBlank() && testo.isNotBlank()) { Text(if (invio) "Invio…" else "Invia a tutti") }
        }
    }
    if (conferma) AlertDialog(
        onDismissRequest = { conferma = false }, title = { Text("Inviare a tutti?") },
        text = { Text("\"${titolo.trim()}\"\n${testo.trim()}") },
        confirmButton = {
            TextButton({
                conferma = false; invio = true; esito = null
                scope.launch {
                    runCatching { Admin.invia(titolo.trim(), testo.trim(), tag.trim()) }
                        .onSuccess { r ->
                            errore = false
                            esito = "Inviata: ${r.s("sent")} riuscite, ${r.s("failed")} fallite, ${r.s("stale_removed").ifEmpty { "0" }} sottoscrizioni scadute rimosse (totale ${r.s("total")})."
                            titolo = ""; testo = ""; tag = ""
                            runCatching { Admin.iscritti() }.onSuccess { iscritti = it }
                        }
                        .onFailure(::gestisci)
                    invio = false
                }
            }) { Text("Invia") }
        },
        dismissButton = { TextButton({ conferma = false }) { Text("Annulla") } },
    )
}
