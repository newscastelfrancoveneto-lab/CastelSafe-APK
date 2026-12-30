package io.github.andreadp271.castelsafe.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Flood
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.AppSettings
import io.github.andreadp271.castelsafe.data.Notifier
import kotlinx.coroutines.launch

private data class Pagina(val icona: ImageVector, val titolo: String, val testo: String, val punti: List<String> = emptyList(), val passo: PassoNotifiche? = null)

/** Segnalazioni e account: nella guida completa, e da sole per chi l'aveva già vista prima che arrivassero. */
private val pagineAccount = listOf(
    Pagina(
        Icons.Filled.Campaign, "Segnala un problema",
        "Strada allagata, albero caduto, buca, frana: indica il punto sulla mappa e, se vuoi, aggiungi una foto.",
        listOf(
            "Il pulsante per segnalare è in Home, sotto il bollettino.",
            "Chi gestisce le segnalazioni la controlla e, se serve, ti scrive in chat.",
            "Se è confermata compare sulla mappa, senza il tuo nome e senza la foto.",
            "Qualcuno è in pericolo? Chiama il 112: le segnalazioni non vengono lette subito.",
        ),
    ),
    Pagina(
        Icons.Filled.Person, "Il tuo account",
        "Serve solo per inviare segnalazioni. Allerte, sensori, mappa e notifiche funzionano anche senza.",
        listOf(
            "Bastano nome e mail: ti arriva un codice, poi scegli la password.",
            "Lo trovi in alto a destra nella Home, con l'icona della persona.",
            "Lo stesso account vale anche sul sito.",
            "Le squadre di volontari entrano da lì con il QR o il codice del COC, senza account.",
        ),
    ),
)

private val pagine = listOf(
    Pagina(
        Icons.Filled.Home, "Benvenuto in CastelSafe",
        "La protezione civile di Castelfranco Veneto sempre con te: allerte, fiumi, avvisi e mappa, senza pubblicità e senza obbligo di account.",
        listOf("Scorri per scoprire cosa puoi fare.", "Puoi saltare: la guida si rivede da Opzioni."),
    ),
    Pagina(
        Icons.Filled.Warning, "Allerte meteo",
        "In Home trovi il bollettino della Protezione Civile del Veneto per la nostra zona (E1), per oggi e per domani.",
        listOf(
            "Ogni rischio ha il suo colore: idraulico, idrogeologico, temporali, vento, caldo, neve e ghiaccio.",
            "Verde: nessuna criticità. Poi giallo, arancione e rosso.",
            "Tocca il bollettino per i dettagli e le previsioni.",
        ),
    ),
    Pagina(
        Icons.Filled.Flood, "Fiumi e sensori",
        "Livelli dei fiumi, pioggia, vento e temperatura dalle stazioni ARPAV, aggiornati man mano che arrivano.",
        listOf(
            "I dati scorrono a carosello e si fermano su quelli sopra soglia o in rapida salita.",
            "La freccia ↗ ↘ → mostra la tendenza dell'ultima ora.",
            "Tocca la ★ accanto al nome per portare una stazione in cima.",
            "Tocca un valore per aprire la stazione, con grafico e storico.",
        ),
    ),
    Pagina(
        Icons.Filled.Place, "Mappa e avvisi",
        "La mappa mostra le aree di protezione civile, i corsi d'acqua e le strade o aree chiuse.",
        listOf(
            "Con i livelli accendi o spegni ogni elemento, compreso il radar che mostra dove sta piovendo.",
            "In Home, l'icona Avvisi accanto al telefono apre chiusure, divieti e pericoli, in corso e programmati.",
            "Tocca un punto sulla mappa per i dettagli e per navigare fin lì.",
        ),
    ),
    Pagina(
        Icons.Filled.Info, "Widget e guida",
        "Porta le informazioni più importanti nella schermata del telefono e sappi sempre cosa fare.",
        listOf(
            "Aggiungi i widget CastelSafe: allerta, grafico dei sensori e radar della pioggia.",
            "\"Cosa fare in caso di allerta\" ha i passi per ogni rischio, dal kit di emergenza ai numeri utili.",
            "In Opzioni cambi tema, schermata iniziale e controlli degli aggiornamenti.",
        ),
    ),
    *pagineAccount.toTypedArray(),
    Pagina(
        Icons.Filled.Notifications, "Ora le notifiche",
        "Nelle prossime pagine scegli cosa ricevere e come, per ogni cosa e per ogni livello. Ogni scelta vale subito e la cambi quando vuoi da Opzioni › Notifiche. Prima, i quattro modi:",
        passo = PassoNotifiche.MODI,
    ),
    Pagina(Icons.Filled.Notifications, "Permessi e batteria", "Senza il permesso le notifiche non arrivano. Alcuni telefoni chiudono le app in background: togli la restrizione di batteria per non perdere avvisi.", passo = PassoNotifiche.PERMESSI),
    Pagina(Icons.Filled.Warning, "Allerta meteo", "Il bollettino della Protezione Civile per la zona E1. Scegli come essere avvisato per ogni livello.", passo = PassoNotifiche.ALLERTA),
    Pagina(Icons.Filled.Flood, "Fiumi e sensori", "Livelli, pioggia, vento e temperatura delle stazioni ARPAV oltre le soglie.", passo = PassoNotifiche.SENSORI),
    Pagina(Icons.Filled.Place, "Avvisi e comunicazioni", "Nuove chiusure e divieti sulla mappa, e i messaggi diretti della Protezione Civile.", passo = PassoNotifiche.AVVISI),
    Pagina(Icons.Filled.Warning, "Temporali", "Le celle temporalesche che si avvicinano a Castelfranco, viste dal radar.", passo = PassoNotifiche.TEMPORALI),
    Pagina(Icons.Filled.Notifications, "Allarme sonoro", "Per le cose davvero gravi: una sirena che suona anche con il telefono in silenzioso.", passo = PassoNotifiche.ALLARME),
    Pagina(Icons.Filled.Notifications, "Ore di quiete", "Di notte le notifiche con suono possono arrivare in silenzio, tranne il rosso se vuoi.", passo = PassoNotifiche.QUIETE),
    Pagina(Icons.Filled.Home, "Tutto pronto", "Ecco cosa hai scelto.", passo = PassoNotifiche.RIEPILOGO),
)

