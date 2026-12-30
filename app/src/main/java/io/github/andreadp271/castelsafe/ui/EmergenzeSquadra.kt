package io.github.andreadp271.castelsafe.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.andreadp271.castelsafe.data.Emergenze
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlin.math.roundToInt

private val AMBRA = Color(0xFFD97706)
/** Il riquadro «Altro» della squadra resta com'è dopo ogni aggiornamento dei dati. */
private var altroAperto by mutableStateOf(false)


/** Scheda "La squadra": tutto quello che serve a chi è sul campo. */
internal fun LazyListScope.squadraItems(em: Em) {
    val s = em.sq
    val sid = s.s("id")
    val mia = em.postazione(s.s("postazione_id"))

    // messaggi nuovi dal COC
    items(em.messaggi.filter { it["letto"] == null || it["letto"] is JsonNull }, key = { "m" + it.s("id") }) { m ->
        Scheda(AMBRA) {
            TestataScheda(ic("msg"), AMBRA, "Messaggio dal COC", ora(m.n("t") ?: 0) + if (m.s("a").isEmpty()) " · a tutte le squadre" else "")
            Text(m.s("testo"), style = MaterialTheme.typography.bodyLarge)
            Button({ em.esegui { Emergenze.letto(m.s("id")) } }, Modifier.fillMaxWidth()) { Icon(ic("check"), null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Ricevuto") }
        }
    }

    // la squadra vede UNA cosa: cosa fare adesso, con pochi pulsanti grandi (i volontari sono spesso poco pratici di telefono)
    item(key = "adesso") { FaiAdesso(em, s, em.postazione(s.s("postazione_id"))) }

    item(key = "dove") {
        Panel(padding = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) { GpsRiga(em, s) }
            }
        }
    }

    item(key = "t-chiedi") { SectionTitle("Hai bisogno di qualcosa?") }
    item(key = "chiedi") {
        Panel(padding = 12.dp) {
            RICH_ORDINE.filter { it != "rientro" }.chunked(2).forEach { riga ->
                Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    riga.forEach { k ->
                        FilledTonalButton({ em.chiedi(k) }, Modifier.weight(1f).heightIn(min = 52.dp), shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 12.dp)) {
                            Icon(ic(iconaRich(k)), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                            Text(Emergenze.richiesteNomi[k]?.replace("Messaggio", "Altro") ?: k, Modifier.weight(1f), maxLines = 2)
                        }
                    }
                    if (riga.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            val ultime = em.richieste.takeLast(5).reversed()
            if (ultime.isNotEmpty()) {
                Muted("Ultime richieste", Modifier.padding(start = 4.dp, top = 4.dp, bottom = 4.dp))
                ultime.forEach { r ->
                    Row(Modifier.padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(ora(r.n("t") ?: 0), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(em.richLabel(r) + if (r.s("testo").isNotEmpty()) " — " + r.s("testo") else "", Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val g = r.n("gestita")
                        if (g != null) Etichetta("${when (r.s("esito")) { "rifiutata" -> "rifiutata"; "confermata" -> "confermata"; else -> "presa" }} ${ora(g)}", if (r.s("esito") == "rifiutata") Color(0xFFDC2626) else Color(0xFF16A34A)) else Etichetta("in attesa", AMBRA)
                    }
                }
            }
        }
    }

    item(key = "altro") {
        Panel(onClick = { altroAperto = !altroAperto }, padding = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) { Text("Altro", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold); Muted("Stato, contatti, la vostra squadra") }
                Icon(ic("giu"), null, Modifier.size(20.dp))
            }
        }
    }
    if (altroAperto) {
    item(key = "stato") {
        Panel(onClick = { em.cambiaStato(s) }, padding = 14.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Dot(statoColore(s.stato()), 14)
                Column(Modifier.weight(1f)) { Muted("Stato della squadra"); Text(Emergenze.statiNomi[s.stato()] ?: s.stato(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                FilledTonalButton({ em.cambiaStato(s) }) { Text("Cambia") }
            }
        }
    }
    if (s.stato() != "fuori") item(key = "cambia-post") { FilledTonalButton({ em.cambiaPostazione(s) }, Modifier.fillMaxWidth()) { Icon(ic("pin"), null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Cambia postazione") } }
    item(key = "t-contatti") { SectionTitle("Contatti COC") }
    item(key = "contatti") { ContattiCoc(em) }

    item(key = "t-squadra") { SectionTitle("La vostra squadra") }
    item(key = "squadra") {
        Panel(padding = 14.dp) {
            FilledTonalButton({ em.wizard(false) }, Modifier.fillMaxWidth()) { Icon(ic("modifica"), null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Rivedi tutto passo passo") }
            CAMPI_SQ.keys.forEach { k -> RigaCampo(CAMPI_SQ[k]!!, s.campo(k)) { em.modificaCampo(s, k) } }
            if (s.turnoTxt().isNotEmpty()) RigaCampo("Turno", s.turnoTxt())
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            PresenzeBox(em, s)
        }
    }

    val letti = em.messaggi.filter { it["letto"] != null && it["letto"] !is JsonNull }.takeLast(5).reversed()
    if (letti.isNotEmpty()) {
        item(key = "t-letti") { SectionTitle("Messaggi ricevuti") }
        item(key = "letti") {
            Panel(padding = 14.dp) {
                letti.forEachIndexed { i, m ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(ora(m.n("t") ?: 0), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(m.s("testo"), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
    }
}

internal fun iconaRich(k: String): String = when (k) {
    "rinforzi" -> "raccolta"; "materiale" -> "attrezzi"; "sanitario" -> "sanitario"
    "rientro" -> "casa"; else -> "msg"
}

/** Sala operativa, responsabile, numeri utili e note del COC, con chiamata diretta. */
@Composable
internal fun ContattiCoc(em: Em) {
    val c = em.dati
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (c.s("note").isNotEmpty()) Scheda(Color(0xFFCA8A04), padding = 14.dp) {
            TestataScheda(ic("doc"), Color(0xFFCA8A04), "Note per le squadre")
            Text(c.s("note"), style = MaterialTheme.typography.bodyMedium)
        }
        Panel(padding = 0.dp) {
            Contatto(ic("radio"), Color(0xFF0E8A8A), "Sala operativa",
                listOf(c.s("gestore").ifEmpty { null }, c.s("radio").ifEmpty { null }?.let { "radio $it" }).filterNotNull().joinToString(" · ").ifEmpty { c.s("telefono").ifEmpty { "numero non indicato" } },
                c.s("telefono"))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Contatto(ic("persona"), Color(0xFF64748B), c.s("capo_nome").ifEmpty { "Responsabile COC" },
                listOf(c.s("capo_ruolo").ifEmpty { "Responsabile COC" }, c.s("capo_email").ifEmpty { null }).filterNotNull().joinToString(" · "), c.s("capo_telefono"))
            c.list("contatti").forEach { k ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Contatto(ic("phone"), MaterialTheme.colorScheme.primary, k.s("nome").ifEmpty { "Numero" }, k.s("telefono"), k.s("telefono"))
            }
        }
    }
}

@Composable
private fun Contatto(icona: androidx.compose.ui.graphics.painter.Painter, c: Color, titolo: String, sotto: String, tel: String) {
    Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
        TestataScheda(icona, c, titolo, sotto) { if (tel.isNotEmpty()) ChiamaBtn(tel, "Chiama $titolo") }
    }
}

/** Se la squadra sta condividendo il GPS: serve alla scheda della postazione (pulsante «Postazione raggiunta»). */
internal object GpsStato { var attivo by mutableStateOf(false) }

/** Condivisione della posizione GPS col COC: attiva solo mentre la schermata è aperta, con lo schermo acceso. */
@Composable
private fun GpsRiga(em: Em, s: JsonObject) {
    val ctx = LocalContext.current
    var attivo by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(attivo) { GpsStato.attivo = attivo }
    val chiedi = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) attivo = true else em.avviso("Il telefono non dà il permesso di leggere la posizione.")
    }
    DisposableEffect(attivo) {
        if (!attivo) return@DisposableEffect onDispose { }
        val lm = ctx.getSystemService(LocationManager::class.java)
        var ultimo = 0L
        val ascolto = object : LocationListener {
            override fun onLocationChanged(loc: Location) {
                val t = System.currentTimeMillis()
                if (t - ultimo < 10_000) return
                ultimo = t
                CoroutineScope(Dispatchers.IO).launch { runCatching { Emergenze.posizione(loc.latitude, loc.longitude, loc.accuracy.roundToInt()) } }
            }
        }
        val permesso = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (permesso) {
            for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) runCatching { lm.requestLocationUpdates(p, 5000L, 0f, ascolto) }
        }
        (ctx as? Activity)?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            lm.removeUpdates(ascolto)
            (ctx as? Activity)?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            CoroutineScope(Dispatchers.IO).launch { runCatching { Emergenze.posizioneOff() } }
        }
    }
    val g = s.obj("gps")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(if (attivo) "Posizione GPS condivisa" else "Posizione GPS", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Muted(
                if (!attivo) "Il COC vi vede sulla mappa finché questa schermata resta aperta."
                else if (g != null) "inviata ${fa(g.n("t") ?: 0)}" + (g.n("acc")?.takeIf { it > 0 }?.let { " · ±$it m" } ?: "") else "in attesa del GPS…"
            )
        }
        Switch(attivo, { on ->
            if (!on) attivo = false
            else if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) attivo = true
            else chiedi.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        })
    }
}

/** Cosa fare adesso: una sola scheda con la destinazione (postazione o emergenza) e i pulsanti grandi. Stessi stati del portale web. */
@Composable
private fun FaiAdesso(em: Em, s: JsonObject, p: JsonObject?) {
    val ctx = LocalContext.current
    val sala = em.dati.s("telefono")
    val stato = s.stato()
    val c = if (stato == "fuori" || p == null) MaterialTheme.colorScheme.outline else colore(p.s("colore"))
    Scheda(c, padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Dot(statoColore(stato), 12)
            Text(Emergenze.statiNomi[stato] ?: stato, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        @Composable fun Tt(t: String) = Text(t.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (stato == "fuori") {
            Tt("Siete fuori servizio"); Text("Quando iniziate, toccate il pulsante", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (s.strs("membri").isNotEmpty()) Button({ em.esegui { Emergenze.presenza(em.coc, s.s("id"), "*", true) } }, Modifier.fillMaxWidth().heightIn(min = 56.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF15803D))) {
                Icon(ic("check"), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Iniziamo il servizio")
            }
        } else if (p == null) {
            Tt("Nessuna destinazione"); Text("Aspettate indicazioni dalla sala operativa", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        } else {
            val viaggio = stato == "trasferimento"; val sulPosto = stato == "impegnata"; val segn = p.isSegn()
            val lat = p.d("lat"); val lon = p.d("lon")
            Tt(if (viaggio) "Andate a" else if (sulPosto) "Siete sul posto" else if (p.s("id") == "coc") "Siete alla sede" else "Siete a")
            if (segn) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GravBadge(p.s("gravita"), 32.dp); Text(p.s("nome"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            } else Text(p.s("nome"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (segn) GravTag(p.s("gravita"))
            if (p.s("note").isNotEmpty()) Text(p.s("note"), style = MaterialTheme.typography.bodyLarge)
            val naviga = @Composable { chiaro: Boolean ->
                if (lat != null && lon != null) {
                    val modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    val contenuto: @Composable RowScope.() -> Unit = { Icon(ic("naviga"), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Naviga") }
                    if (chiaro) OutlinedButton({ navigateTo(ctx, lat, lon, p.s("nome")) }, modifier, content = contenuto) else Button({ navigateTo(ctx, lat, lon, p.s("nome")) }, modifier, content = contenuto)
                }
            }
            if (viaggio) {
                naviga(false)
                Button({ em.esegui { Emergenze.miaSquadra("stato" to "impegnata") } }, Modifier.fillMaxWidth().heightIn(min = 56.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF15803D))) {
                    Icon(ic("check"), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Siamo arrivati")
                }
                if (GpsStato.attivo) Muted("Con il GPS acceso l'arrivo si segna da solo.")
            } else if (sulPosto) {
                if (em.richieste.any { it.s("tipo") == "rientro" && (it["gestita"] == null || it["gestita"] is JsonNull) }) {
                    Text("Avvisato il COC: aspettate indicazioni.", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                    naviga(true)
                } else {
                    Button({ em.esegui { Emergenze.richiesta("rientro", "") } }, Modifier.fillMaxWidth().heightIn(min = 56.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF15803D))) {
                        Icon(ic("casa"), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Abbiamo finito: rientriamo")
                    }
                    naviga(true)
                }
            } else if (p.s("id") != "coc") naviga(true)
            val altre = (em.squadre + em.st.list("altre")).filter { it.s("postazione_id") == p.s("id") && it.s("id") != s.s("id") }
            if (altre.isNotEmpty()) Muted("Con voi: " + altre.joinToString(", ") { it.nome() })
        }
        // sempre ben visibili, in qualunque stato: il cittadino che ha segnalato l'emergenza (se la destinazione lo è) e la sala operativa
        val cont = p?.takeIf { it.isSegn() }?.obj("contatto")
        if (cont != null && cont.s("telefono").isNotEmpty()) {
            Button({ dial(ctx, cont.s("telefono").replace(Regex("[^\\d+]"), "")) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Icon(ic("phone"), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Chiama ${cont.s("nome").ifEmpty { "il cittadino" }}")
            }
            Muted("Cittadino che ha segnalato" + cont.s("nome").takeIf { it.isNotEmpty() }?.let { ": $it" }.orEmpty())
        }
        if (sala.isNotEmpty()) Button({ dial(ctx, sala.replace(Regex("[^\\d+]"), "")) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
            Icon(ic("phone"), null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Chiama la sala operativa")
        }
    }
}
