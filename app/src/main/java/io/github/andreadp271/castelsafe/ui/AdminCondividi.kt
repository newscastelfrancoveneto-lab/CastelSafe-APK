package io.github.andreadp271.castelsafe.ui

import android.content.Intent
import android.graphics.*
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import io.github.andreadp271.castelsafe.data.Api
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import java.io.File
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Elemento aggiunto sull'immagine: testo, freccia o segnale. [x],[y] sono il centro (0..1), [s] la misura come frazione della larghezza. */
private class El(val tipo: Int, var x: Float, var y: Float, var s: Float, var rot: Float, var colore: Int, var testo: String = "", val bmp: Bitmap? = null)
private const val K_TESTO = 0; private const val K_FRECCIA = 1; private const val K_SEGNALE = 2

private val COLORI_IMG = listOf(0xFFDC2626.toInt(), 0xFFEAB308.toInt(), 0xFF111827.toInt(), 0xFFFFFFFF.toInt())

/** Le due didascalie come sul sito: giorni in alto, orari in basso (vuote se i campi non ci sono). */
private fun didascalie(p: JsonObject): Pair<String, String> {
    fun d(k: String) = p.str(k).split("-").takeIf { it.size == 3 }?.let { "${it[2]}/${it[1]}/${it[0]}" }.orEmpty()
    val d1 = d("startDate"); val d2 = d("endDate"); val o1 = p.str("startTime"); val o2 = p.str("endTime")
    val giorni = when { d1.isNotEmpty() && d2.isNotEmpty() && d1 != d2 -> "Dal $d1 al $d2"; d1.isNotEmpty() -> d1; else -> d2 }
    val ogni = if (p["daily"]?.jsonPrimitive?.booleanOrNull == true) "Ogni giorno dalle" else "Dalle"
    val ore = when { o1.isNotEmpty() && o2.isNotEmpty() -> "$ogni $o1 alle $o2"; o1.isNotEmpty() -> "Dalle $o1"; o2.isNotEmpty() -> "Fino alle $o2"; else -> "" }
    // chiusura continua su più giorni: «Dal 14/12/2026 dalle ore 08:00» / «al 20/12/2026 alle ore 10:00»
    if (p["daily"]?.jsonPrimitive?.booleanOrNull != true && d1.isNotEmpty() && d2.isNotEmpty() && d1 != d2 && o1.isNotEmpty() && o2.isNotEmpty())
        return "Dal $d1 dalle ore $o1" to "al $d2 alle ore $o2"
    return giorni to ore
}

private fun halo(c: Int) = if (c == 0xFFFFFFFF.toInt()) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()

private fun testoPaint(e: El, w: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = e.s * w; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }

/** Mezze misure dell'elemento (nel suo riferimento ruotato). */
private fun meta(e: El, w: Float): Pair<Float, Float> = when (e.tipo) {
    K_TESTO -> { val p = testoPaint(e, w); (p.measureText(e.testo.ifEmpty { " " }) / 2 + 8) to (e.s * w * 0.7f + 6) }
    K_FRECCIA -> (e.s * w / 2) to maxOf(e.s * w * 0.2f, 18f)
    else -> (e.s * w / 2) to (e.s * w / 2 * (e.bmp!!.height / e.bmp.width.toFloat()))
}

/** Maniglie dell'elemento selezionato, nel suo riferimento: 1 = ridimensiona (angolo), 2 = ruota (sopra). */
private fun maniglia(e: El, w: Float, tipo: Int): Pair<Float, Float> {
    val (hw, hh) = meta(e, w)
    return if (tipo == 1) hw to hh else 0f to (-hh - w * 0.06f)
}

private fun posSchermo(e: El, w: Float, h: Float, tipo: Int): Pair<Float, Float> {
    val (lx, ly) = maniglia(e, w, tipo); val r = Math.toRadians(e.rot.toDouble())
    return (e.x * w + lx * cos(r) - ly * sin(r)).toFloat() to (e.y * h + lx * sin(r) + ly * cos(r)).toFloat()
}

