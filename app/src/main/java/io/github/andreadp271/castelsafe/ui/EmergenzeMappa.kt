package io.github.andreadp271.castelsafe.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Path
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import io.github.andreadp271.castelsafe.R
import io.github.andreadp271.castelsafe.data.Emergenze
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import kotlinx.serialization.json.JsonObject
import kotlin.math.*

internal val SATELLITE = object : OnlineTileSourceBase("EsriSat", 0, 19, 256, "", arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/")) {
    override fun getTileURLString(t: Long) = baseUrl + MapTileIndex.getZoom(t) + "/" + MapTileIndex.getY(t) + "/" + MapTileIndex.getX(t)
}

/** Nomi di vie e località sopra il satellite (sfondo "mista"), uno per mappa: le etichette Esri sono vecchie. */
private val etichette = java.util.WeakHashMap<MapView, NomiOverlay>()

/** Disegna i nomi di [io.github.andreadp271.castelsafe.data.Repo.nomi] a ogni ridisegno: località dal loro zoom, vie da 16 lungo la strada, senza sovrapposizioni. */
private class NomiOverlay(private val dn: Float) : org.osmdroid.views.overlay.Overlay() {
    private val testo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; typeface = Typeface.DEFAULT_BOLD }
    private val alone = Paint(testo).apply { color = 0xD9000000.toInt(); style = Paint.Style.STROKE; strokeWidth = 3 * dn; strokeJoin = Paint.Join.ROUND }
    private val pt = android.graphics.Point()

    /** Pezzo lungo [w] pixel al centro della linea, da sinistra a destra; null se il nome non ci sta (come la PWA). */
    private fun lungo(p: List<android.graphics.PointF>, w: Float): List<android.graphics.PointF>? {
        val cum = FloatArray(p.size)
        for (i in 1 until p.size) cum[i] = cum[i - 1] + kotlin.math.hypot(p[i].x - p[i - 1].x, p[i].y - p[i - 1].y)
        val l = cum.last()
        if (l < w + 8 * dn) return null
        fun at(s: Float): android.graphics.PointF {
            var i = 1; while (i < p.size - 1 && cum[i] < s) i++
            val t = (s - cum[i - 1]) / (cum[i] - cum[i - 1]).coerceAtLeast(0.001f)
            return android.graphics.PointF(p[i - 1].x + (p[i].x - p[i - 1].x) * t, p[i - 1].y + (p[i].y - p[i - 1].y) * t)
        }
        val a = (l - w) / 2; val b = (l + w) / 2
        val out = mutableListOf(at(a)); for (i in 1 until p.size - 1) if (cum[i] > a && cum[i] < b) out += p[i]; out += at(b)
        return if (out.last().x < out.first().x) out.reversed() else out
    }

    override fun draw(c: Canvas, map: MapView, shadow: Boolean) {
        if (shadow) return
        val nomi = io.github.andreadp271.castelsafe.data.Repo.nomi.value.data ?: return
        val z = map.zoomLevelDouble; val bb = map.boundingBox; val presi = mutableListOf<RectF>()
        val px = { q: Pair<Double, Double> -> map.projection.toPixels(GeoPoint(q.first, q.second), pt); android.graphics.PointF(pt.x.toFloat(), pt.y.toFloat()) }
        for (n in nomi) {
            if (z < n.zoom || n.lat !in bb.latSouth..bb.latNorth || n.lon !in bb.lonWest..bb.lonEast) continue
            val size = (if (n.tratto.isEmpty() && !n.piazza) 13 else 11) * dn
            testo.textSize = size; alone.textSize = size
            val w = testo.measureText(n.nome)
            if (n.tratto.isEmpty()) {
                val p = px(n.lat to n.lon)
                // piazze: righe di al massimo 100 dp, andando a capo tra le parole
                val righe = if (!n.piazza) listOf(n.nome) else n.nome.split(' ').fold(mutableListOf<String>()) { r, p0 ->
                    if (r.isNotEmpty() && testo.measureText(r.last() + " " + p0) <= 100 * dn) r[r.size - 1] = r.last() + " " + p0 else r += p0; r
                }
                val rw = righe.maxOf { testo.measureText(it) }; val lh = size * 1.25f; val h = lh * righe.size
                val box = RectF(p.x - rw / 2, p.y - h / 2, p.x + rw / 2, p.y + h / 2)
                if (presi.any { RectF.intersects(it, box) }) continue
                presi += box
                righe.forEachIndexed { i, r ->
                    val x = p.x - testo.measureText(r) / 2; val y = p.y - h / 2 + lh * i + lh / 2 + size * 0.35f
                    c.drawText(r, x, y, alone); c.drawText(r, x, y, testo)
                }
            } else {
                val t = lungo(n.tratto.map(px), w + 4 * dn) ?: continue
                val box = RectF(t.minOf { it.x } - 6 * dn, t.minOf { it.y } - 8 * dn, t.maxOf { it.x } + 6 * dn, t.maxOf { it.y } + 8 * dn)
                if (presi.any { RectF.intersects(it, box) }) continue
                presi += box
                val path = Path().apply { moveTo(t[0].x, t[0].y); t.drop(1).forEach { lineTo(it.x, it.y) } }
                c.drawTextOnPath(n.nome, path, 2 * dn, size * 0.35f, alone); c.drawTextOnPath(n.nome, path, 2 * dn, size * 0.35f, testo)
            }
        }
    }
}

