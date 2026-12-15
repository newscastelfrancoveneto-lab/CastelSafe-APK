package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import io.github.andreadp271.castelsafe.data.SchedaRegione
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.AppSettings
import io.github.andreadp271.castelsafe.data.Emergenze
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private fun JsonObject.s(k: String) = this[k]?.takeIf { it !is kotlinx.serialization.json.JsonNull }?.jsonPrimitive?.contentOrNull.orEmpty()
private fun JsonObject.list(k: String): List<JsonObject> = (this[k] as? JsonArray)?.map { it.jsonObject }.orEmpty()

/** Gestione emergenze nativa: accesso (COC o squadra) e quadro della situazione. */
@Composable
fun EmergenzeScreen(nav: Nav) {
    var entrato by remember { mutableStateOf(AppSettings.emergenzeToken.isNotEmpty()) }
    Column(Modifier.fillMaxSize()) {
        Bar("Gestione emergenze", "COC e squadre", onBack = nav::back)
        if (entrato) EmergenzeStato(onEsci = { entrato = false }) else EmergenzeLogin(onEntrato = { entrato = true })
    }
}

@Composable
private fun EmergenzeLogin(onEntrato: () -> Unit) {
    val scope = rememberCoroutineScope()
    var coc by remember { mutableStateOf(false) }
    var segreto by remember { mutableStateOf("") }
    var errore by remember { mutableStateOf<String?>(null) }
    var attesa by remember { mutableStateOf(false) }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf(false to "Squadra", true to "COC").forEachIndexed { i, (v, label) ->
                SegmentedButton(coc == v, { coc = v; segreto = ""; errore = null }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
            }
        }
        OutlinedTextField(
            segreto, { segreto = it; errore = null }, Modifier.fillMaxWidth(),
            label = { Text(if (coc) "Password COC" else "Codice squadra") }, singleLine = true,
            visualTransformation = if (coc) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            isError = errore != null, supportingText = { errore?.let { Text(it) } },
        )
        Button(
            onClick = {
                attesa = true
                scope.launch {
                    runCatching { Emergenze.login(coc, segreto) }
                        .onSuccess { onEntrato() }
                        .onFailure { errore = it.message ?: "Accesso non riuscito" }
                    attesa = false
                }
            },
            enabled = segreto.isNotBlank() && !attesa, modifier = Modifier.fillMaxWidth(),
        ) { Text(if (attesa) "Accesso…" else "Entra") }
    }
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
private fun EmergenzeStato(onEsci: () -> Unit) {
    val scope = rememberCoroutineScope()
    var st by remember { mutableStateOf<JsonObject?>(null) }
    var errore by remember { mutableStateOf<String?>(null) }
    var carico by remember { mutableStateOf(false) }
    fun ricarica() {
        scope.launch {
            carico = true
            runCatching { Emergenze.stato() }
                .onSuccess { st = it; errore = null }
                .onFailure { if (it is Emergenze.NonAutorizzato) onEsci() else errore = it.message }
            carico = false
        }
    }
    LaunchedEffect(Unit) { ricarica() }
    val ctx = LocalContext.current
    var bozza by remember { mutableStateOf<SchedaRegione.Scheda?>(null) }
    var erroreScheda by remember { mutableStateOf<String?>(null) }
    val scegli = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching { SchedaRegione.leggi(ctx, uri) }
                .onSuccess { bozza = it; erroreScheda = if (it == null) "Il file non sembra una scheda di accreditamento squadra." else null }
                .onFailure { erroreScheda = "Impossibile leggere il PDF." }
        }
    }
    bozza?.let { b ->
        AlertDialog(
            onDismissRequest = { bozza = null },
            title = { Text("Importa scheda") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(b.provenienza, fontWeight = FontWeight.SemiBold)
                    Muted("Caposquadra: ${b.capo.ifEmpty { "—" }} · ${b.telefono.ifEmpty { "—" }}")
                    Muted("${b.membri.size} persone: ${b.membri.joinToString(", ")}")
                    if (b.mezzi.isNotEmpty()) Muted("Mezzi: ${b.mezzi.joinToString("; ")}")
                    if (b.attrezzi.isNotEmpty()) Muted("Dotazioni: ${b.attrezzi.joinToString("; ")}")
                    Text("Sostituisce persone, mezzi e dotazioni attuali della squadra.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton({
                    scope.launch {
                        runCatching { Emergenze.importaScheda(b) }
                            .onSuccess { bozza = null; ricarica() }
                            .onFailure { if (it is Emergenze.NonAutorizzato) onEsci() else { erroreScheda = it.message; bozza = null } }
                    }
                }) { Text("Importa") }
            },
            dismissButton = { TextButton({ bozza = null }) { Text("Annulla") } },
        )
    }
    val d = st
    PullToRefreshBox(carico, ::ricarica, Modifier.fillMaxSize()) {
        LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            errore?.let { e -> item { Panel { Text("Impossibile aggiornare: $e", color = MaterialTheme.colorScheme.error) } } }
            if (d != null) {
                val coc = d.s("ruolo") == "coc"
                val postazioni = d.list("postazioni").associate { it.s("id") to it.s("nome") }
                item { Muted(if (coc) "Accesso come COC" else "Accesso come squadra") }

                val aperte = d.list("richieste").filter { it["gestita"].let { g -> g == null || g is kotlinx.serialization.json.JsonNull } }
                if (aperte.isNotEmpty()) {
                    item { SectionTitle(if (coc) "Richieste aperte" else "Le mie richieste in attesa") }
                    item {
                        Panel {
                            aperte.forEach { r ->
                                Text(Emergenze.richiesteNomi[r.s("tipo")] ?: r.s("tipo"), fontWeight = FontWeight.SemiBold)
                                Muted(listOf(r.s("squadra"), r.s("testo")).filter { it.isNotEmpty() }.joinToString(" · "))
                            }
                        }
                    }
                }

                item { SectionTitle(if (coc) "Squadre" else "La mia squadra") }
                items(d.list("squadre")) { sq ->
                    Panel {
                        Text(sq.s("nome"), fontWeight = FontWeight.SemiBold)
                        Muted(listOf(Emergenze.statiNomi[sq.s("stato")] ?: sq.s("stato"), postazioni[sq.s("postazione_id")] ?: "senza postazione", sq.s("provenienza"))
                            .filter { it.isNotEmpty() }.joinToString(" · "))
                    }
                }
                if (!coc) {
                    item {
                        OutlinedButton({ scegli.launch(arrayOf("application/pdf")) }, Modifier.fillMaxWidth()) { Text("Importa scheda (PDF della Regione)") }
                        erroreScheda?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                    }
                }
                if (!coc && d.list("altre").isNotEmpty()) {
                    item { SectionTitle("Altre squadre") }
                    items(d.list("altre")) { sq ->
                        Panel {
                            Text(sq.s("nome"), fontWeight = FontWeight.SemiBold)
                            Muted(listOf(Emergenze.statiNomi[sq.s("stato")] ?: sq.s("stato"), postazioni[sq.s("postazione_id")] ?: "senza postazione").joinToString(" · "))
                        }
                    }
                }

                val msgs = d.list("messaggi").takeLast(10).reversed()
                if (msgs.isNotEmpty()) {
                    item { SectionTitle("Messaggi") }
                    item { Panel { msgs.forEach { m -> Text(m.s("testo")); Spacer4() } } }
                }
            }
            item { TextButton({ scope.launch { Emergenze.logout(); onEsci() } }, Modifier.fillMaxWidth()) { Text("Esci") } }
            item { Muted("Per ora la schermata è di sola lettura: modifiche, richieste, presenze e diario arrivano nei prossimi passi. La pagina web resta disponibile.") }
        }
    }
}

@Composable
private fun Spacer4() = androidx.compose.foundation.layout.Spacer(Modifier.padding(2.dp))
