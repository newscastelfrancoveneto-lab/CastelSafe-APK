package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Admin
import io.github.andreadp271.castelsafe.data.AppSettings
import io.github.andreadp271.castelsafe.data.Emergenze
import kotlinx.coroutines.launch

/** Pagina Account: un solo login per account e super admin; le squadre entrano a parte, con QR o codice. */
@Composable
fun AccessoScreen(nav: Nav) {
    val scope = rememberCoroutineScope()
    val utente = AppSettings.utenteFlow.collectAsState().value
    val squadra = AppSettings.squadraTokenFlow.collectAsState().value.isNotEmpty()
    val admin = AppSettings.adminTokenFlow.collectAsState().value.isNotEmpty()
    var uscita by remember { mutableStateOf<Triple<String, String, suspend () -> Unit>?>(null) }
    // si toglie dalla pila prima di cambiare scheda: tornando a Opzioni non si riapre l'accesso
    fun apri(area: String) { nav.back(); nav.tab(area) }

    Column(Modifier.fillMaxSize()) {
        Bar("Account", "Accesso, segnalazioni e squadre", onBack = nav::back)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(screenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SectionTitle("Il tuo account")
            if (utente != null) {
                AccountAperto(utente)
                Panel(padding = 0.dp) { MenuRow("Le tue segnalazioni", "Stato, messaggi e nuova segnalazione", iconPainter = ic("pericolo")) { nav.go("segnala") } }
            }
            if (admin) AccessoAperto(rememberVectorPainter(Icons.Filled.AdminPanelSettings), "Super admin", "Utenti, notifiche e diagnostica", { apri("admin") }) {
                uscita = Triple("Super admin", "Per rientrare serviranno di nuovo utente e password.") { Admin.logout() }
            }
            if (utente == null && !admin) AccessoAccount(onAdmin = { apri("admin") })
            SectionTitle("Squadre")
            if (squadra) AccessoAperto(ic("raccolta"), "Squadra", "Gestione emergenze", { apri("squadra") }) {
                uscita = Triple("Squadra", "Per rientrare servirà di nuovo il QR o il codice.") { Emergenze.logoutSquadra() }
            } else SquadraLogin { apri("squadra") }
            DatiPrivacy(nav)
        }
    }
    uscita?.let { (nome, testo, esci) -> ConfermaDialog("Uscire da $nome?", testo, "Esci", false, { scope.launch { esci() } }) { uscita = null } }
}

@Composable
private fun AccessoAperto(icona: Painter, nome: String, sotto: String, onApri: () -> Unit, onEsci: () -> Unit) = Panel(onClick = onApri) {
    TestataScheda(icona, MaterialTheme.colorScheme.primary, nome, sotto) { TextButton(onEsci) { Text("Esci") } }
}
