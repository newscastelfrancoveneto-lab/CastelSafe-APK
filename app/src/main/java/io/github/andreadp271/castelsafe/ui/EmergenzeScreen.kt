package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.andreadp271.castelsafe.data.AppSettings
import io.github.andreadp271.castelsafe.data.Emergenze
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

/** Gestione emergenze nativa (COC e squadre), con il tema e le barre del resto dell'app. */
@Composable
fun EmergenzeScreen(nav: Nav) {
    var entrato by remember { mutableStateOf(AppSettings.emergenzeToken.isNotEmpty()) }
    val scope = rememberCoroutineScope()
    if (entrato) EmergenzeStato(nav::back, onEsci = { entrato = false }, onLogout = { scope.launch { Emergenze.logout(); entrato = false } })
    else Column(Modifier.fillMaxSize()) {
        Bar("Gestione emergenze", "Portale COC e squadre", onBack = nav::back)
        EmergenzeLogin(onEntrato = { entrato = true })
    }
}

@Composable
private fun EmergenzeLogin(onEntrato: () -> Unit) {
    val scope = rememberCoroutineScope()
    var coc by remember { mutableStateOf(false) }
    var segreto by remember { mutableStateOf("") }
    var errore by remember { mutableStateOf<String?>(null) }
    var attesa by remember { mutableStateOf(false) }
    fun entra() {
        if (segreto.isBlank() || attesa) return
        attesa = true
        scope.launch {
            runCatching { Emergenze.login(coc, segreto) }
                .onSuccess { onEntrato() }
                .onFailure { errore = it.message ?: "Accesso non riuscito" }
            attesa = false
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(screenPadding)) {
        Panel {
            TestataScheda(Icons.Filled.Shield, MaterialTheme.colorScheme.primary, "Accesso riservato", "Per il COC e per le squadre di protezione civile")
            Spacer(Modifier.height(16.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(false to "Squadra", true to "COC").forEachIndexed { i, (v, label) ->
                    SegmentedButton(coc == v, { coc = v; segreto = ""; errore = null }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                segreto, { segreto = it; errore = null }, Modifier.fillMaxWidth(),
                label = { Text(if (coc) "Password del COC" else "Codice della squadra") }, singleLine = true,
                visualTransformation = if (coc) PasswordVisualTransformation() else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(capitalization = if (coc) KeyboardCapitalization.None else KeyboardCapitalization.Characters, imeAction = ImeAction.Go),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { entra() }),
                isError = errore != null,
                supportingText = { Text(errore ?: if (coc) "La password della sala operativa." else "Il codice di 6 caratteri ricevuto con l'invito.") },
            )
            Spacer(Modifier.height(8.dp))
            Button(::entra, Modifier.fillMaxWidth(), enabled = segreto.isNotBlank() && !attesa) { Text(if (attesa) "Accesso…" else "Entra") }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun EmergenzeStato(onBack: () -> Unit, onEsci: () -> Unit, onLogout: () -> Unit) {
    val scope = rememberCoroutineScope()
    var st by remember { mutableStateOf<JsonObject?>(null) }
    var aggiornato by remember { mutableStateOf(0L) }
    var carico by remember { mutableStateOf(false) }
    var dialogo by remember { mutableStateOf<(@Composable (() -> Unit) -> Unit)?>(null) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var filtro by rememberSaveable { mutableStateOf("") }
    var diarioSq by rememberSaveable { mutableStateOf("") }
    val snack = remember { SnackbarHostState() }

    suspend fun carica() {
        runCatching { Emergenze.stato() }
            .onSuccess { st = it; aggiornato = adesso() }
            .onFailure { if (it is Emergenze.NonAutorizzato) onEsci() else snack.showSnackbar("Impossibile aggiornare: ${it.message}") }
    }
    val lc = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(lc) {
        lc.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { carica(); delay(5000) } }
    }
    val esegui: (suspend () -> Unit) -> Unit = { blocco ->
        scope.launch {
            runCatching { blocco() }.onFailure { if (it is Emergenze.NonAutorizzato) onEsci() else snack.showSnackbar(it.message ?: "Operazione non riuscita") }
            carica()
        }
    }
    val d = st
    val em = d?.let { Em(it, esegui, { f -> dialogo = f }, { m -> scope.launch { snack.showSnackbar(m) } }) }
    val sotto = when {
        em == null -> "Caricamento…"
        em.coc -> "Sala COC · aggiornato alle ${ora(aggiornato)}"
        else -> "${em.sq.nome().ifEmpty { "Squadra" }} · aggiornato alle ${ora(aggiornato)}"
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Bar("Gestione emergenze", sotto, onBack = onBack, actions = {
                IconButton({ dialogo = { chiudi -> ConfermaDialog("Esci", "Uscire dal gestionale? Per rientrare servirà di nuovo ${if (em?.coc == true) "la password" else "il codice"}.", "Esci", false, onLogout, chiudi) } }) {
                    Icon(Icons.AutoMirrored.Filled.Logout, "Esci dal gestionale")
                }
            })
            if (em == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                val voci = if (em.coc) listOf("Squadre", "Postazioni", "COC", "Diario", "Mappa") else listOf("La squadra", "Mappa")
                val t = tab.coerceIn(0, voci.lastIndex)
                Box(Modifier.weight(1f).clipToBounds()) { key(t) {
                    if (voci[t] == "Mappa") {
                        MappaEm(em) { lat, lon -> modificaPostazione(em, null, lat, lon) }
                    } else {
                        PullToRefreshBox(carico, { scope.launch { carico = true; carica(); carico = false } }, Modifier.fillMaxSize()) {
                            LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (em.coc) richiesteAperte(em)
                                when (voci[t]) {
                                    "Squadre" -> cocSquadre(em, filtro) { filtro = it }
                                    "Postazioni" -> cocPostazioni(em) { tab = voci.lastIndex; em.avviso("Tieni premuto sulla mappa dove vuoi la postazione.") }
                                    "COC" -> cocDati(em)
                                    "Diario" -> cocDiario(em, diarioSq) { diarioSq = it }
                                    else -> squadraItems(em)
                                }
                            }
                        }
                    }
                } }
                NavigationBar {
                    val aperte = em.richieste.count { it["gestita"].let { g -> g == null || g is kotlinx.serialization.json.JsonNull } }
                    voci.forEachIndexed { i, v ->
                        NavigationBarItem(t == i, { tab = i },
                            icon = {
                                if (v == "Squadre" && aperte > 0) BadgedBox({ Badge { Text("$aperte") } }) { Icon(iconaTab(v), null) } else Icon(iconaTab(v), null)
                            },
                            label = { Text(v, maxLines = 1) })
                    }
                }
            }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
        dialogo?.invoke { dialogo = null }
    }
}

private fun iconaTab(v: String): ImageVector = when (v) {
    "Postazioni" -> Icons.Filled.Place; "Squadre" -> Icons.Filled.Groups; "COC" -> Icons.Filled.Call
    "Diario" -> Icons.Filled.Description; "Mappa" -> Icons.Filled.Map; else -> Icons.Filled.Person
}
