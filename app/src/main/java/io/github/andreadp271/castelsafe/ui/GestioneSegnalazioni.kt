package io.github.andreadp271.castelsafe.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import io.github.andreadp271.castelsafe.data.Admin
import io.github.andreadp271.castelsafe.data.AppSettings
import io.github.andreadp271.castelsafe.data.Emergenze
import io.github.andreadp271.castelsafe.data.Gestione
import io.github.andreadp271.castelsafe.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import org.osmdroid.util.GeoPoint
import java.io.IOException

/** Controllo delle segnalazioni dei cittadini: solo le confermate compaiono sulla mappa. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GestioneSegnalazioni(nav: Nav, g: Gestione, onScaduta: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val chiusure = g === Admin.gestione || AppSettings.utenteFlow.collectAsState().value?.chiusure == true
    val coc = tokenCoc().isNotEmpty()
    var elenco by remember { mutableStateOf<List<JsonObject>?>(null) }
    var vediChiuse by rememberSaveable { mutableStateOf(false) }
    var attesa by remember { mutableStateOf(false) }
    var esito by remember { mutableStateOf<String?>(null) }
    var conferma by remember { mutableStateOf<JsonObject?>(null) }
    var chiusura by remember { mutableStateOf<JsonObject?>(null) }
    var foto by remember { mutableStateOf<ImageBitmap?>(null) }
    var alCoc by remember { mutableStateOf<JsonObject?>(null) }
    fun esegui(fatto: String? = null, blocco: suspend () -> Unit) {
        if (attesa) return
        attesa = true
        scope.launch {
            fun errore(e: Throwable) { if (e is Admin.NonAutorizzato) onScaduta() else esito = e.message ?: "Operazione non riuscita" }
            runCatching { blocco() }.onSuccess { esito = fatto }.onFailure(::errore)
            runCatching { g.segnalazioni() }.onSuccess { elenco = it }.onFailure(::errore) // anche dopo un rifiuto: forse l'ha cambiata un'altra persona
            attesa = false
        }
    }
    fun stato(s: JsonObject, nuovo: String, testo: String? = null) = esegui { g.segnalazione(s.s("id"), nuovo, s.s("stato"), testo); Repo.loadSegnalazioni(true) }
    LaunchedEffect(Unit) { esegui { } }

    @Composable
    fun SchedaSegnalazione(s: JsonObject) {
        val st = s.s("stato"); val tipo = tipoStrada(s.s("tipo")); val lat = s.d("lat"); val lon = s.d("lon")
        Panel {
            TestataScheda(ic(tipo.second), MaterialTheme.colorScheme.primary, tipo.first, dataOra(s.d("creata")?.toLong())) { StatoSegnalazione(st) }
            if (s.s("indirizzo").isNotEmpty()) Text(s.s("indirizzo"), Modifier.padding(top = 6.dp))
            if (s.s("testo").isNotEmpty()) Text(s.s("testo"), Modifier.padding(top = 4.dp))
            Muted("Da ${listOf(s.s("nome"), s.s("email")).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "un account eliminato" }}", Modifier.padding(top = 4.dp))
            AnteprimaChat(s.obj("chat"))
            if (s.s("scaduta") == "true") Muted("Non è più sulla mappa: sono passati 7 giorni. Se il problema c'è ancora, confermala di nuovo.", Modifier.padding(top = 4.dp))
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (st == "confermata") Button({ stato(s, "risolta") }, enabled = !attesa) { Text("Risolta") }
                if (st != "confermata") Button({ conferma = s }, enabled = !attesa) { Text("Conferma") } else OutlinedButton({ conferma = s }, enabled = !attesa) { Text("Conferma di nuovo") }
                if (st == "nuova" || st == "confermata") OutlinedButton({ stato(s, "scartata") }, enabled = !attesa) { Text("Scarta") }
                if (s.s("telefono").isNotEmpty()) OutlinedButton({ dial(ctx, s.s("telefono")) }) { Text("Chiama ${s.s("telefono")}") }
                val chat = s.obj("chat")
                if (chat != null || (st == "nuova" || st == "confermata") && s.s("email").isNotEmpty())
                    OutlinedButton({ nav.go("chat/${if (g === Admin.gestione) "admin" else "gestione"}/${s.s("id")}") }) { Text(if (chat == null) "Chiedi informazioni" else "Apri chat") }
                if (s.s("foto") == "true") OutlinedButton({
                    esegui { val b = g.foto(s.s("id")); foto = withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() } ?: throw IOException("La foto non si apre") }
                }, enabled = !attesa) { Text("Vedi foto") }
                if (lat != null && lon != null) {
                    OutlinedButton({ navigateTo(ctx, lat, lon, tipo.first) }) { Text("Vedi il punto") }
                    if (st == "nuova" || st == "confermata") {
                        if (chiusure) OutlinedButton({ chiusura = s }, enabled = !attesa) { Text("Crea chiusura") }
                        if (coc) OutlinedButton({ alCoc = s }, enabled = !attesa) { Text("Passa al COC") }
                    }
                }
            }
        }
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Muted("Sulla mappa vanno solo quelle confermate, senza il nome di chi le ha inviate, per 7 giorni dall'ultima conferma.")
            TextButton({ esegui { } }, enabled = !attesa) { Text(if (attesa) "Aggiorno…" else "Aggiorna") }
        }
        val l = elenco ?: return@LazyColumn
        val (aperte, chiuse) = l.partition { it.s("stato") == "nuova" || it.s("stato") == "confermata" }
        if (aperte.isEmpty()) item { Muted("Nessuna segnalazione aperta.") }
        items(aperte, key = { it.s("id") }) { SchedaSegnalazione(it) }
        if (chiuse.isNotEmpty()) item(key = "chiuse") {
            Panel(onClick = { vediChiuse = !vediChiuse }) {
                TestataScheda(ic("archivio"), MaterialTheme.colorScheme.onSurfaceVariant, "Chiuse (${chiuse.size})", "Risolte e scartate: si cancellano dopo 90 giorni") {
                    Icon(ic("giu"), if (vediChiuse) "Nascondi" else "Mostra", Modifier.size(18.dp).rotate(if (vediChiuse) 180f else 0f))
                }
            }
        }
        if (vediChiuse) items(chiuse, key = { it.s("id") }) { SchedaSegnalazione(it) }
    }
    conferma?.let { s ->
        var testo by remember(s) { mutableStateOf(s.s("testo")) }
        AlertDialog(
            { conferma = null }, title = { Text("Mostrare a tutti sulla mappa?") },
            text = {
                Column {
                    Text("${tipoStrada(s.s("tipo")).first} · ${s.s("indirizzo").ifEmpty { "senza indirizzo" }}")
                    OutlinedTextField(testo, { testo = it.take(500) }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Descrizione pubblica") }, minLines = 2,
                        supportingText = { Text("Togli nomi, telefoni e targhe." + if (s.s("foto") == "true") " La foto non viene pubblicata." else "") })
                }
            },
            confirmButton = { TextButton({ conferma = null; stato(s, "confermata", testo.trim()) }) { Text("Conferma") } },
            dismissButton = { TextButton({ conferma = null }) { Text("Annulla") } },
        )
    }
    alCoc?.let { s ->
        ConfermaDialog("Passare al COC?", "Diventa un'emergenza da gestire nell'area COC, con nome e telefono (se c'è) di chi l'ha inviata. Quando il COC la risolve, si chiude anche qui e sparisce dalla mappa." + if (s.s("foto") == "true") " La foto resta qui." else "", "Passa al COC", onOk = {
            esegui("Passata al COC.") {
                if (Emergenze.stato(true).obj("evento")?.s("aperto") != "true") throw IOException("Il COC non ha un'emergenza aperta")
                val tipo = s.s("tipo").takeIf { it in TIPI_SEGN } ?: "altro"
                Emergenze.segnalazioneNuova("origine" to s.s("id"), "tipo" to tipo, "gravita" to tipoDi(tipo).gravita, "testo" to s.s("testo"), "indirizzo" to s.s("indirizzo"), "lat" to s.d("lat"), "lon" to s.d("lon"),
                    "contatto" to kotlinx.serialization.json.JsonObject(mapOf("nome" to kotlinx.serialization.json.JsonPrimitive(s.s("nome")), "telefono" to kotlinx.serialization.json.JsonPrimitive(s.s("telefono")))))
            }
        }) { alCoc = null }
    }
    chiusura?.let { s ->
        EditorChiusura(null, attesa, { chiusura = null }, GeoPoint(s.d("lat")!!, s.d("lon")!!)) { f -> esegui("Chiusura salvata.") { g.salvaChiusura(f, null); chiusura = null } }
    }
    foto?.let { f ->
        FotoGrande(f) { foto = null }
    }
    // per ultimo: resta sopra l'editor
    esito?.let { AlertDialog({ esito = null }, text = { Text(it) }, confirmButton = { TextButton({ esito = null }) { Text("OK") } }) }
}

@Composable
internal fun FotoGrande(f: ImageBitmap, onChiudi: () -> Unit) =
    AlertDialog(onChiudi, text = { Image(f, "Foto della segnalazione", Modifier.fillMaxWidth()) }, confirmButton = { TextButton(onChiudi) { Text("Chiudi") } },
        modifier = Modifier.fillMaxWidth().padding(12.dp), properties = DialogProperties(usePlatformDefaultWidth = false))
