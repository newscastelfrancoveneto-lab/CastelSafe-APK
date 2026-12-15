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
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.github.andreadp271.castelsafe.data.Emergenze
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlin.math.roundToInt

/** Scheda "La squadra": tutto quello che la pagina web mostra a chi è sul campo. */
internal fun LazyListScope.squadraItems(em: Em) {
    val s = em.sq
    val sid = s.s("id")
    val mia = em.postazione(s.s("postazione_id"))

    // messaggi nuovi dal COC
    items(em.messaggi.filter { it["letto"] == null || it["letto"] is JsonNull }) { m ->
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Messaggio dal COC", fontWeight = FontWeight.SemiBold)
                Muted(ora(m.n("t") ?: 0) + if (m.s("a").isEmpty()) " · a tutte le squadre" else "")
                Text(m.s("testo"))
                Button({ em.esegui { Emergenze.letto(m.s("id")) } }, Modifier.fillMaxWidth()) { Text("Ricevuto") }
            }
        }
    }

    item {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Dot(statoColore(s.s("stato")), 16)
                Column(Modifier.weight(1f)) { Muted("Stato della squadra"); Text(Emergenze.statiNomi[s.s("stato")] ?: s.s("stato"), fontWeight = FontWeight.SemiBold) }
                FilledTonalButton({ em.cambiaStato(s) }) { Text("Cambia stato") }
            }
        }
    }

    item { SectionTitle("La tua postazione assegnata") }
    item {
        val ctx = LocalContext.current
        Panel {
            if (mia == null) {
                Text("Nessuna postazione assegnata", fontWeight = FontWeight.SemiBold)
                Muted("Attendi indicazioni o chiama la sala operativa.")
            } else {
                Text(mia.s("nome"), fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                if (mia.s("note").isNotEmpty()) Muted(mia.s("note"))
                val altre = (em.squadre + em.st.list("altre")).filter { it.s("postazione_id") == mia.s("id") && it.s("id") != sid }
                if (altre.isNotEmpty()) Muted("Con voi: " + altre.joinToString(", ") { it.s("nome") })
                val lat = mia.d("lat"); val lon = mia.d("lon")
                if (lat != null && lon != null) Button({ navigateTo(ctx, lat, lon, mia.s("nome")) }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Naviga fin qui") }
            }
            OutlinedButton({ em.cambiaPostazione(s) }, Modifier.fillMaxWidth()) { Text(if (mia == null) "Scegli la postazione" else "Cambia postazione") }
        }
    }

    item { SectionTitle("Dove siete adesso") }
    item {
        Panel {
            RigaCampo("Posizione attuale (la vede il COC)", s.s("posizione")) { em.modificaCampo(s, "posizione") }
            if (mia != null && s.s("posizione") != "In postazione")
                OutlinedButton({ em.esegui { Emergenze.miaSquadra("posizione" to "In postazione") } }, Modifier.fillMaxWidth()) { Text("Siamo in postazione") }
        }
    }
    item { GpsCard(em, s) }

    item { SectionTitle("Chiedi al COC") }
    item {
        Panel {
            RICH_ORDINE.chunked(2).forEach { riga ->
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    riga.forEach { k -> FilledTonalButton({ em.chiedi(k) }, Modifier.weight(1f)) { Text(Emergenze.richiesteNomi[k] ?: k, maxLines = 2) } }
                    if (riga.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            em.richieste.takeLast(5).reversed().forEach { r ->
                Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Muted(ora(r.n("t") ?: 0))
                    Text((Emergenze.richiesteNomi[r.s("tipo")] ?: r.s("tipo")) + if (r.s("testo").isNotEmpty()) " — " + r.s("testo") else "", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    val g = r.n("gestita")
                    if (g != null) Etichetta("Presa in carico ${ora(g)}", Color(0xFF16A34A)) else Etichetta("In attesa", Color(0xFFB45309))
                }
            }
        }
    }

    item { SectionTitle("Contatti COC") }
    item { ContattiCoc(em) }

    item { SectionTitle("La tua squadra") }
    item {
        Panel {
            CAMPI_SQ.keys.filter { it != "posizione" }.forEach { k ->
                val v = if (k in LISTE_SQ) s.strs(k).let { l -> if (k == "membri" && l.isNotEmpty()) "${l.size} · " + l.joinToString(", ") else l.joinToString(", ") } else s.s(k)
                RigaCampo(CAMPI_SQ[k]!!, v) { em.modificaCampo(s, k) }
            }
            PresenzeBox(em, s)
        }
    }

    val letti = em.messaggi.filter { it["letto"] != null && it["letto"] !is JsonNull }.takeLast(5).reversed()
    if (letti.isNotEmpty()) {
        item { SectionTitle("Messaggi ricevuti") }
        item { Panel { letti.forEach { m -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Muted(ora(m.n("t") ?: 0)); Text(m.s("testo")) } } } }
    }
}

/** Telefono, radio, responsabile, numeri utili e note del COC, con chiamata diretta. */
@Composable
internal fun ContattiCoc(em: Em) {
    val c = em.dati
    val ctx = LocalContext.current
    Panel {
        if (c.s("note").isNotEmpty()) { Text(c.s("note")); Spacer(Modifier.height(8.dp)) }
        val ref = c.s("gestore")
        if (c.s("telefono").isNotEmpty())
            Button({ dial(ctx, c.s("telefono")) }, Modifier.fillMaxWidth()) { Text("Chiama la sala operativa · ${c.s("telefono")}") }
        if (ref.isNotEmpty()) Muted("Referente: $ref")
        if (c.s("radio").isNotEmpty()) Muted("Radio: ${c.s("radio")}")
        if (c.s("capo_nome").isNotEmpty() || c.s("capo_telefono").isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(c.s("capo_nome").ifEmpty { "Responsabile COC" }, fontWeight = FontWeight.SemiBold)
            Muted(c.s("capo_ruolo"))
            if (c.s("capo_telefono").isNotEmpty()) TextButton({ dial(ctx, c.s("capo_telefono")) }) { Text(c.s("capo_telefono")) }
        }
        c.list("contatti").forEach { k ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(k.s("nome").ifEmpty { "Numero" }); Muted(k.s("telefono")) }
                TextButton({ dial(ctx, k.s("telefono")) }) { Text("Chiama") }
            }
        }
    }
}

/** Condivisione della posizione GPS col COC: attiva solo mentre la schermata è aperta, con lo schermo acceso. */
@Composable
private fun GpsCard(em: Em, s: kotlinx.serialization.json.JsonObject) {
    val ctx = LocalContext.current
    var attivo by rememberSaveable { mutableStateOf(false) }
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
    Panel {
        if (!attivo) {
            Muted("Se la condividi, il COC vede sulla mappa dove siete. Tieni questa schermata aperta in primo piano: lo schermo resta acceso.")
            Button({
                val ok = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (ok) attivo = true else chiedi.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }, Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("Condividi la posizione") }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Dot(Color(0xFF16A34A))
                Column(Modifier.weight(1f)) {
                    Text("Posizione condivisa", fontWeight = FontWeight.SemiBold)
                    Muted(if (g != null) "inviata ${fa(g.n("t") ?: 0)}" + (g.n("acc")?.takeIf { it > 0 }?.let { " · ±$it m" } ?: "") else "in attesa del GPS…")
                }
                OutlinedButton({ attivo = false }) { Text("Smetti") }
            }
        }
    }
}
