package io.github.andreadp271.castelsafe.ui

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.andreadp271.castelsafe.R
import io.github.andreadp271.castelsafe.data.Account
import io.github.andreadp271.castelsafe.data.AppSettings
import io.github.andreadp271.castelsafe.data.Config
import io.github.andreadp271.castelsafe.data.Emergenze
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/** Tipi di segnalazione (nome, icona): stesse chiavi di TIPI in segnalazioni.py. */
internal val TIPI_STRADA = linkedMapOf(
    "strada" to ("Strada allagata" to "acqua"), "albero" to ("Albero o ramo caduto" to "albero"), "ostacolo" to ("Buca o ostacolo" to "cantiere"),
    "frana" to ("Frana o smottamento" to "pericolo"), "altro" to ("Altro" to "pin"),
)
internal fun tipoStrada(k: String) = TIPI_STRADA[k] ?: TIPI_STRADA.getValue("altro")

/** Stato di una segnalazione, come lo legge chi l'ha inviata. */
@Composable
internal fun StatoSegnalazione(stato: String) = when (stato) {
    "nuova" -> Etichetta("da controllare", MaterialTheme.colorScheme.onSurfaceVariant)
    "confermata" -> Etichetta("confermata", Color(0xFFB45309))
    "risolta" -> Etichetta("risolta", Color(0xFF15803D))
    else -> Etichetta("non confermata", MaterialTheme.colorScheme.error)
}