/** Sfondi della mappa, nell'ordine del pulsante. */
internal val SFONDI = listOf("stradale" to "Stradale", "satellite" to "Satellite", "mista" to "Mista")

/** Applica lo sfondo: stradale, satellite o mista (satellite con i nomi di vie e località da OSM). */
internal fun MapView.sfondo(tipo: String) {
    val src = if (tipo == "satellite" || tipo == "mista") SATELLITE else TileSourceFactory.MAPNIK
    if (tileProvider.tileSource != src) setTileSource(src)
    val et = etichette.getOrPut(this) { NomiOverlay(resources.displayMetrics.density) }
    overlays.remove(et)
    if (tipo == "mista") overlays.add(et) // sopra gli altri livelli (si richiama dopo averli disegnati)
    invalidate()
}

private const val TESTO = 0xFF1F2937.toInt()

/** Etichetta bianca arrotondata centrata in [cx], con il bordo [bordo] e il pallino [pallino] a sinistra se ci sono. */
private fun Canvas.etichetta(dn: Float, testo: String, cx: Float, top: Float, tp: Paint, bordo: Int? = null, pallino: Int? = null) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val padX = 7 * dn; val h = 19 * dn; val dot = if (pallino != null) 14 * dn else 0f
    val w = tp.measureText(testo) + 2 * padX + dot
    val r = RectF(cx - w / 2f, top, cx + w / 2f, top + h)
    p.color = 0x40000000; drawRoundRect(RectF(r.left, r.top + dn, r.right, r.bottom + dn), h / 2, h / 2, p)
    p.color = android.graphics.Color.WHITE; drawRoundRect(r, h / 2, h / 2, p)
    if (bordo != null) {
        p.style = Paint.Style.STROKE; p.strokeWidth = 2 * dn; p.color = bordo
        drawRoundRect(RectF(r.left + dn, r.top + dn, r.right - dn, r.bottom - dn), h / 2, h / 2, p); p.style = Paint.Style.FILL
    }
    if (pallino != null) { p.color = pallino; drawCircle(r.left + 5 * dn + 5 * dn, r.centerY(), 5 * dn, p) }
    tp.textAlign = Paint.Align.LEFT
    drawText(testo, r.left + padX + dot, r.centerY() - (tp.descent() + tp.ascent()) / 2f, tp)
}

private fun accorcia(s: String, max: Int = 24) = if (s.length > max) s.take(max - 1).trimEnd() + "…" else s

/**
 * Segnaposto di una postazione come sulla pagina web: cerchio del suo colore col bordo bianco e l'icona bianca,
 * le persone presenti in un'etichetta scura in alto a destra e, in più, il nome sotto.
 * La sede COC è il triangolo blu su cerchio arancio. Restituisce l'immagine e l'ancora (centro del cerchio).
 */
