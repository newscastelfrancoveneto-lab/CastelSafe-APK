package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.andreadp271.castelsafe.data.AppSettings
import io.github.andreadp271.castelsafe.data.Emergenze
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject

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
    var carico by remember { mutableStateOf(false) }
    var dialogo by remember { mutableStateOf<(@Composable (() -> Unit) -> Unit)?>(null) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var filtro by rememberSaveable { mutableStateOf("") }
    var diarioSq by rememberSaveable { mutableStateOf("") }
    val snack = remember { SnackbarHostState() }

    suspend fun carica() {
        runCatching { Emergenze.stato() }
            .onSuccess { st = it }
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
    Box(Modifier.fillMaxSize()) {
        if (d == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        } else {
            val em = Em(d, esegui, { dialogo = it }, { m -> scope.launch { snack.showSnackbar(m) } })
            val voci = if (em.coc) listOf("Squadre", "Postazioni", "COC", "Diario", "Mappa") else listOf("La squadra", "Mappa")
            val t = tab.coerceIn(0, voci.lastIndex)
            Column(Modifier.fillMaxSize()) {
                ScrollableTabRow(t, edgePadding = 8.dp) { voci.forEachIndexed { i, v -> Tab(t == i, { tab = i }, text = { Text(v) }) } }
                if (voci[t] == "Mappa") {
                    MappaEm(em) { lat, lon -> modificaPostazione(em, null, lat, lon) }
                } else {
                    PullToRefreshBox(carico, { scope.launch { carico = true; carica(); carico = false } }, Modifier.fillMaxSize()) {
                        LazyColumn(contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (em.coc) richiesteAperte(em)
                            when (voci[t]) {
                                "Squadre" -> cocSquadre(em, filtro) { filtro = it }
                                "Postazioni" -> cocPostazioni(em) { tab = voci.lastIndex; em.avviso("Tieni premuto sulla mappa dove vuoi la postazione.") }
                                "COC" -> cocDati(em)
                                "Diario" -> cocDiario(em, diarioSq) { diarioSq = it }
                                else -> squadraItems(em)
                            }
                            item { TextButton({ scope.launch { Emergenze.logout(); onEsci() } }, Modifier.fillMaxWidth()) { Text("Esci") } }
                        }
                    }
                }
            }
            dialogo?.invoke { dialogo = null }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
    }
}