/** Segnalazioni dei cittadini: punto sulla mappa, poi tipo e descrizione. Serve un account; per le emergenze c'è il 112. */
@Composable
fun SegnalaScreen(nav: Nav) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val utente = AppSettings.utenteFlow.collectAsState().value
    var passo by rememberSaveable { mutableStateOf("inizio") } // inizio, mappa, dati
    var lat by rememberSaveable { mutableDoubleStateOf(Config.CENTER_LAT) }
    var lon by rememberSaveable { mutableDoubleStateOf(Config.CENTER_LON) }
    var tipo by rememberSaveable { mutableStateOf("") }
    var testo by rememberSaveable { mutableStateOf("") }
    var indirizzo by rememberSaveable { mutableStateOf("") }
    var telefono by rememberSaveable { mutableStateOf("") }
    var foto by rememberSaveable { mutableIntStateOf(0) } // 0 = nessuna; cambia a ogni nuova foto. Il JPEG sta in fileFoto
    var preparo by remember { mutableStateOf(false) }
    var inviata by rememberSaveable { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }
    var attesa by remember { mutableStateOf(false) }
    var mie by remember { mutableStateOf<List<JsonObject>?>(null) }
    fun indietro() { errore = null; when (passo) { "dati" -> passo = "mappa"; "mappa" -> passo = "inizio"; else -> nav.back() } }
    BackHandler(passo != "inizio") { indietro() }
    // anche tornando nell'app dalla mail: può esserci un messaggio nuovo
    LifecycleResumeEffect(utente?.token, passo) {
        if (utente != null && passo == "inizio") scope.launch { runCatching { Account.mieSegnalazioni() }.onSuccess { mie = it }.onFailure { errore = it.message } }
        onPauseOrDispose { }
    }

    Column(Modifier.fillMaxSize()) {
        Bar("Segnala", when (passo) { "mappa" -> "Dove si trova?"; "dati" -> "Che cosa succede?"; else -> "Strade allagate, alberi caduti, ostacoli" }, onBack = ::indietro)
        if (passo == "mappa") {
            SceltaPunto(lat, lon, Modifier.weight(1f)) { p -> lat = p.latitude; lon = p.longitude; indirizzo = ""; passo = "dati" }
            return@Column
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(screenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Panel {
                Text("Qualcuno è in pericolo? Chiama il 112", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                Muted("Le segnalazioni non vengono lette subito: non servono a chiedere soccorso.")
                TextButton({ nav.go("contatti") }) { Text("Numeri di emergenza") }
            }
            when {
                utente == null -> Panel {
                    Text("Serve un account", fontWeight = FontWeight.SemiBold)
                    Muted("Bastano nome, mail e password. Così chi controlla sa da chi arriva la segnalazione; sulla mappa il tuo nome non compare.")
                    Button({ nav.go("accesso") }, Modifier.padding(top = 8.dp)) { Text("Entra o crea account") }
                }
                passo == "inizio" -> {
                    if (inviata) Panel {
                        Text("Segnalazione inviata, grazie", fontWeight = FontWeight.SemiBold)
                        Muted("Compare sulla mappa solo dopo il controllo. Qui sotto ne segui lo stato.")
                    }
                    if (utente.segnala) Button({ inviata = false; tipo = ""; testo = ""; telefono = ""; foto = 0; passo = "mappa" }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Nuova segnalazione") }
                    else Muted("L'invio delle segnalazioni non è attivo sul tuo account.")
                    errore?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    mie?.takeIf { it.isNotEmpty() }?.let { l ->
                        SectionTitle("Le tue segnalazioni")
                        Muted("Quelle chiuse spariscono da qui dopo 7 giorni.")
                        l.forEach { g ->
                            Panel {
                                TestataScheda(ic(tipoStrada(g.s("tipo")).second), MaterialTheme.colorScheme.primary, tipoStrada(g.s("tipo")).first, dataOra(g.d("creata")?.toLong())) { StatoSegnalazione(g.s("stato")) }
                                if (g.s("indirizzo").isNotEmpty()) Muted(g.s("indirizzo"), Modifier.padding(top = 6.dp))
                                if (g.s("testo").isNotEmpty()) Text(g.s("testo"), Modifier.padding(top = 4.dp))
                                g.obj("chat")?.let { c -> AnteprimaChat(c); OutlinedButton({ nav.go("chat/mia/${g.s("id")}") }, Modifier.padding(top = 6.dp)) { Text("Apri chat") } }
                            }
                        }
                    }
                }
                else -> {
                    LaunchedEffect(lat, lon) { if (indirizzo.isEmpty()) indirizzo = Emergenze.indirizzoOsm(lat, lon).take(120) }
                    Panel {
                        ScegliTipo(tipo) { tipo = it; errore = null }
                        OutlinedTextField(testo, { testo = it.take(500); errore = null }, Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 3,
                            label = { Text(if (tipo == "altro") "Descrizione" else "Descrizione (facoltativa)") },
                            supportingText = { Text("Non scrivere nomi, telefoni o targhe: dopo il controllo la leggono tutti.") },
                            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences))
                        OutlinedTextField(indirizzo, { indirizzo = it.take(120) }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Indirizzo") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words))
                        OutlinedTextField(telefono, { telefono = it.take(20); errore = null }, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text("Telefono (facoltativo)") }, singleLine = true,
                            supportingText = { Text("Se vuoi essere ricontattato. Lo vedono solo chi controlla le segnalazioni e, se serve, il COC.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                        AllegaFoto(FOTO_NUOVA, foto, preparo, { preparo = it }, { errore = it }) { foto = it; errore = null }
                        errore?.let { Text(it, Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.error) }
                        Button({
                            attesa = true; errore = null
                            scope.launch {
                                runCatching {
                                    Account.segnala(tipo, testo.trim(), indirizzo.trim(), lat, lon, telefono.trim(), leggiFoto(ctx, FOTO_NUOVA, foto))
                                }
                                    .onSuccess { fileFoto(ctx, FOTO_NUOVA).delete(); foto = 0; inviata = true; passo = "inizio" }.onFailure { errore = it.message ?: "Invio non riuscito" }
                                attesa = false
                            }
                        }, Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 48.dp), enabled = !attesa && !preparo && tipo.isNotEmpty() && (tipo != "altro" || testo.isNotBlank())) { Text(if (attesa) "Invio…" else "Invia segnalazione") }
                    }
                }
            }
        }
    }
}

/** In share/, la cartella che FileProvider può passare all'app della fotocamera. */
internal fun fileFoto(ctx: Context, nome: String) = File(ctx.cacheDir, "share").apply { mkdirs() }.resolve(nome)
private const val FOTO_NUOVA = "segnalazione.jpg"

internal suspend fun leggiFoto(ctx: Context, nome: String, foto: Int): ByteArray? = if (foto == 0) null else
    withContext(Dispatchers.IO) { fileFoto(ctx, nome).takeIf { it.exists() }?.readBytes() } ?: throw IOException("La foto non c'è più: aggiungila di nuovo o toglila")

/** Foto al massimo di 1600 px, riscritta da zero: posizione, data e modello del telefono non restano nel file. */
private fun riduci(ctx: Context, uri: Uri): ByteArray {
    val cr = ctx.contentResolver
    val b = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(cr, uri)) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val k = maxOf(info.size.width, info.size.height) / 1600f
        if (k > 1) d.setTargetSize((info.size.width / k).toInt().coerceAtLeast(1), (info.size.height / k).toInt().coerceAtLeast(1))
    } else {
        // shortcut: su Android 8 una foto può restare girata di lato, leggere l'orientamento EXIF se qualcuno lo segnala
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) }
        o.inJustDecodeBounds = false; o.inSampleSize = 1
        while (maxOf(o.outWidth, o.outHeight) / o.inSampleSize > 1600) o.inSampleSize *= 2
        cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, o) } ?: throw IOException()
    }
    return ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
}