/** Introduzione alle funzioni dell'app: al primo avvio e, su richiesta, da Opzioni. */
@Composable
fun Benvenuto(soloNovita: Boolean = false, onAccount: () -> Unit, onDone: () -> Unit) {
    val pagine = if (soloNovita) pagineAccount else pagine
    val dentro = AppSettings.utenteFlow.collectAsState().value != null || AppSettings.adminTokenFlow.collectAsState().value.isNotEmpty()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val stato = rememberPagerState { pagine.size }
    val ultima = stato.currentPage == pagine.lastIndex

    fun vai(i: Int) { scope.launch { stato.animateScrollToPage(i) } }
    BackHandler { if (stato.currentPage > 0) vai(stato.currentPage - 1) else onDone() }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth().height(48.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (!ultima) TextButton(onClick = onDone) { Text("Salta") }
            }

            HorizontalPager(stato, Modifier.weight(1f).fillMaxWidth()) { i ->
                val p = pagine[i]
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                        Icon(p.icona, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(p.titolo, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Text(p.testo, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                    Column(Modifier.fillMaxWidth().padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        p.punti.forEach { Row { Text("•", Modifier.padding(end = 10.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold); Text(it, style = MaterialTheme.typography.bodyMedium) } }
                    }
                    p.passo?.let { Column(Modifier.fillMaxWidth().padding(top = 16.dp)) { PassoNotificheContenuto(it, stato.currentPage) } }
                    Spacer(Modifier.height(8.dp))
                }
            }

            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                LinearProgressIndicator(progress = { (stato.currentPage + 1f) / pagine.size }, Modifier.fillMaxWidth())
                Text("${stato.currentPage + 1} di ${pagine.size}", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (ultima && !dentro) FilledTonalButton(onClick = onAccount, Modifier.fillMaxWidth().padding(bottom = 8.dp)) { Text("Entra o crea un account") }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (stato.currentPage > 0) OutlinedButton(onClick = { vai(stato.currentPage - 1) }, Modifier.weight(1f)) { Text("Indietro") }
                Button(onClick = { if (ultima) onDone() else vai(stato.currentPage + 1) }, Modifier.weight(1f)) { Text(if (!ultima) "Avanti" else if (soloNovita) "Fine" else "Inizia") }
            }
        }
    }
}