private class Man(var tipo: Int = 0, var hx: Float = 0f, var hy: Float = 0f, var s0: Float = 1f, var rot0: Float = 0f, var d0: Float = 1f, var a0: Float = 0f)

private fun disegnaEl(c: Canvas, e: El, w: Float, h: Float, selezionato: Boolean) {
    c.save(); c.translate(e.x * w, e.y * h); c.rotate(e.rot)
    when (e.tipo) {
        K_TESTO -> {
            val p = testoPaint(e, w)
            val y = e.s * w * 0.35f
            p.style = Paint.Style.STROKE; p.strokeWidth = e.s * w * 0.18f; p.color = halo(e.colore); c.drawText(e.testo, 0f, y, p)
            p.style = Paint.Style.FILL; p.color = e.colore; c.drawText(e.testo, 0f, y, p)
        }
        K_FRECCIA -> {
            val l = e.s * w; val t = maxOf(l * 0.07f, 4f); val tp = l * 0.3f
            val corpo = Path().apply { moveTo(-l / 2, 0f); lineTo(l / 2, 0f); moveTo(l / 2, 0f); lineTo(l / 2 - tp, -tp * 0.7f); moveTo(l / 2, 0f); lineTo(l / 2 - tp, tp * 0.7f) }
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
            p.strokeWidth = t + 4; p.color = halo(e.colore); c.drawPath(corpo, p)
            p.strokeWidth = t; p.color = e.colore; c.drawPath(corpo, p)
        }
        else -> { val (hw, hh) = meta(e, w); c.drawBitmap(e.bmp!!, null, RectF(-hw, -hh, hw, hh), Paint(Paint.FILTER_BITMAP_FLAG)) }
    }
    if (selezionato) {
        val (hw, hh) = meta(e, w)
        val blu = 0xFF2563EB.toInt()
        c.drawRect(-hw, -hh, hw, hh, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = blu; strokeWidth = 3f; pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f) })
        val (rx, ry) = maniglia(e, w, 2); val rr = w * 0.02f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.STROKE; p.color = blu; p.strokeWidth = 3f; c.drawLine(0f, -hh, rx, ry, p)
        for ((mx, my) in listOf(maniglia(e, w, 1), maniglia(e, w, 2))) {
            p.style = Paint.Style.FILL; p.color = blu; c.drawCircle(mx, my, rr, p)
            p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeWidth = 3f; c.drawCircle(mx, my, rr, p)
        }
    }
    c.restore()
}

private fun banda(c: Canvas, w: Float, h: Float, testo: String, alto: Boolean) {
    if (testo.isEmpty()) return
    val fs = w * 0.044f
    val bh = fs * 1.3f + 20f
    val y0 = if (alto) 0f else h - bh
    c.drawRect(0f, y0, w, y0 + bh, Paint().apply { color = 0x9E000000.toInt() })
    c.drawText(testo, w / 2, y0 + bh / 2 + fs * 0.35f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = fs; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER; setShadowLayer(4f, 0f, 1f, 0xB3000000.toInt()) })
}