/** Foto facoltativa, scattata o scelta dalla galleria: la vede solo chi gestisce le segnalazioni. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AllegaFoto(nome: String, foto: Int, preparo: Boolean, onPreparo: (Boolean) -> Unit, onErrore: (String) -> Unit, onFoto: (Int) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    fun usa(uri: Uri) {
        onPreparo(true)
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { fileFoto(ctx, nome).writeBytes(riduci(ctx, uri)) } }
                .onSuccess { onFoto(foto + 1) }.onFailure { onErrore("Questa foto non si apre: provane un'altra.") }
            fileFoto(ctx, "scatto.jpg").delete()
            onPreparo(false)
        }
    }
    fun scatto() = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", fileFoto(ctx, "scatto.jpg"))
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) usa(scatto()) }
    fun scatta() { runCatching { camera.launch(scatto()) }.onFailure { onErrore("Non trovo un'app per la fotocamera: scegli una foto dalla galleria.") } }
    // il lettore di QR dichiara il permesso fotocamera: Android lo pretende anche per aprire l'app della fotocamera
    val permesso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { si -> if (si) scatta() else onErrore("Senza il permesso della fotocamera puoi scegliere una foto dalla galleria.") }
    val galleria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) usa(uri) }
    val anteprima by produceState<ImageBitmap?>(null, foto) {
        value = if (foto == 0) null else withContext(Dispatchers.IO) { BitmapFactory.decodeFile(fileFoto(ctx, nome).path)?.asImageBitmap() }
    }
    Column(Modifier.padding(top = 12.dp)) {
        Text("Foto (facoltativa)", fontWeight = FontWeight.SemiBold)
        Muted("La vede solo chi controlla le segnalazioni. Non esporti a pericoli per scattarla.")
        anteprima?.let { Image(it, "Foto allegata", Modifier.padding(top = 8.dp).heightIn(max = 220.dp)) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ permesso.launch(Manifest.permission.CAMERA) }, enabled = !preparo) { Text(if (preparo) "Preparo la foto…" else "Scatta") }
            OutlinedButton({ galleria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !preparo) { Text("Scegli dalla galleria") }
            if (foto > 0) TextButton({ fileFoto(ctx, nome).delete(); onFoto(0) }, enabled = !preparo) { Text("Togli") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScegliTipo(scelto: String, onScelta: (String) -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    TIPI_STRADA.forEach { (k, t) -> FilterChip(scelto == k, { onScelta(k) }, { Text(t.first) }, leadingIcon = { Icon(ic(t.second), null, Modifier.size(16.dp)) }) }
}

/** Mappa da spostare sotto un segnaposto fermo al centro. */
@Composable
private fun SceltaPunto(lat: Double, lon: Double, modifier: Modifier, onScelto: (GeoPoint) -> Unit) {
    val ctx = LocalContext.current
    val map = remember {
        MapView(ctx).apply {
            setMultiTouchControls(true); zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            sfondo("stradale"); controller.setZoom(16.0); controller.setCenter(GeoPoint(lat, lon))
        }
    }
    var posizione by remember { mutableStateOf<MyLocationNewOverlay?>(null) }
    val permesso = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> if (r.values.any { it }) posizione = enableLocation(map, posizione) }
    DisposableEffect(Unit) { map.onResume(); onDispose { posizione?.disableMyLocation(); map.onPause(); map.onDetach() } }
    Column(modifier) {
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            AndroidView({ map }, Modifier.fillMaxSize())
            // la punta del segnaposto è il centro della mappa
            Icon(ic("pin"), "Punto scelto", Modifier.align(Alignment.Center).size(44.dp).offset(y = (-20).dp), tint = Color(0xFF8D021F))
            // se il permesso c'è già, Android risponde subito senza chiedere nulla
            FloatingActionButton({ permesso.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }, Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                Icon(painterResource(R.drawable.ic_my_location), "La mia posizione")
            }
            Text("© OpenStreetMap contributors", Modifier.align(Alignment.BottomEnd).padding(4.dp), style = MaterialTheme.typography.labelSmall, color = Color(0xFF0078A8))
        }
        Muted("Sposta la mappa finché il segnaposto è nel punto giusto.", Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp))
        Button({ onScelto(GeoPoint(map.mapCenter.latitude, map.mapCenter.longitude)) }, Modifier.fillMaxWidth().padding(16.dp).heightIn(min = 48.dp)) { Text("È qui") }
    }
}
