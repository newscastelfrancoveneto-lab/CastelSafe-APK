package io.github.andreadp271.castelsafe.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.core.view.WindowCompat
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

/** Colori della pagina web di gestione emergenze: bordeaux su fondo grigio chiaro, sempre chiari. */
private val WebColori = lightColorScheme(
    primary = Color(0xFF8D021F), onPrimary = Color.White, primaryContainer = Color(0xFFFCE8EC), onPrimaryContainer = Color(0xFF6B0117),
    secondaryContainer = Color(0xFFFCE8EC), onSecondaryContainer = Color(0xFF8D021F),
    background = Color(0xFFF1F5F9), onBackground = Color(0xFF1E293B), surface = Color.White, onSurface = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF64748B), outline = Color(0xFFCBD5E1), outlineVariant = Color(0xFFE2E8F0),
    surfaceContainerLow = Color.White, surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
    error = Color(0xFFDC2626), errorContainer = Color(0xFFFEF2F2), onErrorContainer = Color(0xFF991B1B),
    tertiaryContainer = Color(0xFFFFFBEB), onTertiaryContainer = Color(0xFF1E293B),
)

/** Gestione emergenze nativa, con lo stesso aspetto della pagina web per smartphone. */
@Composable
fun EmergenzeScreen(nav: Nav) {
    var entrato by remember { mutableStateOf(AppSettings.emergenzeToken.isNotEmpty()) }
    val scope = rememberCoroutineScope()
    // barra di stato con icone chiare sul bordeaux, poi si ripristina lo stile dell'app
    val view = LocalView.current
    DisposableEffect(Unit) {
        val ctrl = (view.context as? Activity)?.window?.let { WindowCompat.getInsetsController(it, view) }
        val prima = ctrl?.isAppearanceLightStatusBars
        ctrl?.isAppearanceLightStatusBars = false
        onDispose { if (prima != null) ctrl.isAppearanceLightStatusBars = prima }
    }
    MaterialTheme(colorScheme = WebColori, typography = MaterialTheme.typography) {
        Column(Modifier.fillMaxSize().background(WebColori.background)) {
            Testata(nav::back, if (entrato) ({ scope.launch { Emergenze.logout(); entrato = false } }) else null)
            if (entrato) EmergenzeStato(onEsci = { entrato = false }) else EmergenzeLogin(onEntrato = { entrato = true })
        }
    }
}

/** Barra bordeaux in alto: scudo, ritorno a CastelSafe, esci. */
@Composable
private fun Testata(onBack: () -> Unit, onEsci: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().background(WebColori.primary).statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Shield, null, Modifier.padding(start = 4.dp), tint = Color.White)
        Spacer(Modifier.weight(1f))
        Surface(onBack, shape = CircleShape, color = Color.White.copy(alpha = 0.18f), contentColor = Color.White) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(18.dp)); Text("CastelSafe", fontWeight = FontWeight.SemiBold)
            }
        }
        if (onEsci != null) {
            Spacer(Modifier.width(8.dp))
            Surface(onEsci, shape = CircleShape, color = Color.White.copy(alpha = 0.18f), contentColor = Color.White) {
                Icon(Icons.AutoMirrored.Filled.Logout, "Esci", Modifier.padding(8.dp).size(22.dp))
            }
        }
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
                Box(Modifier.weight(1f)) {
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
                            }
                        }
                    }
                }
                NavigationBar(containerColor = Color.White) {
                    voci.forEachIndexed { i, v ->
                        NavigationBarItem(t == i, { tab = i }, { Icon(iconaTab(v), null) },
                            label = { Text(if (v == "Postazioni") "$v (${em.postazioni.size - 1})" else if (v == "Squadre") "$v (${em.squadre.size})" else v, maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = WebColori.primary, selectedTextColor = WebColori.primary, indicatorColor = WebColori.primaryContainer))
                    }
                }
            }
            dialogo?.invoke { dialogo = null }
        }
        SnackbarHost(snack, Modifier.align(Alignment.BottomCenter))
    }
}

private fun iconaTab(v: String): ImageVector = when (v) {
    "Postazioni" -> Icons.Filled.Place; "Squadre" -> Icons.Filled.Groups; "COC" -> Icons.Filled.Phone
    "Diario" -> Icons.Filled.Description; "Mappa" -> Icons.Filled.Map; else -> Icons.Filled.Person
}
