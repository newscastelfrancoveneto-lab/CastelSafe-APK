package io.github.andreadp271.castelsafe.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.autofill.AutofillNode
import androidx.compose.ui.autofill.AutofillType
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalAutofill
import androidx.compose.ui.platform.LocalAutofillTree
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import io.github.andreadp271.castelsafe.data.Admin
import io.github.andreadp271.castelsafe.data.AppSettings
import io.github.andreadp271.castelsafe.data.Emergenze
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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
        EmergenzeLogin(onEntrato = { entrato = true }, onAdmin = { nav.go("admin") })
    }
}

/** Accesso unico: squadra (QR o codice) oppure utente e password: utente «coc» per il COC, qualsiasi altro è l'admin. */
@Composable
@OptIn(ExperimentalComposeUiApi::class)
internal fun EmergenzeLogin(onEntrato: () -> Unit, onAdmin: () -> Unit) {
    val scope = rememberCoroutineScope()
    var ruolo by remember { mutableIntStateOf(0) } // 0 squadra, 1 COC o admin
    val gestione = ruolo == 1
    var utente by remember { mutableStateOf("") }
    val coc = gestione && utente.trim().equals("coc", ignoreCase = true)
    val admin = gestione && utente.isNotBlank() && !coc
    var segreto by remember { mutableStateOf("") }
    var vedi by remember { mutableStateOf(false) } // occhio: password in chiaro
    var errore by remember { mutableStateOf<String?>(null) }
    var attesa by remember { mutableStateOf(false) }
    fun entra(daQr: String? = null) {
        val chi = if (daQr != null) false else coc
        val cosa = daQr ?: segreto
        if (cosa.isBlank() || attesa || (gestione && daQr == null && utente.isBlank())) return
        attesa = true
        scope.launch {
            runCatching { if (admin && daQr == null) Admin.login(utente, cosa) else Emergenze.login(chi, cosa) }
                .onSuccess { if (admin && daQr == null) onAdmin() else onEntrato() }
                .onFailure { errore = (if (daQr != null) "QR letto, ma l'accesso non è riuscito: " else "") + (it.message ?: "Accesso non riuscito") }
            attesa = false
        }
    }
    val ctx = LocalContext.current
    fun daTesto(testo: String?) {
        if (testo == null) return
        val c = codiceDaQr(testo)
        if (c == null) { ruolo = 0; errore = "Questo QR non è un invito per una squadra."; return }
        ruolo = 0; segreto = c; errore = null
        entra(c)
    }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { r -> daTesto(r.contents) }
    val foto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            val t = withContext(Dispatchers.Default) { leggiQrDaFoto(ctx, uri) }
            if (t == null) { ruolo = 0; errore = "Nessun QR trovato nella foto: riprova con un'immagine più nitida." } else daTesto(t)
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(screenPadding)) {
        Panel {
            TestataScheda(ic("protezione"), MaterialTheme.colorScheme.primary, "Accesso riservato", "Per il COC e per le squadre di protezione civile")
            Spacer(Modifier.height(16.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Squadra", "COC / Admin").forEachIndexed { i, label ->
                    SegmentedButton(ruolo == i, { ruolo = i; segreto = ""; utente = ""; errore = null }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (!gestione) {
                Button({
                    scanner.launch(ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE).setPrompt("Inquadra il QR d'invito della squadra")
                        .setBeepEnabled(false).setOrientationLocked(false))
                }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !attesa) {
                    Icon(ic("qr"), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Inquadra il QR d'invito")
                }
                TextButton({ foto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, Modifier.fillMaxWidth(), enabled = !attesa) {
                    Text("Usa una foto o uno screenshot del QR")
                }
                Muted("oppure scrivi il codice", Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }
            if (gestione) OutlinedTextField(
                utente, { utente = it; errore = null }, Modifier.fillMaxWidth().padding(bottom = 8.dp)  .autofill(AutofillType.Username) { utente = it },
                label = { Text("Utente") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Next),
            )
            OutlinedTextField(
                segreto, { segreto = it; errore = null }, Modifier.fillMaxWidth().then(if (gestione) Modifier.autofill(AutofillType.Password) { segreto = it } else Modifier),
                label = { Text(if (gestione) "Password" else "Codice della squadra") }, singleLine = true,
                visualTransformation = if (ruolo != 0 && !vedi) PasswordVisualTransformation() else VisualTransformation.None,
                trailingIcon = if (ruolo != 0) { {
                    IconButton({ vedi = !vedi }) {
                        Icon(if (vedi) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (vedi) "Nascondi la password" else "Mostra la password")
                    }
                } } else null,
                keyboardOptions = KeyboardOptions(capitalization = if (ruolo != 0) KeyboardCapitalization.None else KeyboardCapitalization.Characters, imeAction = ImeAction.Go),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onGo = { entra() }),
                isError = errore != null,
                supportingText = if (gestione && errore == null) null else { { Text(errore ?: "Il codice di 6 caratteri ricevuto con l'invito.") } },
            )
            Spacer(Modifier.height(8.dp))
            (if (gestione) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()).let { col ->
            Button({ entra() }, Modifier.fillMaxWidth(), enabled = segreto.isNotBlank() && (!gestione || utente.isNotBlank()) && !attesa, colors = col) { Text(if (attesa) "Accesso…" else "Entra") } }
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
    val ctx = LocalContext.current
    var noti by remember { mutableStateOf<Set<String>?>(null) } // richieste (COC) o messaggi (squadra) già visti
    var wizard by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var guidaVista by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { coloriDaltonici = AppSettings.daltonici }

    suspend fun carica() {
        runCatching { Emergenze.stato() }
            .onSuccess {
                st = it; aggiornato = adesso()
                val coc = it.s("ruolo") == "coc"
                val ids = (if (coc) it.list("richieste").filter { r -> r["gestita"].let { g -> g == null || g is kotlinx.serialization.json.JsonNull } }
                    else it.list("messaggi").filter { m -> m["letto"].let { l -> l == null || l is kotlinx.serialization.json.JsonNull } }).map { x -> x.s("id") }
                val nuovi = noti?.let { n -> ids.filter { x -> x !in n } }.orEmpty()
                noti = noti.orEmpty() + ids
                val rientri = if (coc) it.list("richieste").filter { r -> r.s("id") in nuovi && r.s("tipo") == "rientro" }.map { r -> r.s("squadra") } else emptyList()
                if (nuovi.isNotEmpty()) {
                    suonaAvviso(ctx)
                    scope.launch { snack.showSnackbar(if (rientri.isNotEmpty()) "${rientri.joinToString(", ")}: intervento concluso, decidi dove mandarla" else if (coc) (if (nuovi.size == 1) "Nuova richiesta da una squadra" else "${nuovi.size} nuove richieste dalle squadre") else "Nuovo messaggio dal COC") }
                }
                // primo accesso di una squadra senza dati: si parte guidati, come sul web
                val s0 = it.list("squadre").firstOrNull()
                if (!coc && !guidaVista && s0 != null && s0.s("capo").isEmpty() && s0.strs("membri").isEmpty()) wizard = false
                guidaVista = true
            }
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
    val em = d?.let { Em(it, esegui, { f -> dialogo = f }, { m -> scope.launch { snack.showSnackbar(m) } }, { n -> wizard = n }) }
    val sotto = when {
        em == null -> "Caricamento…"
        em.coc -> "Sala COC · aggiornato alle ${ora(aggiornato)}"
        else -> "${em.sq.nome().ifEmpty { "Squadra" }} · aggiornato alle ${ora(aggiornato)}"
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Bar("Gestione emergenze", sotto, onBack = onBack, actions = {
                IconButton({ dialogo = { chiudi -> ConfermaDialog("Esci", "Uscire dal gestionale? Per rientrare servirà di nuovo ${if (em?.coc == true) "la password" else "il codice"}.", "Esci", false, onLogout, chiudi) } }) {
                    Icon(ic("esci"), "Esci dal gestionale")
                }
            })
            if (em == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (em.coc && !em.aperto) {
                Box(Modifier.weight(1f)) { EmergenzeChiusa(em) }
            } else {
                val voci = if (em.coc) listOf("Emergenze", "Squadre", "Postazioni", "COC", "Diario", "Mappa") else listOf("La squadra", "Mappa")
                val t = tab.coerceIn(0, voci.lastIndex)
                Box(Modifier.weight(1f).clipToBounds()) { key(t) {
                    if (voci[t] == "Mappa") {
                        MappaEm(em) { lat, lon ->
                            // tenendo premuto sulla mappa: una postazione o un'emergenza
                            em.mostra { c -> ScegliDialog("Cosa aggiungi qui?", listOf("segn" to "Emergenza (una segnalazione)", "post" to "Postazione"),
                                onScelta = { v -> if (v == "segn") nuovaEmergenza(em, lat, lon) else modificaPostazione(em, null, lat, lon) }, onChiudi = c) }
                        }
                    } else {
                        PullToRefreshBox(carico, { scope.launch { carico = true; carica(); carico = false } }, Modifier.fillMaxSize()) {
                            LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (em.coc) richiesteAperte(em)
                                when (voci[t]) {
                                    "Emergenze" -> cocEmergenze(em) { tab = voci.lastIndex; em.avviso("Tieni premuto sulla mappa nel punto dell'emergenza.") }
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
                                if (v == "Emergenze" && em.segnAperte.isNotEmpty()) BadgedBox({ Badge(containerColor = if (em.segnAperte.any { it.s("gravita") == "rosso" }) Color(0xFFDC2626) else MaterialTheme.colorScheme.secondary) { Text("${em.segnAperte.size}") } }) { Icon(ic(iconaTab(v)), null, Modifier.size(24.dp)) }
                                else if (v == "Squadre" && aperte > 0) BadgedBox({ Badge { Text("$aperte") } }) { Icon(ic(iconaTab(v)), null, Modifier.size(24.dp)) } else Icon(ic(iconaTab(v)), null, Modifier.size(24.dp))
                            },
                            label = { Text(v, maxLines = 1) })
                    }
                }
            }
        }
        if (em != null) wizard?.let { n -> WizardSquadra(em, n) { wizard = null } }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = 88.dp))
        dialogo?.invoke { dialogo = null }
    }
}

private fun iconaTab(v: String): String = when (v) {
    "Emergenze" -> "pericolo"; "Postazioni" -> "pin"; "Squadre" -> "raccolta"; "COC" -> "phone"
    "Diario" -> "doc"; "Mappa" -> "mappa"; else -> "persona"
}

/** Fa riconoscere il campo ai gestori di password (Bitwarden…): l'autofill di Compose 1.7 non ha ancora l'API pubblica semplice. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Modifier.autofill(tipo: AutofillType, onFill: (String) -> Unit): Modifier {
    val nodo = remember { AutofillNode(listOf(tipo), onFill = onFill) }
    val autofill = LocalAutofill.current
    LocalAutofillTree.current += nodo
    return onGloballyPositioned { nodo.boundingBox = it.boundsInWindow() }
        .onFocusChanged { if (it.isFocused) autofill?.requestAutofillForNode(nodo) else autofill?.cancelAutofillForNode(nodo) }
}
