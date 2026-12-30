package io.github.andreadp271.castelsafe.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.andreadp271.castelsafe.data.Api
import io.github.andreadp271.castelsafe.data.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import kotlin.math.hypot

/** Categorie OSM come sulla pagina admin: gli elementi delle categorie spente non si vedono e non si scelgono. */
private val CATEGORIE = listOf("strade" to "Strade", "cantiere" to "In costruzione", "aree" to "Aree", "edifici" to "Edifici", "altro" to "Altro (corsi d'acqua, punti)")
private const val ZOOM_MIN = 15.0
private const val MAX_DISEGNO = 2500 // oltre, la mappa a mano si blocca: si disegnano i primi (si zooma per vedere gli altri)
private val TAG_UTILI = listOf("name", "highway", "waterway", "amenity", "shop", "leisure", "landuse", "building")
private val VERDE = 0xFF16A34A.toInt()
private val BLU = 0xFF3B82F6.toInt()

/** Un elemento OpenStreetMap (o un pezzo già salvato in un avviso). Per le linee [da]..[a] è il tratto scelto, in metri dall'inizio. */
internal class Pezzo(
    val id: String, val osm: String, val tipo: String, val pts: List<GeoPoint>, val tag: Map<String, String>,
    val modifica: Boolean = false, nomeSalvato: String? = null,
) {
    val cum = DoubleArray(if (tipo == "LineString") pts.size else 0).also { for (i in 1 until it.size) it[i] = it[i - 1] + pts[i - 1].distanceToAsDouble(pts[i]) }
    val tot get() = cum.lastOrNull() ?: 0.0
    var da = 0.0
    var a = tot
    val minLat = pts.minOf { it.latitude }; val maxLat = pts.maxOf { it.latitude }
    val minLon = pts.minOf { it.longitude }; val maxLon = pts.maxOf { it.longitude }
    val nome: String? = if (modifica) nomeSalvato else (TAG_UTILI.firstNotNullOfOrNull { tag[it] } ?: id)
    val categoria = when {
        modifica -> "edit"
        tag["building"] != null -> "edifici"
        osm == "way" && (tag["highway"] == "construction" || tag["highway"] == "proposed") -> "cantiere"
        osm == "way" && tag["highway"] != null -> "strade"
        osm == "way" && (tag["landuse"] != null || tag["leisure"] != null || tag["amenity"] != null) -> "aree"
        else -> "altro"
    }

    fun puntoA(d: Double): GeoPoint {
        val x = d.coerceIn(0.0, tot)
        for (i in 1 until cum.size) if (x <= cum[i]) {
            val t = if (cum[i] == cum[i - 1]) 0.0 else (x - cum[i - 1]) / (cum[i] - cum[i - 1])
            return GeoPoint(pts[i - 1].latitude + t * (pts[i].latitude - pts[i - 1].latitude), pts[i - 1].longitude + t * (pts[i].longitude - pts[i - 1].longitude))
        }
        return pts.last()
    }

    /** I punti da disegnare e salvare: per le linee, solo il tratto scelto. */
    fun tratto(): List<GeoPoint> =
        if (tipo != "LineString" || (da <= 0.0 && a >= tot)) pts
        else listOf(puntoA(da)) + pts.filterIndexed { i, _ -> cum[i] > da && cum[i] < a } + puntoA(a)

    fun geom(): JsonObject {
        fun c(g: GeoPoint) = JsonArray(listOf(JsonPrimitive(g.longitude), JsonPrimitive(g.latitude)))
        val coord: JsonElement = when (tipo) {
            "Point" -> c(pts[0])
            "Polygon" -> JsonArray(listOf(JsonArray(pts.map(::c))))
            else -> JsonArray(tratto().map(::c))
        }
        return JsonObject(mapOf("type" to JsonPrimitive(tipo), "coordinates" to coord))
    }
}

private fun coords(a: JsonElement?) = (a as? JsonArray).orEmpty().mapNotNull { c ->
    (c as? JsonArray)?.takeIf { it.size >= 2 }?.let { GeoPoint(it[1].jsonPrimitive.double, it[0].jsonPrimitive.double) }
}