private fun pinPostazione(ctx: android.content.Context, p: kotlinx.serialization.json.JsonObject, persone: Int): Triple<BitmapDrawable, Float, Float> {
    val dn = ctx.resources.displayMetrics.density
    val coc = p.s("id") == "coc"
    val d = (if (coc) 34 else 38) * dn
    val bordo = (if (coc) 2 else 3) * dn
    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11.5f * dn; typeface = Typeface.DEFAULT_BOLD; color = TESTO }
    val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f * dn; typeface = Typeface.DEFAULT_BOLD; color = android.graphics.Color.WHITE; textAlign = Paint.Align.CENTER }
    val nome = accorcia(p.s("nome"))
    val wNome = tp.measureText(nome) + 14 * dn
    val badge = if (persone > 0) persone.toString() else null
    val wBadge = badge?.let { maxOf(bp.measureText(it) + 12 * dn, 17 * dn) } ?: 0f
    val sporge = if (badge != null) 11 * dn + 2 * dn else 2 * dn      // il contatore sporge a destra come sul web (right: -11px)
    val padTop = if (badge != null) 10 * dn else 2 * dn               // e in alto (top: -8px)
    val w = maxOf(d + 2 * sporge, wNome) + 4 * dn
    val h = padTop + d + 3 * dn + 19 * dn + 3 * dn
    val bmp = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val pa = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = w / 2f; val cy = padTop + d / 2f
    pa.color = 0x59000000; c.drawCircle(cx, cy + 2 * dn, d / 2f, pa)
    if (p.s("fdo").isNotEmpty()) { pa.color = 0xFF1E3A8A.toInt(); c.drawCircle(cx, cy, d / 2f + 2 * dn, pa) } // postazione presidiata dalle forze dell'ordine: anello blu scuro
    pa.color = android.graphics.Color.WHITE; c.drawCircle(cx, cy, d / 2f, pa)
    pa.color = if (coc) 0xFFFF6600.toInt() else colore(p.s("colore")).toArgb(); c.drawCircle(cx, cy, d / 2f - bordo, pa)
    val icona = if (coc) ContextCompat.getDrawable(ctx, R.drawable.em_sede_coc)!!.mutate()
        else ContextCompat.getDrawable(ctx, ICONE_EM[p.s("icona")] ?: R.drawable.em_casa)!!.mutate().apply { setTint(android.graphics.Color.WHITE) }
    val si = (if (coc) 18 else 19) * dn
    icona.setBounds((cx - si / 2).toInt(), (cy - si / 2).toInt(), (cx + si / 2).toInt(), (cy + si / 2).toInt())
    icona.draw(c)
    if (badge != null) {
        val bh = 17 * dn
        val right = cx + d / 2f + 11 * dn; val top = cy - d / 2f - 8 * dn
        val r = RectF(right - wBadge, top, right, top + bh)
        pa.color = android.graphics.Color.WHITE; c.drawRoundRect(RectF(r.left - 2 * dn, r.top - 2 * dn, r.right + 2 * dn, r.bottom + 2 * dn), bh, bh, pa)
        pa.color = TESTO; c.drawRoundRect(r, bh / 2, bh / 2, pa)
        c.drawText(badge, r.centerX(), r.centerY() - (bp.descent() + bp.ascent()) / 2f, bp)
    }
    c.etichetta(dn, nome, cx, padTop + d + 3 * dn, tp)
    return Triple(BitmapDrawable(ctx.resources, bmp), 0.5f, cy / h)
}

/**
 * Segnaposto di un'emergenza come sul web: quadrato ruotato (rombo) del colore della gravità col bordo bianco e l'icona del tipo,
 * il numero di squadre assegnate in un'etichetta scura e, per chi ha scelto i colori per daltonismo, la lettera della gravità.
 * Restituisce l'immagine e l'ancora (centro del rombo).
 */
