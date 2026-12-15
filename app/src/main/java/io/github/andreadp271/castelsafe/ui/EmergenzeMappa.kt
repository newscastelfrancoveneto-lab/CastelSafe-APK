package io.github.andreadp271.castelsafe.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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

private fun pin(ctx: android.content.Context, colore: Int, lettera: String): BitmapDrawable {
    val dn = ctx.resources.displayMetrics.density
    val sz = (34 * dn).toInt()
    val bmp = Bitmap.createBitmap(sz, sz, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    p.color = android.graphics.Color.WHITE; c.drawCircle(sz / 2f, sz / 2f, sz / 2f, p)
    p.color = colore; c.drawCircle(sz / 2f, sz / 2f, sz / 2f - 3 * dn, p)
    p.color = android.graphics.Color.WHITE; p.textSize = 15 * dn; p.textAlign = Paint.Align.CENTER; p.isFakeBoldText = true
    c.drawText(lettera.take(1).uppercase(), sz / 2f, sz / 2f + 5 * dn, p)
    return BitmapDrawable(ctx.resources, bmp)
}

/** Mappa delle postazioni e (per il COC) delle squadre con il GPS acceso. Tenendo premuto si aggiunge una postazione. */
@Composable
internal fun MappaEm(em: Em, onNuova: (Double, Double) -> Unit) {
    val ctx = LocalContext.current
    var sat by rememberSaveable { mutableStateOf(false) }
    var inquadrata by remember { mutableStateOf(false) }
    val map = remember { MapView(ctx).apply { setMultiTouchControls(true); zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER); controller.setZoom(14.0) } }
    DisposableEffect(Unit) { map.onResume(); onDispose { map.onPause(); map.onDetach() } }
    Box(Modifier.fillMaxSize()) {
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
                    m.overlays.add(Marker(m).apply {
                        position = g; title = p.s("nome"); snippet = p.s("note").ifEmpty { null }
                        icon = pin(ctx, colore(p.s("colore")).toArgb(), if (p.s("id") == "coc") "C" else (NOMI_ICONE[p.s("icona")] ?: "P"))
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    })
                }
            }
            em.squadre.forEach { s ->
                val g = s.obj("gps") ?: return@forEach
                val lat = g.d("lat"); val lon = g.d("lon")
                if (lat != null && lon != null) {
                    val gp = GeoPoint(lat, lon); punti += gp
                    m.overlays.add(Marker(m).apply {
                        position = gp; title = s.s("nome"); snippet = "${io.github.andreadp271.castelsafe.data.Emergenze.statiNomi[s.s("stato")]} · GPS ${fa(g.n("t") ?: 0)}"
                        icon = pin(ctx, statoColore(s.s("stato").ifEmpty { "disponibile" }).toArgb(), s.s("nome").ifEmpty { "S" })
                        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                    })
                }
            }
            if (!inquadrata && punti.isNotEmpty()) {
                inquadrata = true
                if (punti.size == 1) m.controller.setCenter(punti[0]) else m.post { m.zoomToBoundingBox(BoundingBox.fromGeoPoints(punti).increaseByScale(1.3f), false) }
            }
            m.invalidate()
        })
        FilterChip(sat, { sat = !sat }, { Text("Vista satellitare") }, Modifier.align(Alignment.TopEnd).padding(12.dp))
        if (em.coc) Surface(Modifier.align(Alignment.BottomCenter).padding(12.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(50), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)) {
            Text("Tieni premuto sulla mappa per aggiungere una postazione", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
        }
    }
}