internal fun JsonObject.pezzi(): List<JsonObject> = when (this["type"]?.jsonPrimitive?.contentOrNull) {
    "GeometryCollection" -> (this["geometries"] as? JsonArray).orEmpty().flatMap { (it as? JsonObject)?.pezzi().orEmpty() }
    "MultiLineString" -> (this["coordinates"] as? JsonArray).orEmpty().map { geo("LineString", it) }
    "MultiPolygon" -> (this["coordinates"] as? JsonArray).orEmpty().map { geo("Polygon", it) }
    else -> listOf(this)
}

private fun geo(tipo: String, c: JsonElement) = JsonObject(mapOf("type" to JsonPrimitive(tipo), "coordinates" to c))

internal fun daSalvato(i: Int, g: JsonObject, nome: String?): Pezzo? {
    val tipo = g["type"]?.jsonPrimitive?.contentOrNull ?: return null
    val pts = when (tipo) {
        "Point" -> coords(JsonArray(listOf(g["coordinates"]!!)))
        "LineString" -> coords(g["coordinates"])
        "Polygon" -> coords((g["coordinates"] as? JsonArray)?.firstOrNull())
        else -> emptyList()
    }
    return if (pts.isEmpty() || (tipo != "Point" && pts.size < 2)) null else Pezzo("edit/$i", "edit", tipo, pts, emptyMap(), modifica = true, nomeSalvato = nome)
}

private class Area(val b: BoundingBox, val livello: Int, val ts: Long)

/**
 * Dati OSM già scaricati: restano in memoria finché l'app è aperta e sul dispositivo (file) tra un avvio e l'altro.
 * shortcut: sopra i 40000 elementi si riparte da zero; le zone si riscaricano dopo 7 giorni.
 */
private object OsmCache {
    val vie = java.util.concurrent.ConcurrentHashMap<String, Pezzo>()
    val aree = java.util.concurrent.CopyOnWriteArrayList<Area>()
    private var letto = false
    private fun file(ctx: android.content.Context) = java.io.File(ctx.filesDir, "osm_chiusure.json")

    @Synchronized fun leggi(ctx: android.content.Context) {
        if (letto) return
        letto = true
        runCatching {
            val o = Api.json.parseToJsonElement(file(ctx).readText()).jsonObject
            val scad = System.currentTimeMillis() - 7L * 24 * 3600 * 1000
            (o["aree"] as? JsonArray).orEmpty().forEach { e ->
                val a = (e as JsonArray).map { it.jsonPrimitive.double }
                if (a[5].toLong() > scad) aree += Area(BoundingBox(a[0], a[1], a[2], a[3]), a[4].toInt(), a[5].toLong())
            }
            (o["vie"] as? JsonArray).orEmpty().forEach { e ->
                val v = e.jsonObject
                val pts = (v["g"] as JsonArray).map { (it as JsonArray).let { c -> GeoPoint(c[0].jsonPrimitive.double, c[1].jsonPrimitive.double) } }
                val tag = (v["k"] as JsonObject).mapValues { it.value.jsonPrimitive.content }
                val id = v["i"]!!.jsonPrimitive.content
                if (!vie.containsKey(id) && pts.isNotEmpty()) vie[id] = Pezzo(id, v["o"]!!.jsonPrimitive.content, v["t"]!!.jsonPrimitive.content, pts, tag)
            }
        }
    }

    @Synchronized fun salva(ctx: android.content.Context) {
        runCatching {
            val o = buildJsonObject {
                put("aree", JsonArray(aree.map { a -> JsonArray(listOf(a.b.latNorth, a.b.lonEast, a.b.latSouth, a.b.lonWest, a.livello.toDouble(), a.ts.toDouble()).map(::JsonPrimitive)) }))
                put("vie", JsonArray(vie.values.map { p -> buildJsonObject {
                    put("i", p.id); put("o", p.osm); put("t", p.tipo)
                    put("g", JsonArray(p.pts.map { JsonArray(listOf(JsonPrimitive(it.latitude), JsonPrimitive(it.longitude))) }))
                    put("k", JsonObject(p.tag.mapValues { JsonPrimitive(it.value) }))
                } }))
            }
            file(ctx).writeText(Api.json.encodeToString(JsonObject.serializer(), o))
        }
    }
}

/**
 * Due richieste: prima strade e corsi d'acqua (leggere, compaiono subito), poi il resto (aree, punti e, da zoom 17, edifici).
 * Il sito fa una richiesta sola, ma sul telefono aspettare tutto insieme sembra un blocco.
 */