private fun pinEmergenza(ctx: android.content.Context, g: JsonObject, squadre: Int): Triple<BitmapDrawable, Float, Float> {
    val dn = ctx.resources.displayMetrics.density
    val gr = gcol(g.s("gravita"))
    val lato = 28 * dn; val diag = lato * 1.42f
    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11.5f * dn; typeface = Typeface.DEFAULT_BOLD; color = TESTO }
    val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f * dn; typeface = Typeface.DEFAULT_BOLD; color = android.graphics.Color.WHITE; textAlign = Paint.Align.CENTER }
    val nome = accorcia(g.s("indirizzo").ifBlank { tipoDi(g.s("tipo")).nome })
    val badge = if (squadre > 0) squadre.toString() else null
    val padTop = 10 * dn
    val w = maxOf(diag + 26 * dn, tp.measureText(nome) + 14 * dn) + 4 * dn
    val h = padTop + diag + 3 * dn + 19 * dn + 3 * dn
    val bmp = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp); val pa = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = w / 2f; val cy = padTop + diag / 2f
    c.save(); c.rotate(45f, cx, cy)
    pa.color = 0x59000000; c.drawRoundRect(RectF(cx - lato / 2, cy - lato / 2 + 2 * dn, cx + lato / 2, cy + lato / 2 + 2 * dn), 7 * dn, 7 * dn, pa)
    pa.color = android.graphics.Color.WHITE; c.drawRoundRect(RectF(cx - lato / 2, cy - lato / 2, cx + lato / 2, cy + lato / 2), 7 * dn, 7 * dn, pa)
    pa.color = gr.colore.toArgb(); c.drawRoundRect(RectF(cx - lato / 2 + 3 * dn, cy - lato / 2 + 3 * dn, cx + lato / 2 - 3 * dn, cy + lato / 2 - 3 * dn), 5 * dn, 5 * dn, pa)
    c.restore()
    val icona = ContextCompat.getDrawable(ctx, ICONE_EM[tipoDi(g.s("tipo")).icona] ?: R.drawable.em_pericolo)!!.mutate().apply { setTint(gr.inchiostro.toArgb()) }
    val si = 17 * dn
    icona.setBounds((cx - si / 2).toInt(), (cy - si / 2).toInt(), (cx + si / 2).toInt(), (cy + si / 2).toInt()); icona.draw(c)
    if (coloriDaltonici) { // lettera della gravità: il colore da solo non basta
        val r = 7 * dn; val lx = cx + diag / 2f - 2 * dn; val ly = cy + diag / 2f - 4 * dn
        pa.color = android.graphics.Color.WHITE; c.drawCircle(lx, ly, r + dn, pa); pa.color = gr.colore.toArgb(); c.drawCircle(lx, ly, r, pa)
        val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f * dn; typeface = Typeface.DEFAULT_BOLD; color = gr.inchiostro.toArgb(); textAlign = Paint.Align.CENTER }
        c.drawText(gr.lettera, lx, ly - (lp.descent() + lp.ascent()) / 2f, lp)
    }
    if (badge != null) {
        val bh = 17 * dn; val wb = maxOf(bp.measureText(badge) + 12 * dn, 17 * dn)
        val right = cx + diag / 2f + 11 * dn; val top = cy - diag / 2f - 8 * dn
        val r = RectF(right - wb, top, right, top + bh)
        pa.color = android.graphics.Color.WHITE; c.drawRoundRect(RectF(r.left - 2 * dn, r.top - 2 * dn, r.right + 2 * dn, r.bottom + 2 * dn), bh, bh, pa)
        pa.color = TESTO; c.drawRoundRect(r, bh / 2, bh / 2, pa)
        c.drawText(badge, r.centerX(), r.centerY() - (bp.descent() + bp.ascent()) / 2f, bp)
    }
    c.etichetta(dn, nome, cx, padTop + diag + 3 * dn, tp)
    return Triple(BitmapDrawable(ctx.resources, bmp), 0.5f, cy / h)
}

/** Squadra col GPS acceso, come `.gpspin` della pagina web: etichetta bianca col nome, bordo e pallino del colore dello stato. */
private fun pinSquadra(ctx: android.content.Context, nome: String, stato: Int, vecchia: Boolean): BitmapDrawable {
    val dn = ctx.resources.displayMetrics.density
    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11.5f * dn; typeface = Typeface.DEFAULT_BOLD; color = TESTO }
    val testo = accorcia(nome)
    val w = tp.measureText(testo) + 14 * dn + 14 * dn + 4 * dn
    val bmp = Bitmap.createBitmap(w.toInt(), (23 * dn).toInt(), Bitmap.Config.ARGB_8888)
    Canvas(bmp).etichetta(dn, testo, w / 2f, 1 * dn, tp, bordo = stato, pallino = stato)
    return BitmapDrawable(ctx.resources, bmp).apply { if (vecchia) alpha = 140 }
}

