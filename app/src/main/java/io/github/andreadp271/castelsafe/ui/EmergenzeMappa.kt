package io.github.andreadp271.castelsafe.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Satellite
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

private val SATELLITE = object : OnlineTileSourceBase("EsriSat", 0, 19, 256, "", arrayOf("https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/")) {
    override fun getTileURLString(t: Long) = baseUrl + MapTileIndex.getZoom(t) + "/" + MapTileIndex.getY(t) + "/" + MapTileIndex.getX(t)
}

/**
 * Segnaposto con il nome sotto: cerchio colorato col bordo bianco (con [lettera] dentro, se c'è)
 * e un'etichetta bianca arrotondata. Restituisce l'immagine e l'ancora verticale (centro del cerchio).
 */
private fun pin(ctx: android.content.Context, colore: Int, nome: String, diam: Float, lettera: String? = null): Pair<BitmapDrawable, Float> {
    val dn = ctx.resources.displayMetrics.density
    val d = diam * dn
    val testo = if (nome.length > 22) nome.take(21).trimEnd() + "…" else nome
    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11.5f * dn; typeface = Typeface.DEFAULT_BOLD; color = 0xFF1F1F1F.toInt(); textAlign = Paint.Align.CENTER }
    val padX = 6 * dn; val hEt = 18 * dn; val gap = 2 * dn
    val wEt = tp.measureText(testo) + 2 * padX
    val w = maxOf(d, wEt) + 2 * dn
    val h = d + gap + hEt + 2 * dn
    val bmp = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val cx = w / 2f; val cy = d / 2f + dn
    p.color = 0x33000000; c.drawCircle(cx, cy + dn, d / 2f, p)
    p.color = android.graphics.Color.WHITE; c.drawCircle(cx, cy, d / 2f, p)
    p.color = colore; c.drawCircle(cx, cy, d / 2f - 2.5f * dn, p)
    if (lettera != null) {
        val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; textSize = d * 0.45f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
        c.drawText(lettera, cx, cy - (lp.descent() + lp.ascent()) / 2f, lp)
    }
    val top = d + dn + gap
    val r = RectF(cx - wEt / 2f, top, cx + wEt / 2f, top + hEt)
    p.color = 0x40000000; c.drawRoundRect(RectF(r.left, r.top + dn, r.right, r.bottom + dn), hEt / 2, hEt / 2, p)
    p.color = 0xF2FFFFFF.toInt(); c.drawRoundRect(r, hEt / 2, hEt / 2, p)
    c.drawText(testo, cx, r.centerY() - (tp.descent() + tp.ascent()) / 2f, tp)
    return BitmapDrawable(ctx.resources, bmp) to (cy / h)
}

/** Mappa delle postazioni e (per il COC) delle squadre con il GPS acceso. Tenendo premuto si aggiunge una postazione. */
@Composable
internal fun MappaEm(em: Em, onNuova: (Double, Double) -> Unit) {
    val ctx = LocalContext.current
    var sat by rememberSaveable { mutableStateOf(false) }
    var inquadrata by remember { mutableStateOf(false) }
    val map = remember { MapView(ctx).apply { setMultiTouchControls(true); zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER); controller.setZoom(14.0) } }
    DisposableEffect(Unit) { map.onResume(); onDispose { map.onPause(); map.onDetach() } }
    val conGps = em.squadre.count { it.obj("gps") != null }
    Box(Modifier.fillMaxSize().clipToBounds()) {
        AndroidView({ map }, Modifier.fillMaxSize(), update = { m ->
            m.setTileSource(if (sat) SATELLITE else TileSourceFactory.MAPNIK)
            m.overlays.clear()
            val punti = mutableListOf<GeoPoint>()
            if (em.coc) m.overlays.add(MapEventsOverlay(object : MapEventsReceiver {
                override fun singleTapConfirmedHelper(p: GeoPoint?) = false
                override fun longPressHelper(p: GeoPoint?): Boolean { p?.let { onNuova(it.latitude, it.longitude) }; return true }
            }))
            em.postazioni.forEach { p ->
                val lat = p.d("lat"); val lon = p.d("lon")
                if (lat != null && lon != null) {
                    val g = GeoPoint(lat, lon); punti += g
                    val n = em.squadre.count { it.s("postazione_id") == p.s("id") }
                    val (ic, ay) = pin(ctx, colore(p.s("colore")).toArgb(), p.s("nome"), 30f, if (p.s("id") == "coc") "C" else n.toString())
                    m.overlays.add(Marker(m).apply {
                        position = g; title = p.s("nome")
                        snippet = listOf(if (n == 0) "nessuna squadra" else "$n ${if (n == 1) "squadra" else "squadre"}", p.s("note")).filter { it.isNotEmpty() }.joinToString(" · ")
                        icon = ic; setAnchor(Marker.ANCHOR_CENTER, ay)
                    })
                }
            }
            em.squadre.forEach { s ->
                val g = s.obj("gps") ?: return@forEach
                val lat = g.d("lat"); val lon = g.d("lon")
                if (lat != null && lon != null) {
                    val gp = GeoPoint(lat, lon); punti += gp
                    val (ic, ay) = pin(ctx, statoColore(s.stato()).toArgb(), s.nome(), 18f)
                    m.overlays.add(Marker(m).apply {
                        position = gp; title = s.nome(); snippet = "${Emergenze.statiNomi[s.stato()]} · GPS ${fa(g.n("t") ?: 0)}"
                        icon = ic; setAnchor(Marker.ANCHOR_CENTER, ay)
                    })
                }
            }
            if (!inquadrata && punti.isNotEmpty()) {
                inquadrata = true
                if (punti.size == 1) m.controller.setCenter(punti[0]) else m.post { m.zoomToBoundingBox(BoundingBox.fromGeoPoints(punti).increaseByScale(1.8f), false) }
            }
            m.invalidate()
        })

        // vista mappa / satellite, come il pulsante dei livelli della mappa principale
        Surface(
            { sat = !sat }, Modifier.align(Alignment.TopEnd).padding(12.dp), shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest, contentColor = MaterialTheme.colorScheme.onSurface, shadowElevation = 4.dp,
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(if (sat) Icons.Filled.Map else Icons.Filled.Satellite, null, Modifier.size(20.dp))
                Text(if (sat) "Mappa" else "Satellite", style = MaterialTheme.typography.labelLarge)
            }
        }

        // legenda e suggerimento
        Surface(
            Modifier.align(Alignment.BottomStart).padding(12.dp).widthIn(max = 320.dp), shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.95f), shadowElevation = 4.dp,
        ) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) { Surface(Modifier.fillMaxSize(), shape = CircleShape, color = MaterialTheme.colorScheme.primary) { } }
                    Text("Postazioni: il numero è quante squadre ci sono", style = MaterialTheme.typography.labelMedium)
                }
                if (em.coc) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { STATI_ORDINE.take(3).forEach { Dot(statoColore(it), 6) } }
                        Text(if (conGps == 0) "Nessuna squadra col GPS acceso" else "Squadre col GPS ($conGps), colore dello stato", style = MaterialTheme.typography.labelMedium)
                    }
                    Muted("Tieni premuto sulla mappa per aggiungere una postazione")
                }
            }
        }
    }
}