private fun query(b: BoundingBox, zoom: Double, resto: Boolean): String {
    val bb = "%.6f,%.6f,%.6f,%.6f".format(java.util.Locale.US, b.latSouth, b.lonWest, b.latNorth, b.lonEast)
    var p = if (!resto) """way["highway"]($bb);way["waterway"]($bb);node["highway"="bus_stop"]($bb);"""
        else """node["amenity"]($bb);node["shop"]($bb);way["amenity"]($bb);way["leisure"]($bb);way["landuse"]($bb);""" + if (zoom >= 17) """way["building"]($bb);""" else ""
    return "[out:json][timeout:45];($p);out geom;"
}

private fun daOverpass(o: JsonObject): Pezzo? {
    val tipo = o["type"]?.jsonPrimitive?.contentOrNull
    val id = "$tipo/${o["id"]?.jsonPrimitive?.content}"
    val tag = (o["tags"] as? JsonObject)?.let { t -> TAG_UTILI.mapNotNull { k -> (t[k] as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap() } ?: emptyMap()
    if (tipo == "node") {
        val lat = o["lat"]?.jsonPrimitive?.doubleOrNull ?: return null; val lon = o["lon"]?.jsonPrimitive?.doubleOrNull ?: return null
        return Pezzo(id, "node", "Point", listOf(GeoPoint(lat, lon)), tag)
    }
    if (tipo != "way") return null
    val g = (o["geometry"] as? JsonArray).orEmpty().mapNotNull { p -> (p as? JsonObject)?.let { q ->
        val la = q["lat"]?.jsonPrimitive?.doubleOrNull; val lo = q["lon"]?.jsonPrimitive?.doubleOrNull
        if (la != null && lo != null) GeoPoint(la, lo) else null } }
    if (g.size < 2) return null
    val chiusa = g.first() == g.last()
    return Pezzo(id, "way", if (chiusa) "Polygon" else "LineString", g, tag)
}

private fun distSeg(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = bx - ax; val dy = by - ay; val l2 = dx * dx + dy * dy
    val t = if (l2 == 0f) 0f else (((px - ax) * dx + (py - ay) * dy) / l2).coerceIn(0f, 1f)
    return hypot(px - (ax + t * dx), py - (ay + t * dy))
}

private fun geometriaScelta(sel: List<Pezzo>): JsonObject {
    val geoms = sel.map { it.geom() }
    return if (geoms.size == 1) geoms[0] else JsonObject(mapOf("type" to JsonPrimitive("GeometryCollection"), "geometries" to JsonArray(geoms)))
}

/** Disegna gli elementi caricati (blu) e quelli scelti (verde, con le maniglie per accorciare le vie); un tocco sceglie/toglie. */
private class ViaOverlay(val dn: Float, val onTocco: (Pezzo) -> Unit) : Overlay() {
    var vie: List<Pezzo> = emptyList()
    var sel: List<Pezzo> = emptyList()
    var nascoste: Set<String> = emptySet()
    private class Trascina(val p: Pezzo, val inizio: Boolean)
    private var drag: Trascina? = null
    private fun paint(c: Int, w: Float, st: Paint.Style = Paint.Style.STROKE) = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = st; color = c; strokeWidth = w * dn; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val linea = paint(0xCC3B82F6.toInt(), 3.5f)
    private val areaF = paint(0x2260A5FA, 0f, Paint.Style.FILL)
    private val puntoF = paint(0xCC3B82F6.toInt(), 0f, Paint.Style.FILL)
    private val lineaSel = paint(0x6622C55E, 7f)
    private val tratto = paint(VERDE, 7f)
    private val areaSel = paint(0x5922C55E, 0f, Paint.Style.FILL)
    private val manigliaF = paint(android.graphics.Color.WHITE, 0f, Paint.Style.FILL)
    private val manigliaB = paint(VERDE, 3f)
    private val pt = android.graphics.Point()

    private fun px(m: MapView, g: GeoPoint): Pair<Float, Float> { m.projection.toPixels(g, pt); return pt.x.toFloat() to pt.y.toFloat() }
    private fun percorso(m: MapView, pts: List<GeoPoint>) = Path().also { path ->
        pts.forEachIndexed { i, g -> val (x, y) = px(m, g); if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
    }
    private fun visibile(p: Pezzo, bb: BoundingBox) = p.maxLat >= bb.latSouth && p.minLat <= bb.latNorth && p.maxLon >= bb.lonWest && p.minLon <= bb.lonEast
    private fun scelta(p: Pezzo) = p.modifica || p.categoria !in nascoste

    private fun disegna(c: Canvas, m: MapView, p: Pezzo, sel: Boolean) {
        when (p.tipo) {
            "Point" -> { val (x, y) = px(m, p.pts[0]); c.drawCircle(x, y, (if (sel) 9 else 6) * dn, if (sel) tratto.also { it.style = Paint.Style.FILL } else puntoF) }
            "Polygon" -> { val path = percorso(m, p.pts); c.drawPath(path, if (sel) areaSel else areaF); c.drawPath(path, if (sel) tratto else linea) }
            else -> if (sel) { c.drawPath(percorso(m, p.pts), lineaSel); c.drawPath(percorso(m, p.tratto()), tratto) } else c.drawPath(percorso(m, p.pts), linea)
        }
    }

    override fun draw(c: Canvas, m: MapView, shadow: Boolean) {
        if (shadow) return
        val bb = m.boundingBox
        val ids = sel.map { it.id }.toSet()
        vie.asSequence().filter { it.id !in ids && scelta(it) && visibile(it, bb) }.take(MAX_DISEGNO).forEach { disegna(c, m, it, false) }
        tratto.style = Paint.Style.STROKE
        sel.forEach { disegna(c, m, it, true); tratto.style = Paint.Style.STROKE }
        sel.filter { it.tipo == "LineString" }.forEach { p ->
            for (g in listOf(p.puntoA(p.da), p.puntoA(p.a))) { val (x, y) = px(m, g); c.drawCircle(x, y, 9 * dn, manigliaF); c.drawCircle(x, y, 9 * dn, manigliaB) }
        }
    }

    private fun distanza(m: MapView, p: Pezzo, x: Float, y: Float): Float {
        val q = p.pts.map { px(m, it) }
        if (p.tipo == "Point") return hypot(x - q[0].first, y - q[0].second)
        return (1 until q.size).minOf { distSeg(x, y, q[it - 1].first, q[it - 1].second, q[it].first, q[it].second) }
    }

    override fun onSingleTapConfirmed(e: MotionEvent, m: MapView): Boolean {
        val bb = m.boundingBox
        val best = (sel + vie.asSequence().filter { scelta(it) && visibile(it, bb) }.take(MAX_DISEGNO)).distinctBy { it.id }
            .map { it to distanza(m, it, e.x, e.y) }.filter { it.second < 40 * dn }.minByOrNull { it.second }?.first
        best?.let(onTocco)
        return best != null
    }

    override fun onTouchEvent(e: MotionEvent, m: MapView): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                drag = sel.filter { it.tipo == "LineString" }.flatMap { p -> listOf(Trascina(p, true), Trascina(p, false)) }
                    .map { t -> t to px(m, t.p.puntoA(if (t.inizio) t.p.da else t.p.a)).let { hypot(e.x - it.first, e.y - it.second) } }
                    .filter { it.second < 30 * dn }.minByOrNull { it.second }?.first
                return drag != null
            }
            MotionEvent.ACTION_MOVE -> {
                val t = drag ?: return false
                val q = t.p.pts.map { px(m, it) }
                var best = Float.MAX_VALUE; var d = 0.0
                for (i in 1 until q.size) {
                    val dx = q[i].first - q[i - 1].first; val dy = q[i].second - q[i - 1].second; val l2 = dx * dx + dy * dy
                    val f = if (l2 == 0f) 0f else (((e.x - q[i - 1].first) * dx + (e.y - q[i - 1].second) * dy) / l2).coerceIn(0f, 1f)
                    val dist = hypot(e.x - (q[i - 1].first + f * dx), e.y - (q[i - 1].second + f * dy))
                    if (dist < best) { best = dist; d = t.p.cum[i - 1] + f * (t.p.cum[i] - t.p.cum[i - 1]) }
                }
                if (t.inizio) t.p.da = minOf(d, t.p.a - 3.0).coerceAtLeast(0.0) else t.p.a = maxOf(d, t.p.da + 3.0).coerceAtMost(t.p.tot)
                m.invalidate()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { val era = drag != null; drag = null; return era }
        }
        return drag != null
    }
}

/**
 * Editor a schermo intero di un avviso di chiusura, come la pagina admin: da zoom 15 carica da OpenStreetMap strade, corsi d'acqua,
 * aree, edifici e punti, filtrabili per categoria. Si tocca per scegliere/togliere; sulle vie scelte si trascinano le maniglie
 * per chiudere solo un tratto. Poi si compilano i dati.
 * shortcut: i dati OSM scaricati restano in memoria solo finché l'editor è aperto (il sito li salva sul dispositivo).
 */
@Composable
fun EditorChiusura(esistente: JsonObject?, lavoro: Boolean, onChiudi: () -> Unit, centro: GeoPoint? = null, onSalva: (JsonObject) -> Unit) {
    val ctx = LocalContext.current
    val dn = ctx.resources.displayMetrics.density
    val vie = OsmCache.vie
    val sel = remember { mutableStateListOf<Pezzo>() }
    var ver by remember { mutableIntStateOf(0) }
    var mov by remember { mutableIntStateOf(0) }
    var forza by remember { mutableIntStateOf(0) } // «Carica qui»: scarica l'area visibile
    var caricamento by remember { mutableStateOf(false) }
    var stato by remember { mutableStateOf("Avvicinati per caricare i dati (zoom 15 o più)") }
    var form by remember { mutableStateOf(false) }
    var prova by remember { mutableStateOf<JsonObject?>(null) }
    var nascoste by remember { mutableStateOf(AppSettings.osmNascoste) }
    val caricati = OsmCache.aree
    val vecchie = esistente?.props() ?: JsonObject(emptyMap())

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { OsmCache.leggi(ctx) }
        ver++; mov++
    }
    LaunchedEffect(Unit) {
        val nomi = (vecchie["pieceNames"] as? JsonArray).orEmpty()
        (esistente?.get("geometry") as? JsonObject)?.pezzi()?.forEachIndexed { i, g ->
            daSalvato(i, g, (nomi.getOrNull(i) as? JsonPrimitive)?.contentOrNull)?.let { sel += it }
        }
    }
    fun tocca(p: Pezzo) { if (!sel.removeAll { it.id == p.id }) { p.da = 0.0; p.a = p.tot; sel += p } }
    val overlay = remember { ViaOverlay(dn) { tocca(it) } }
    val map = remember {
        MapView(ctx).apply {
            setMultiTouchControls(true); zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            setTileSource(TileSourceFactory.MAPNIK)
            val primo = (esistente?.get("geometry") as? JsonObject)?.pezzi()?.firstNotNullOfOrNull { g -> daSalvato(0, g, null)?.pts?.firstOrNull() }
            controller.setZoom(if (primo != null || centro != null) 17.0 else 16.0)
            controller.setCenter(primo ?: centro ?: GeoPoint(45.664, 11.958))
            overlays.add(overlay)
            addMapListener(object : MapListener {
                override fun onScroll(e: ScrollEvent?) = true.also { mov++ }
                override fun onZoom(e: ZoomEvent?) = true.also { mov++ }
            })
            addOnFirstLayoutListener { _, _, _, _, _ -> mov++ }
        }
    }
    DisposableEffect(Unit) { map.onResume(); onDispose { map.onPause(); map.onDetach() } }

    // Manuale: muovere la mappa non scarica nulla (e non interrompe un caricamento in corso); si scarica solo con «Carica qui».
    LaunchedEffect(mov) {
        if (caricamento) return@LaunchedEffect
        stato = if (map.zoomLevelDouble < ZOOM_MIN) "Avvicinati (zoom 15 o più) e premi «Carica qui»" else "Premi «Carica qui» per caricare questa zona"
    }
    LaunchedEffect(forza) {
        if (forza == 0 || map.width == 0) return@LaunchedEffect
        if (map.zoomLevelDouble < ZOOM_MIN) { stato = "Avvicinati per caricare i dati (zoom 15 o più)"; return@LaunchedEffect }
        val v = map.boundingBox
        val livello = if (map.zoomLevelDouble >= 17) 2 else 1
        val pl = (v.latNorth - v.latSouth) * 0.15; val po = (v.lonEast - v.lonWest) * 0.15
        val b = BoundingBox(v.latNorth + pl, v.lonEast + po, v.latSouth - pl, v.lonWest - po)
        if (vie.size > 40000) { vie.clear(); caricati.clear() }
        suspend fun scarica(resto: Boolean) {
            val txt = Api.overpass(query(b, map.zoomLevelDouble, resto))
            // il parsing di migliaia di elementi non va fatto sul thread principale (blocca l'app)
            withContext(Dispatchers.Default) {
                (Api.json.parseToJsonElement(txt).jsonObject["elements"] as? JsonArray).orEmpty().forEach { e ->
                    val p = (e as? JsonObject)?.let(::daOverpass) ?: return@forEach
                    vie.putIfAbsent(p.id, p)
                }
            }
            ver++
        }
        caricamento = true
        try {
            stato = "Carico strade e corsi d'acqua…"
            scarica(false)
            stato = "Strade caricate, carico aree e punti…"
            scarica(true)
            caricati += Area(b, livello, System.currentTimeMillis())
            stato = "Tocca gli elementi da chiudere"
            kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch { OsmCache.salva(ctx) } // senza far aspettare
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) { stato = "Errore OpenStreetMap: ${e.message}" }
        finally { caricamento = false }
    }

    Dialog(onChiudi, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Bar(if (esistente == null) "Nuovo avviso" else "Tracciato dell'avviso", "Scegli sulla mappa", onBack = onChiudi)
                Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                    AndroidView({ map }, Modifier.fillMaxSize(), update = {
                        val v = ver
                        overlay.vie = vie.values.toList(); overlay.sel = sel.toList(); overlay.nascoste = nascoste; it.invalidate()
                    })
                    Text("© OpenStreetMap contributors", Modifier.align(Alignment.BottomEnd).background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.8f))
                        .clickable { openUrl(ctx, "https://www.openstreetmap.org/copyright") }.padding(horizontal = 5.dp, vertical = 1.dp),
                        fontSize = 10.sp, color = androidx.compose.ui.graphics.Color(0xFF0078A8))
                }
                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CATEGORIE.forEach { (k, label) ->
                            FilterChip(k !in nascoste, {
                                nascoste = if (k in nascoste) nascoste - k else nascoste + k
                                AppSettings.osmNascoste = nascoste
                            }, { Text(label) })
                        }
                    }
                    Muted("$stato · scelti: ${sel.size}" + if (sel.any { it.tipo == "LineString" }) " · trascina i pallini per accorciare una via" else "")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ forza++ }, enabled = !caricamento) {
                            if (caricamento) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) else Text("Carica qui")
                        }
                        OutlinedButton({ sel.clear() }, enabled = sel.isNotEmpty()) { Text("Svuota") }
                    }
                    Button({ form = true }, Modifier.fillMaxWidth(), enabled = sel.isNotEmpty()) { Text("Avanti") }
                }
            }
        }
    }

    // prova dell'immagine da condividere sulla bozza, con i dati del modulo: non salva nulla e non notifica nessuno
    prova?.let { props -> CondividiChiusura(JsonObject(mapOf("type" to JsonPrimitive("Feature"), "geometry" to geometriaScelta(sel.toList()), "properties" to props))) { prova = null } }
    if (form) {
        val oggi = java.time.LocalDate.now().toString()
        val base = if (esistente != null) vecchie else JsonObject(mapOf(
            "startDate" to JsonPrimitive(oggi), "startTime" to JsonPrimitive("00:00"),
            "endDate" to JsonPrimitive(oggi), "endTime" to JsonPrimitive("23:59")))
        ModificaAvviso(base, if (esistente == null) "Nuovo avviso" else "Modifica avviso", lavoro, { form = false }, onProva = { prova = it }) { props ->
            val geometry = geometriaScelta(sel.toList())
            // pezzi vecchi senza nome: si tengono i nomi originali dell'avviso
            val vecchiNomi = if (sel.any { it.nome == null }) (vecchie["osmNames"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull } else emptyList()
            val nomi = (sel.mapNotNull { it.nome } + vecchiNomi).distinct()
            val p2 = JsonObject(props + mapOf(
                "id" to (props["id"] ?: JsonPrimitive(java.util.UUID.randomUUID().toString())),
                "osmNames" to JsonArray(nomi.map(::JsonPrimitive)),
                "pieceNames" to JsonArray(sel.map { p -> p.nome?.let(::JsonPrimitive) ?: JsonNull })))
            onSalva(JsonObject(mapOf("type" to JsonPrimitive("Feature"), "geometry" to geometry, "properties" to p2)))
        }
    }
}