private const val BLU = 0xFF2563EB.toInt()

/** Tratta di squadre in trasferimento: tutte con lo stesso punto di partenza [a], stessa destinazione [b] e stesso verso. */
private class Rotta(val a: GeoPoint, val b: GeoPoint, val bNome: String, val sq: List<JsonObject>)

private fun rotte(em: Em): List<Rotta> {
    val chiave = { g: GeoPoint -> "%.5f,%.5f".format(g.latitude, g.longitude) }
    val gruppi = linkedMapOf<String, Triple<GeoPoint, GeoPoint, MutableList<JsonObject>>>()
    val dest = em.squadre.filter { it.stato() == "trasferimento" }
    for (s in dest) {
        val pb = em.postazione(s.s("postazione_id")) ?: continue
        val b = GeoPoint(pb.d("lat") ?: continue, pb.d("lon") ?: continue)
        val g = s.obj("gps")?.takeIf { adesso() - (it.n("t") ?: 0) < 10 * 60 }
        val a = (em.postazione(s.s("partenza_id")) ?: g ?: em.postazione("coc"))?.let { p -> p.d("lat")?.let { la -> p.d("lon")?.let { lo -> GeoPoint(la, lo) } } } ?: continue
        if (chiave(a) == chiave(b)) continue
        gruppi.getOrPut(chiave(a) + ">" + chiave(b)) { Triple(a, b, mutableListOf()) }.third += s
    }
    return gruppi.values.map { (a, b, sq) -> Rotta(a, b, em.nomePost(sq[0].s("postazione_id")), sq) }
}

/** Pallino blu con la freccia bianca che punta alla destinazione ([gradi] sullo schermo, 0 = verso destra) e, se le squadre sono più d'una, il numero. */
private fun pinRotta(ctx: android.content.Context, gradi: Float, n: Int): BitmapDrawable {
    val dn = ctx.resources.displayMetrics.density
    val d = (26 * dn).toInt(); val pad = (8 * dn).toInt()
    val bmp = Bitmap.createBitmap(d + 2 * pad, d + 2 * pad, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp); val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = bmp.width / 2f; val cy = bmp.height / 2f
    p.color = 0x59000000; c.drawCircle(cx, cy + dn, d / 2f, p)
    p.color = android.graphics.Color.WHITE; c.drawCircle(cx, cy, d / 2f, p)
    p.color = BLU; c.drawCircle(cx, cy, d / 2f - 2 * dn, p)
    c.save(); c.rotate(gradi, cx, cy)
    p.color = android.graphics.Color.WHITE; p.style = Paint.Style.STROKE; p.strokeWidth = 2.6f * dn; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
    val l = 6 * dn
    val punta = Path().apply { moveTo(cx - l, cy); lineTo(cx + l, cy); moveTo(cx + l - 4.5f * dn, cy - 4.5f * dn); lineTo(cx + l, cy); lineTo(cx + l - 4.5f * dn, cy + 4.5f * dn) }
    c.drawPath(punta, p); c.restore()
    if (n > 1) {
        p.style = Paint.Style.FILL; p.color = 0xFF1E3A8A.toInt(); val r = 8.5f * dn
        c.drawCircle(cx + d / 2f - 2 * dn, cy - d / 2f + 2 * dn, r, p)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.5f * dn; typeface = Typeface.DEFAULT_BOLD; color = android.graphics.Color.WHITE; textAlign = Paint.Align.CENTER }
        c.drawText(n.toString(), cx + d / 2f - 2 * dn, cy - d / 2f + 2 * dn - (tp.descent() + tp.ascent()) / 2f, tp)
    }
    return BitmapDrawable(ctx.resources, bmp)
}