private fun disegna(c: Canvas, w: Float, h: Float, base: Bitmap, els: List<El>, giorni: String, ore: String, sel: El?) {
    c.drawBitmap(base, null, RectF(0f, 0f, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
    banda(c, w, h, giorni, true); banda(c, w, h, ore, false)
    els.forEach { disegnaEl(c, it, w, h, it === sel) }
    // attribuzione obbligatoria dei dati e delle tessere della mappa (licenza ODbL)
    val fs = w * 0.018f; val t = "© OpenStreetMap contributors"
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = fs; color = 0xFF333333.toInt() }
    val tw = p.measureText(t) + fs
    val sopra = if (ore.isEmpty()) 0f else w * 0.044f * 1.3f + 20f + fs * 0.4f // sopra la fascia degli orari
    c.drawRect(w - tw, h - sopra - fs * 1.6f, w, h - sopra, Paint().apply { color = 0xD9FFFFFF.toInt() })
    c.drawText(t, w - tw + fs / 2, h - sopra - fs * 0.5f, p)
}

/** La zona chiusa sopra la mappa, come nell'immagine del sito: contorno bianco e rosso. */
private class EvidenzaOverlay(val dn: Float, val pezzi: List<Pezzo>) : Overlay() {
    private val pt = Point()
    private val bianco = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = 10 * dn; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val rosso = Paint(bianco).apply { color = 0xFFDC2626.toInt(); strokeWidth = 6 * dn }
    private val area = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0x59F87171 }
    override fun draw(c: Canvas, m: MapView, shadow: Boolean) {
        if (shadow) return
        pezzi.forEach { p ->
            if (p.tipo == "Point") { m.projection.toPixels(p.pts[0], pt); c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 11 * dn, Paint(area).apply { color = 0xFFF87171.toInt() }); c.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 11 * dn, Paint(rosso).apply { strokeWidth = 4 * dn }); return@forEach }
            val path = Path()
            p.tratto().forEachIndexed { i, g -> m.projection.toPixels(g, pt); if (i == 0) path.moveTo(pt.x.toFloat(), pt.y.toFloat()) else path.lineTo(pt.x.toFloat(), pt.y.toFloat()) }
            if (p.tipo == "Polygon") { c.drawPath(path, area); c.drawPath(path, rosso) } else { c.drawPath(path, bianco); c.drawPath(path, rosso) }
        }
    }
}

/**
 * Immagine da condividere per una chiusura, come sul sito: si inquadra la zona sulla mappa, si cattura, si aggiungono testo,
 * frecce e segnali stradali (cercati su Wikimedia Commons), si condivide l'immagine. Non salva né invia nulla al server.
 * shortcut: manca «Carica foto» (usare una propria foto al posto della mappa) e «Scarica»: la condivisione di Android offre già il salvataggio.
 */
