package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Account
import io.github.andreadp271.castelsafe.data.Admin
import io.github.andreadp271.castelsafe.data.AppSettings
import io.github.andreadp271.castelsafe.data.Gestione
import kotlinx.coroutines.launch

/** Amministrazione nativa: notifiche manuali, diagnostica e chiusure (il disegno sulla mappa resta sul sito). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(nav: Nav) {
    val scope = rememberCoroutineScope()
    val token by AppSettings.adminTokenFlow.collectAsState()
    var entrato by remember(token) { mutableStateOf(token.isNotEmpty()) }
    var tab by rememberSaveable { mutableIntStateOf(0) } // tornando dalla chat si resta su Segnalazioni
    Column(Modifier.fillMaxSize()) {
        Bar("Amministrazione", "Notifiche e diagnostica", onBack = nav::back, actions = {
            if (entrato) TextButton(onClick = { scope.launch { Admin.logout(); entrato = false } }) { Text("Esci") }
        })
        if (!entrato) {
            Column(Modifier.padding(screenPadding)) {
                Panel {
                    Text("Sessione non attiva", fontWeight = FontWeight.SemiBold)
                    Muted("Entra come super admin dalla pagina di accesso.")
                    Button({ nav.go("accesso") }, Modifier.padding(top = 8.dp)) { Text("Vai all'accesso") }
                }
            }
            return@Column
        }
        PrimaryScrollableTabRow(tab, edgePadding = 0.dp) {
            listOf("Notifiche", "Diagnostica", "Chiusure", "Segnalazioni", "Utenti").forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t) }) }
        }
        val scaduta = { entrato = false }
        when (tab) {
            0 -> AdminNotifiche(Admin.gestione, scaduta)
            1 -> AdminDiagnostica(scaduta)
            2 -> AdminChiusure(Admin.gestione, scaduta)
            3 -> GestioneSegnalazioni(nav, Admin.gestione, scaduta)
            else -> AdminUtenti(scaduta)
        }
    }
}

/** Chiusure, messaggi e segnalazioni per gli account a cui il super admin li ha attivati; il super admin li ha già in Amministrazione. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GestioneScreen(nav: Nav) {
    val u = AppSettings.utenteFlow.collectAsState().value
    val schede = listOfNotNull("Chiusure".takeIf { u?.chiusure == true }, "Messaggi".takeIf { u?.messaggi == true }, "Segnalazioni".takeIf { u?.segnalazioni == true })
    var scelta by rememberSaveable { mutableStateOf("Chiusure") }
    val aperta = scelta.takeIf { it in schede } ?: schede.firstOrNull()
    Column(Modifier.fillMaxSize()) {
        Bar("Gestione", schede.joinToString(), onBack = nav::back)
        if (aperta == null) {
            Column(Modifier.padding(screenPadding)) {
                Panel {
                    Text("Nessuna funzione attiva", fontWeight = FontWeight.SemiBold)
                    Muted("Le funzioni le attiva l'amministratore sul tuo account.")
                    Button({ nav.go("accesso") }, Modifier.padding(top = 8.dp)) { Text("Vai all'accesso") }
                }
            }
            return@Column
        }
        if (schede.size > 1) PrimaryTabRow(schede.indexOf(aperta)) { schede.forEach { t -> Tab(t == aperta, { scelta = t }, text = { Text(t) }) } }
        when (aperta) {
            "Chiusure" -> AdminChiusure(Account.gestione)
            "Messaggi" -> AdminNotifiche(Account.gestione)
            else -> GestioneSegnalazioni(nav, Account.gestione)
        }
    }
}

@Composable
private fun AdminNotifiche(g: Gestione, onScaduta: () -> Unit = {}) {
    val admin = g === Admin.gestione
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
    LaunchedEffect(Unit) { runCatching { g.iscritti() }.onSuccess { iscritti = it }.onFailure(::gestisci) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel {
            Text("Messaggio a tutti", fontWeight = FontWeight.SemiBold)
            Muted("Arriva a tutti, anche ad app chiusa: ${iscritti ?: "…"} iscritti dal sito, più chi ha l'app Android.")
            OutlinedTextField(titolo, { titolo = it.take(100) }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Titolo") }, singleLine = true)
            OutlinedTextField(testo, { testo = it.take(1000) }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Messaggio") }, minLines = 3)
            if (admin) OutlinedTextField(tag, { tag = it }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Tag (facoltativo)") }, singleLine = true,
                supportingText = { Text("Stesso tag = sostituisce la notifica precedente. Vuoto: admin-manuale.") })
            esito?.let { Text(it, Modifier.padding(top = 8.dp), color = if (errore) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
            Button({ conferma = true }, Modifier.padding(top = 8.dp).fillMaxWidth(), enabled = !invio && titolo.isNotBlank() && testo.isNotBlank()) { Text(if (invio) "Invio…" else "Invia a tutti") }
        }
    }
    if (conferma) AlertDialog(
        onDismissRequest = { conferma = false }, title = { Text("Inviare a tutti?") },
        text = { Text("\"${titolo.trim()}\"\n${testo.trim()}\n\nLo ricevono ${iscritti ?: "gli"} iscritti dal sito, più chi ha l'app Android. Non si può annullare.") },
        confirmButton = {
            TextButton({
                conferma = false; invio = true; esito = null
                scope.launch {
                    runCatching { g.invia(titolo.trim(), testo.trim(), tag.trim()) }
                        .onSuccess { r ->
                            errore = false
                            esito = "Inviata: ${r.s("sent")} riuscite, ${r.s("failed")} fallite, ${r.s("stale_removed").ifEmpty { "0" }} sottoscrizioni scadute rimosse (totale ${r.s("total")})."
                            titolo = ""; testo = ""; tag = ""
                            runCatching { g.iscritti() }.onSuccess { iscritti = it }
                        }
                        .onFailure(::gestisci)
                    invio = false
                }
            }) { Text("Invia") }
        },
        dismissButton = { TextButton({ conferma = false }) { Text("Annulla") } },
    )
}