/** Mappa delle postazioni e (per il COC) delle squadre con il GPS acceso. Tenendo premuto si aggiunge una postazione. */
@Composable
internal fun MappaEm(em: Em, onNuova: (Double, Double) -> Unit) {
    val ctx = LocalContext.current
    var sfondo by remember { mutableStateOf(io.github.andreadp271.castelsafe.data.AppSettings.emBase) }
    var mostra by rememberSaveable { mutableStateOf("tutto") } // cosa si vede: tutto | postazioni | emergenze
    var inquadrata by remember { mutableStateOf(false) }
    val map = remember { MapView(ctx).apply { setMultiTouchControls(true); zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER); controller.setZoom(14.0) } }
    DisposableEffect(Unit) { map.onResume(); onDispose { map.onPause(); map.onDetach() } }
    LaunchedEffect(sfondo) { if (sfondo == "mista") { io.github.andreadp271.castelsafe.data.Repo.loadNomi(); map.invalidate() } }
    val conGps = em.squadre.count { it.obj("gps") != null }
    Box(Modifier.fillMaxSize().clipToBounds()) {
        AndroidView({ map }, Modifier.fillMaxSize(), update = { m ->
            m.overlays.clear()
            val punti = mutableListOf<GeoPoint>()
            if (em.coc) m.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint?) = false
                override fun longPressHelper(p: GeoPoint?): Boolean { p?.let { onNuova(it.latitude, it.longitude) }; return true }
            }))
            (if (mostra == "emergenze") emptyList() else em.postazioni).forEach { p ->
                val lat = p.d("lat"); val lon = p.d("lon")
                if (lat != null && lon != null) {
                    val g = GeoPoint(lat, lon); punti += g
                    val dentro = em.squadre.filter { it.s("postazione_id") == p.s("id") }
                    val persone = dentro.sumOf { it.strs("membri").size }
                    val (img, ax, ay) = pinPostazione(ctx, p, persone)
                    m.overlays.add(Marker(m).apply {
                        position = g; title = p.s("nome")
                        snippet = listOf(if (dentro.isEmpty()) "nessuna squadra" else "${dentro.size} ${if (dentro.size == 1) "squadra" else "squadre"} · $persone ${if (persone == 1) "persona" else "persone"}", p.s("note")).filter { it.isNotEmpty() }.joinToString(" · ")
                        icon = img; setAnchor(ax, ay)
                    })
                }
            }
            // emergenze aperte: rombo colorato; toccandolo si apre la scheda (COC: gestione; squadra: «Ci vado»)
            (if (mostra == "postazioni") emptyList() else em.segnAperte).forEach { g ->
                val lat = g.d("lat"); val lon = g.d("lon")
                if (lat != null && lon != null) {
                    val gp = GeoPoint(lat, lon); punti += gp
                    val (img, ax, ay) = pinEmergenza(ctx, g, em.squadre.count { it.s("postazione_id") == g.s("id") })
                    m.overlays.add(Marker(m).apply {
                        position = gp; title = g.segnNome(); icon = img; setAnchor(ax, ay)
                        setOnMarkerClickListener { _, _ -> dettaglioEmergenza(em, g); true }
                    })
                }
            }
            // squadre in trasferimento: linea blu tratteggiata dalla partenza alla postazione, con una freccia a metà
            // (stesso verso: un solo tratteggio che elenca le squadre; versi opposti: due tratteggi affiancati)
            val dn = ctx.resources.displayMetrics.density
            val tutte = rotte(em)
            val coppie = tutte.groupBy { r -> listOf(r.a, r.b).map { "%.5f,%.5f".format(it.latitude, it.longitude) }.sorted().joinToString("|") }
            coppie.values.forEach { gr ->
                gr.forEachIndexed { i, r ->
                    val cosLat = cos(Math.toRadians(r.a.latitude))
                    val (c1, c2) = listOf(r.a, r.b).sortedWith(compareBy({ it.latitude }, { it.longitude }))
                    val dx = (c2.longitude - c1.longitude) * cosLat; val dy = c2.latitude - c1.latitude
                    val len = hypot(dx, dy).takeIf { it > 0 } ?: 1.0
                    val off = (i - (gr.size - 1) / 2.0) * 0.07 * len            // normale fissa per la tratta: i versi opposti finiscono da parti opposte
                    val sp = { g: GeoPoint -> GeoPoint(g.latitude + dx / len * off, g.longitude + (-dy / len * off) / cosLat) }
                    val a = sp(r.a); val b = sp(r.b)
                    m.overlays.add(Polyline(m).apply {
                        setPoints(listOf(a, b)); infoWindow = null
                        outlinePaint.apply { color = BLU; strokeWidth = 3 * dn; pathEffect = DashPathEffect(floatArrayOf(8 * dn, 8 * dn), 0f); alpha = 220 }
                    })
                    val merc = { g: GeoPoint -> Pair(Math.toRadians(g.longitude), ln(tan(Math.PI / 4 + Math.toRadians(g.latitude) / 2))) }
                    val (xa, ya) = merc(r.a); val (xb, yb) = merc(r.b)
                    val gradi = Math.toDegrees(atan2(-(yb - ya), xb - xa)).toFloat()   // sullo schermo l'asse y va verso il basso
                    m.overlays.add(Marker(m).apply {
                        position = GeoPoint((a.latitude + b.latitude) / 2, (a.longitude + b.longitude) / 2)
                        title = if (r.sq.size == 1) r.sq[0].nome() else "${r.sq.size} squadre in trasferimento"
                        snippet = "verso ${r.bNome}" + if (r.sq.size > 1) ": " + r.sq.joinToString(", ") { it.nome() } else ""
                        icon = pinRotta(ctx, gradi, r.sq.size); setAnchor(0.5f, 0.5f)
                    })
                }
            }
            em.squadre.forEach { s ->
                val g = s.obj("gps") ?: return@forEach
                val lat = g.d("lat"); val lon = g.d("lon")
                if (lat != null && lon != null) {
                    val gp = GeoPoint(lat, lon); punti += gp
                    val vecchia = adesso() - (g.n("t") ?: 0) > 5 * 60
                    m.overlays.add(Marker(m).apply {
                        position = gp; title = s.nome(); snippet = "${Emergenze.statiNomi[s.stato()]} · GPS ${fa(g.n("t") ?: 0)}"
                        icon = pinSquadra(ctx, s.nome(), statoColore(s.stato()).toArgb(), vecchia)
                        setAnchor(0.08f, 0.5f)
                    })
                }
            }
            if (!inquadrata && punti.isNotEmpty()) {
                inquadrata = true
                if (punti.size == 1) m.controller.setCenter(punti[0]) else m.post { m.zoomToBoundingBox(BoundingBox.fromGeoPoints(punti).increaseByScale(1.8f), false) }
            }
            m.sfondo(sfondo)
        })

        // sfondo stradale / satellite / mista: ogni tocco passa al successivo
        Surface(
            {
                sfondo = SFONDI[(SFONDI.indexOfFirst { it.first == sfondo } + 1) % SFONDI.size].first
                io.github.andreadp271.castelsafe.data.AppSettings.emBase = sfondo
            }, Modifier.align(Alignment.TopEnd).padding(12.dp), shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest, contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 4.dp,
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(ic("mappa"), null, Modifier.size(20.dp))
                Text(SFONDI.firstOrNull { it.first == sfondo }?.second ?: "Stradale", style = MaterialTheme.typography.labelLarge)
            }
        }

        // legenda e suggerimento
        Surface(
            Modifier.align(Alignment.BottomStart).padding(12.dp).widthIn(max = 320.dp), shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.95f), shadowElevation = 4.dp,
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BadgeSedeCoc(18.dp)
                    Text("Sede COC · il numero sulle postazioni sono le persone", style = MaterialTheme.typography.labelMedium)
                }
                if (em.coc) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { // cosa mostrare sulla mappa
                        listOf("tutto" to "Tutto", "postazioni" to "Postazioni", "emergenze" to "Emergenze").forEach { (k, l) -> FilterChip(mostra == k, { mostra = k }, { Text(l, maxLines = 1) }) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.width(18.dp), contentAlignment = Alignment.Center) { Dot(statoColore("impegnata"), 10) }
                        Text(if (conGps == 0) "Nessuna squadra col GPS acceso" else "Squadre col GPS ($conGps), colore dello stato", style = MaterialTheme.typography.labelMedium)
                    }
                    Muted("Tieni premuto sulla mappa per aggiungere una postazione o un'emergenza (◆ colore = gravità)")
                }
            }
        }
    }
}