@Composable
fun CondividiChiusura(feature: JsonObject, onChiudi: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dn = ctx.resources.displayMetrics.density
    val props = feature.props()
    val (giorni, ore) = remember { didascalie(props) }
    val pezzi = remember { (feature["geometry"] as? JsonObject)?.pezzi().orEmpty().mapIndexedNotNull { i, g -> daSalvato(i, g, null) } }
    var base by remember { mutableStateOf<Bitmap?>(null) }
    val els = remember { mutableStateListOf<El>() }
    var selezionato by remember { mutableStateOf<El?>(null) }
    var colore by remember { mutableIntStateOf(COLORI_IMG[0]) }
    var tick by remember { mutableIntStateOf(0) }
    val man = remember { Man() }
    var modificaTesto by remember { mutableStateOf<El?>(null) }
    var segnali by remember { mutableStateOf(false) }
    var errore by remember { mutableStateOf<String?>(null) }

    val map = remember {
        MapView(ctx).apply {
            setMultiTouchControls(true); zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            setTileSource(TileSourceFactory.MAPNIK)
            overlays.add(EvidenzaOverlay(dn, pezzi))
            val tutti = pezzi.flatMap { it.pts }
            controller.setZoom(14.0); controller.setCenter(tutti.firstOrNull() ?: GeoPoint(45.664, 11.958))
            if (tutti.size > 1) addOnFirstLayoutListener { _, _, _, _, _ ->
                zoomToBoundingBox(BoundingBox.fromGeoPoints(tutti).increaseByScale(1.5f), false)
            } else controller.setZoom(17.0)
        }
    }
    DisposableEffect(Unit) { map.onResume(); onDispose { map.onPause(); map.onDetach() } }

    fun aggiungi(e: El) { els += e; selezionato = e; tick++ }

    Dialog(onChiudi, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Bar(props.str("title").ifBlank { "Condividi chiusura" }, if (base == null) "Inquadra la zona" else "Aggiungi testo, frecce e segnali", onBack = onChiudi)
                val b = base
                Box(Modifier.fillMaxWidth().aspectRatio(if (b != null) b.width / b.height.toFloat() else 4 / 3f).clipToBounds()) {
                    if (b == null) {
                        AndroidView({ map }, Modifier.fillMaxSize())
                        Text("© OpenStreetMap contributors", Modifier.align(Alignment.BottomEnd).background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f))
                            .clickable { openUrl(ctx, "https://www.openstreetmap.org/copyright") }.padding(horizontal = 5.dp, vertical = 1.dp),
                            fontSize = 10.sp, color = androidx.compose.ui.graphics.Color(0xFF0078A8))
                    } else {
                        ComposeCanvas(Modifier.fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(onPress = { p ->
                                    val w = size.width.toFloat(); val h = size.height.toFloat()
                                    val prima = selezionato
                                    man.tipo = 0
                                    if (prima != null) for (t in 1..2) {
                                        val (hx, hy) = posSchermo(prima, w, h, t)
                                        if (hypot(p.x - hx, p.y - hy) < 28 * dn) {
                                            val cx = prima.x * w; val cy = prima.y * h
                                            man.tipo = t; man.hx = hx; man.hy = hy; man.s0 = prima.s; man.rot0 = prima.rot
                                            man.d0 = hypot(hx - cx, hy - cy).coerceAtLeast(1f); man.a0 = Math.toDegrees(kotlin.math.atan2((hy - cy).toDouble(), (hx - cx).toDouble())).toFloat()
                                            return@detectTapGestures
                                        }
                                    }
                                    selezionato = els.lastOrNull { e ->
                                        val (hw, hh) = meta(e, w)
                                        val dx = p.x - e.x * w; val dy = p.y - e.y * h
                                        val r = Math.toRadians(-e.rot.toDouble())
                                        val lx = dx * cos(r) - dy * sin(r); val ly = dx * sin(r) + dy * cos(r)
                                        kotlin.math.abs(lx) <= hw + 12 * dn && kotlin.math.abs(ly) <= hh + 12 * dn
                                    }
                                    tick++
                                    val ora = selezionato
                                    if (ora != null && ora === prima && ora.tipo == K_TESTO) tryAwaitRelease().also { if (it) modificaTesto = ora }
                                })
                            }
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, rot ->
                                    val e = selezionato ?: return@detectTransformGestures
                                    if (man.tipo != 0) {
                                        man.hx += pan.x; man.hy += pan.y
                                        val cx = e.x * size.width; val cy = e.y * size.height
                                        if (man.tipo == 1) e.s = (man.s0 * hypot(man.hx - cx, man.hy - cy) / man.d0).coerceIn(0.03f, 1.2f)
                                        else e.rot = man.rot0 + Math.toDegrees(kotlin.math.atan2((man.hy - cy).toDouble(), (man.hx - cx).toDouble())).toFloat() - man.a0
                                        tick++
                                        return@detectTransformGestures
                                    }
                                    e.x += pan.x / size.width; e.y += pan.y / size.height
                                    e.s = (e.s * zoom).coerceIn(0.03f, 1.2f); e.rot += rot
                                    tick++
                                }
                            }) {
                            tick.let { _ -> }
                            drawIntoCanvas { disegna(it.nativeCanvas, size.width, size.height, b, els, giorni, ore, selezionato) }
                        }
                    }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    errore?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (b == null) {
                        Muted("Sposta e zooma la mappa per inquadrare l'area, poi tocca «Cattura».")
                        Button({
                            val bmp = Bitmap.createBitmap(map.width, map.height, Bitmap.Config.ARGB_8888)
                            map.draw(android.graphics.Canvas(bmp)); base = bmp
                        }, Modifier.fillMaxWidth()) { Text("Cattura") }
                    } else {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ val e = El(K_TESTO, 0.5f, 0.5f, 0.07f, 0f, colore, "Testo"); aggiungi(e); modificaTesto = e }) { Text("Testo") }
                            OutlinedButton({ aggiungi(El(K_FRECCIA, 0.5f, 0.5f, 0.25f, 0f, colore)) }) { Text("Freccia") }
                            OutlinedButton({ segnali = true }) { Text("Segnale") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            COLORI_IMG.forEach { c ->
                                Box(Modifier.size(32.dp).clip(CircleShape).background(androidx.compose.ui.graphics.Color(c))
                                    .border(if (colore == c) 3.dp else 1.dp, if (colore == c) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                                    .clickable { colore = c; selezionato?.let { s -> if (s.tipo != K_SEGNALE) { s.colore = c; tick++ } } })
                            }
                            Spacer(Modifier.weight(1f))
                            TextButton({ selezionato?.let { els.remove(it); selezionato = null; tick++ } }, enabled = selezionato != null) { Text("Elimina", color = MaterialTheme.colorScheme.error) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            val s = selezionato
                            OutlinedButton({ s?.let { it.s = (it.s / 1.15f).coerceAtLeast(0.03f); tick++ } }, enabled = s != null) { Text("−") }
                            OutlinedButton({ s?.let { it.s = (it.s * 1.15f).coerceAtMost(1.2f); tick++ } }, enabled = s != null) { Text("+") }
                            OutlinedButton({ s?.let { it.rot -= 15f; tick++ } }, enabled = s != null) { Text("⟲") }
                            OutlinedButton({ s?.let { it.rot += 15f; tick++ } }, enabled = s != null) { Text("⟳") }
                            Text("misura e rotazione", style = MaterialTheme.typography.bodySmall)
                        }
                        Muted("Tocca un elemento per sceglierlo e trascinalo per spostarlo. Il pallino in basso a destra lo ridimensiona, quello sopra lo ruota (o usa due dita, o i pulsanti). Un secondo tocco su un testo lo modifica.")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ base = null; els.clear(); selezionato = null }) { Text("Ricattura") }
                            Button({
                                scope.launch {
                                    errore = null
                                    runCatching {
                                        withContext(Dispatchers.Default) {
                                            val w = 1600; val h = (1600f * b.height / b.width).toInt()
                                            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                            disegna(android.graphics.Canvas(out), w.toFloat(), h.toFloat(), b, els, giorni, ore, null)
                                            val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
                                            File(dir, "chiusura.png").also { f -> f.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                                        }
                                    }.onSuccess { f ->
                                        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
                                        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, props.str("title"))
                                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Condividi chiusura"))
                                    }.onFailure { errore = "Impossibile generare l'immagine: ${it.message}" }
                                }
                            }, Modifier.weight(1f)) { Text("Condividi") }
                        }
                    }
                }
            }
        }
    }

    modificaTesto?.let { e ->
        var t by remember(e) { mutableStateOf(e.testo) }
        AlertDialog(onDismissRequest = { modificaTesto = null }, title = { Text("Testo") },
            text = { OutlinedTextField(t, { t = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { TextButton({ e.testo = t; modificaTesto = null; tick++ }) { Text("Ok") } },
            dismissButton = { TextButton({ modificaTesto = null }) { Text("Annulla") } })
    }
    if (segnali) SelettoreSegnali({ segnali = false }) { bmp -> segnali = false; aggiungi(El(K_SEGNALE, 0.5f, 0.5f, 0.18f, 0f, Color.WHITE, bmp = bmp)) }
}

private val CATEGORIE_SEGNALI = listOf(
    "Tutti" to "Diagrams of road signs of Italy", "Divieto" to "Diagrams of prohibitory road signs of Italy", "Obbligo" to "Diagrams of mandatory road signs of Italy",
    "Pericolo" to "Diagrams of warning road signs of Italy", "Precedenza" to "Diagrams of priority road signs of Italy",
    "Lavori in corso" to "Diagrams of temporary road signs of Italy", "Autostrada" to "Diagrams of motorway signs of Italy",
    "Segnaletica orizzontale" to "Diagrams of road markings of Italy")
private const val ESCLUSIONI = """-deepcategory:"Diagrams of historic road signs of Italy" -incategory:"Diagrams of road signs of Italy obsoleted by SVG replacement""""

private class Segnale(val url: String)

private suspend fun cercaSegnali(cat: String, testo: String, continua: Map<String, String>?): Pair<List<Segnale>, Map<String, String>?> = withContext(Dispatchers.IO) {
    val q = "deepcategory:\"$cat\" $ESCLUSIONI" + if (testo.isNotBlank()) " ${testo.trim()}" else ""
    val url = "https://commons.wikimedia.org/w/api.php".toHttpUrl().newBuilder()
        .addQueryParameter("action", "query").addQueryParameter("format", "json").addQueryParameter("generator", "search")
        .addQueryParameter("gsrsearch", q).addQueryParameter("gsrnamespace", "6").addQueryParameter("gsrlimit", "30")
        .addQueryParameter("prop", "imageinfo").addQueryParameter("iiprop", "url").addQueryParameter("iiurlwidth", "150")
        .apply { continua?.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
    Api.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
        if (!r.isSuccessful) throw java.io.IOException("Wikimedia: HTTP ${r.code}")
        val o = Api.json.parseToJsonElement(r.body!!.string()).jsonObject
        val pagine = (o["query"]?.jsonObject?.get("pages") as? JsonObject)?.values.orEmpty().map { it.jsonObject }
            .sortedBy { it["index"]?.jsonPrimitive?.intOrNull ?: 0 }
        val lista = pagine.mapNotNull { p -> ((p["imageinfo"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("thumburl")?.jsonPrimitive?.contentOrNull?.let(::Segnale) }
        lista to (o["continue"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.content }
    }
}

@Composable
private fun SelettoreSegnali(onChiudi: () -> Unit, onScelto: (Bitmap) -> Unit) {
    val scope = rememberCoroutineScope()
    var cat by remember { mutableIntStateOf(0) }
    var testo by remember { mutableStateOf("") }
    val risultati = remember { mutableStateListOf<Segnale>() }
    val immagini = remember { HashMap<String, Bitmap>() }
    var continua by remember { mutableStateOf<Map<String, String>?>(null) }
    var stato by remember { mutableStateOf("Caricamento segnali…") }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    fun cerca(reset: Boolean) {
        job?.cancel()
        if (reset) { risultati.clear(); continua = null }
        stato = "Caricamento segnali…"
        job = scope.launch {
            runCatching { cercaSegnali(CATEGORIE_SEGNALI[cat].second, testo, if (reset) null else continua) }
                .onSuccess { (l, c) ->
                    risultati += l; continua = c
                    stato = if (risultati.isEmpty()) "Nessun segnale trovato." else "${risultati.size} segnali: tocca per aggiungere."
                }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; stato = "Ricerca non riuscita: verifica la connessione e riprova." }
        }
    }
    LaunchedEffect(Unit) { cerca(true) }
    Dialog(onChiudi, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(testo, { testo = it }, Modifier.weight(1f), label = { Text("Filtra per nome (facoltativo)") }, singleLine = true)
                    TextButton({ cerca(true) }) { Text("Cerca") }
                    TextButton(onChiudi) { Text("Chiudi") }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CATEGORIE_SEGNALI.forEachIndexed { i, (n, _) -> FilterChip(cat == i, { cat = i; cerca(true) }, { Text(n) }) }
                }
                Muted(stato)
                LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(risultati.size) { i ->
                        val s = risultati[i]
                        val bmp by produceState<Bitmap?>(immagini[s.url], s.url) {
                            if (value == null) value = withContext(Dispatchers.IO) {
                                runCatching { Api.client.newCall(Request.Builder().url(s.url).build()).execute().use { r -> BitmapFactory.decodeStream(r.body!!.byteStream()) } }.getOrNull()
                            }?.also { immagini[s.url] = it }
                        }
                        Box(Modifier.aspectRatio(1f).border(1.dp, MaterialTheme.colorScheme.outline).clickable(enabled = bmp != null) { onScelto(bmp!!) }, contentAlignment = Alignment.Center) {
                            bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().padding(4.dp)) } ?: CircularProgressIndicator(Modifier.size(20.dp))
                        }
                    }
                    if (continua != null) item { TextButton({ cerca(false) }) { Text("Carica altri") } }
                }
            }
        }
    }
}
