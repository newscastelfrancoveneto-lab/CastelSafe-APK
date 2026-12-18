package io.github.andreadp271.castelsafe.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.andreadp271.castelsafe.data.Admin
import io.github.andreadp271.castelsafe.data.Stations
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Date
import java.util.Locale

private val OK = Color(0xFF16A34A)
private val AVVISO = Color(0xFFD97706)
private val ERRORE = Color(0xFFDC2626)
private val PASSATO = Color(0xFF6B7280)

private class Diag(
    val salute: Result<JsonObject>, val stato: Result<JsonObject>, val sensori: Result<JsonObject>,
    val statistiche: Result<JsonObject>, val raspi: Result<JsonObject>,
)

private fun JsonObject.bool(k: String): Boolean? = this[k]?.takeIf { it !is JsonNull }?.jsonPrimitive?.booleanOrNull
private fun JsonObject.obj2(k: String): JsonObject = (this[k] as? JsonObject) ?: JsonObject(emptyMap())
private fun etaTesto(min: Long?): String = when {
    min == null -> "mai"
    min < 60 -> "$min min fa"
    min < 48 * 60 -> "${min / 60} h ${min % 60} min fa"
    else -> "${min / 1440} giorni fa"
}
private fun oraIso(iso: String?): String = runCatching { SimpleDateFormat("dd/MM HH:mm", Locale.ITALY).format(Date.from(Instant.parse(iso))) }.getOrDefault(iso ?: "—")

/** Diagnostica del sistema: statistiche, Raspberry, stazioni, certificato ARPAV e sensori. */
@Composable
internal fun AdminDiagnostica(onScaduta: () -> Unit) {
    val scope = rememberCoroutineScope()
    var diag by remember { mutableStateOf<Diag?>(null) }
    var attesa by remember { mutableStateOf(false) }
    var ore by remember { mutableIntStateOf(24) }
    var aggiornato by remember { mutableStateOf("") }

    fun carica() {
        if (attesa) return
        attesa = true
        scope.launch {
            val d = coroutineScope {
                val h = async { runCatching { Admin.salute() } }
                val s = async { runCatching { Admin.statoMonitor() } }
                val se = async { runCatching { Admin.sensori() } }
                val st = async { runCatching { Admin.statistiche() } }
                val r = async { runCatching { Admin.raspi(ore) } }
                Diag(h.await(), s.await(), se.await(), st.await(), r.await())
            }
            if (listOf(d.salute, d.stato, d.sensori, d.statistiche, d.raspi).any { it.exceptionOrNull() is Admin.NonAutorizzato }) onScaduta() else diag = d
            aggiornato = SimpleDateFormat("HH:mm:ss", Locale.ITALY).format(Date())
            attesa = false
        }
    }
    LaunchedEffect(Unit) { carica() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(screenPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Muted(if (attesa) "Aggiorno…" else if (aggiornato.isEmpty()) "" else "Aggiornato alle $aggiornato", Modifier.weight(1f))
            OutlinedButton({ carica() }, enabled = !attesa) { Text("Aggiorna") }
        }
        val d = diag
        if (d == null) { if (attesa) Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@Column }
        Statistiche(d.statistiche)
        Raspberry(d.raspi, ore) { nuove ->
            ore = nuove
            scope.launch { runCatching { Admin.raspi(nuove) }.onSuccess { r -> diag = Diag(d.salute, d.stato, d.sensori, d.statistiche, Result.success(r)) } }
        }
        StazioniMonitor(d.salute, d.stato)
        CertificatoArpav(d.salute)
        SensoriSoglie(d.sensori)
    }
}

@Composable
private fun Sezione(titolo: String, content: @Composable ColumnScope.() -> Unit) {
    Panel {
        Text(titolo, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun Errore(r: Result<JsonObject>): Boolean {
    val e = r.exceptionOrNull() ?: return false
    Text(e.message ?: "Dati non disponibili", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    return true
}

@Composable
private fun Riga(etichetta: String, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(etichetta, Modifier.weight(0.42f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.weight(0.58f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable
private fun Tessera(valore: String, etichetta: String, modifier: Modifier = Modifier) {
    Surface(modifier, shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(valore, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(etichetta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Statistiche(r: Result<JsonObject>) = Sezione("Statistiche utenti") {
    if (Errore(r)) return@Sezione
    val d = r.getOrThrow()
    val oggi = d.obj2("today")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Tessera(d.s("online_now").ifEmpty { "0" }, "online ora")
        Tessera(oggi.s("users").ifEmpty { "0" }, "utenti oggi")
        Tessera(oggi.s("opens").ifEmpty { "0" }, "aperture oggi")
        Tessera(oggi.s("installed").ifEmpty { "0" }, "app installata (oggi)")
        Tessera(d.s("push_subscribers").ifEmpty { "0" }, "iscritti push")
    }
    val giorni = d.list("daily").map { it.n("users") ?: 0L }
    if (giorni.isNotEmpty()) {
        val colore = MaterialTheme.colorScheme.primary
        val max = (giorni.maxOrNull() ?: 1L).coerceAtLeast(1L)
        Canvas(Modifier.fillMaxWidth().height(80.dp).padding(top = 12.dp)) {
            val w = size.width / giorni.size
            giorni.forEachIndexed { i, u ->
                val h = (size.height * u / max).coerceAtLeast(2f)
                drawRect(colore, Offset(i * w + 1f, size.height - h), Size((w - 2f).coerceAtLeast(1f), h))
            }
        }
        Muted("Utenti unici al giorno, ultimi ${giorni.size} giorni (massimo $max)", Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Raspberry(r: Result<JsonObject>, ore: Int, onOre: (Int) -> Unit) = Sezione("Raspberry e batteria") {
    if (Errore(r)) return@Sezione
    val d = r.getOrThrow()
    val st = d["stato"] as? JsonObject
    val sys = d.obj2("sistema")
    if (st == null) Text("Il monitor della batteria non risponde (servizio x728-shutdown fermo?).", color = MaterialTheme.colorScheme.error)
    else {
        val v = st.d("voltage") ?: 0.0
        if ((st.n("eta_secondi") ?: 0) > 60) Muted("Il monitor non aggiorna da ${(st.n("eta_secondi") ?: 0) / 60} min.")
        Riga("Alimentazione") {
            if (st.bool("ac_lost") == true) Etichetta("Assente · a batteria", ERRORE) else Etichetta("Rete elettrica OK", OK)
            if (st.bool("ac_lost") == true) st.d("est_minutes")?.let { Muted("residuo ~${it.toInt()} min") }
        }
        Riga("Batteria") {
            if (v < 3.0) Etichetta("Molto scarica", ERRORE) else if (v < 3.5) Etichetta("Bassa", AVVISO) else Etichetta("OK", OK)
            Text("%.2f V".format(Locale.ITALY, v), fontWeight = FontWeight.Bold)
            st.d("percent")?.let { Muted("${it.coerceAtMost(100.0).toInt()}%") }
        }
        Riga("Internet") { when (st.bool("internet")) { false -> Etichetta("Assente", ERRORE); true -> Etichetta("OK", OK); else -> Etichetta("n/d", PASSATO) } }
        Riga("Collegamento") {
            val i = st.s("iface")
            Text(if (i.startsWith("eth") || i.startsWith("en")) "Ethernet ($i)" else if (i.startsWith("wl")) "Wi-Fi ($i, riserva)" else i.ifEmpty { "n/d" }, style = MaterialTheme.typography.bodyMedium)
        }
        (st["uplink"] as? JsonObject)?.let { u ->
            Riga("Uscita del Cudy") {
                when (u.s("tipo")) { "WAN" -> Etichetta("WAN (cavo)", OK); "SIM" -> Etichetta("SIM", AVVISO); else -> Etichetta("Nessuna", ERRORE) }
                u.s("ext_ip").takeIf { it.isNotEmpty() }?.let { Muted(it) }
            }
        }
        sys.n("uptime_s")?.let { s -> Riga("Acceso da") { Text("${s / 86400} g ${s % 86400 / 3600} h ${s % 3600 / 60} min", style = MaterialTheme.typography.bodyMedium) } }
        sys.d("temp_c")?.let { Riga("Temperatura CPU") { Text("${it.toInt()} °C", style = MaterialTheme.typography.bodyMedium) } }
        sys["throttled"]?.takeIf { it !is JsonNull }?.let { t -> val x = t.jsonPrimitive.content; Riga("Sotto-tensione") { if (x == "0x0") Etichetta("Nessuna", OK) else Etichetta(x, AVVISO) } }
    }
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(6 to "6 ore", 24 to "24 ore", 72 to "3 giorni", 168 to "7 giorni").forEach { (h, l) -> FilterChip(ore == h, { onOre(h) }, { Text(l) }) }
    }
    GraficoBatteria(d)
}

/** Tensione della batteria: linea blu, fasce rosa senza rete elettrica, grigie quando il Pi era spento, barra azzurra con la SIM. */
@Composable
private fun GraficoBatteria(d: JsonObject) {
    val pti = (d["storico"] as? JsonArray).orEmpty().mapNotNull { p ->
        val a = p as? JsonArray ?: return@mapNotNull null
        val t = (a.getOrNull(0) as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
        val v = (a.getOrNull(1) as? JsonPrimitive)?.doubleOrNull ?: return@mapNotNull null
        doubleArrayOf(t, v, if ((a.getOrNull(2) as? JsonPrimitive)?.booleanOrNull == true) 1.0 else 0.0, if ((a.getOrNull(3) as? JsonPrimitive)?.booleanOrNull == true) 1.0 else 0.0)
    }
    if (pti.size < 2) { Muted("Storico ancora troppo breve: servono un paio di minuti di dati.", Modifier.padding(top = 8.dp)); return }
    val t1 = d.d("adesso") ?: pti.last()[0]
    val t0 = t1 - (pti.last()[0] - pti.first()[0]).coerceAtLeast(60.0)
    val gap = d.d("gap") ?: 180.0
    val vmin = minOf(2.6, pti.minOf { it[1] } - 0.05)
    val vmax = maxOf(4.4, pti.maxOf { it[1] } + 0.05)
    val linea = MaterialTheme.colorScheme.primary
    val griglia = MaterialTheme.colorScheme.outlineVariant
    Canvas(Modifier.fillMaxWidth().height(170.dp).padding(top = 10.dp)) {
        fun x(t: Double) = ((t - t0) / (t1 - t0) * size.width).toFloat()
        fun y(v: Double) = ((vmax - v) / (vmax - vmin) * size.height).toFloat()
        listOf(3.5 to AVVISO, 3.0 to ERRORE).forEach { (v, c) -> if (v > vmin && v < vmax) drawLine(c, Offset(0f, y(v)), Offset(size.width, y(v)), 2f) }
        drawLine(griglia, Offset(0f, size.height), Offset(size.width, size.height), 1f)
        var path = Path(); var aperto = false
        pti.forEachIndexed { i, p ->
            val prev = pti.getOrNull(i - 1)
            if (prev != null) {
                val x0 = x(prev[0]); val x1 = x(p[0])
                if (p[0] - prev[0] > gap) { drawRect(Color(0x33808080), Offset(x0, 0f), Size(x1 - x0, size.height)); if (aperto) drawPath(path, linea, style = Stroke(3f)); path = Path(); aperto = false }
                else if (prev[2] > 0) drawRect(Color(0x33DC2626), Offset(x0, 0f), Size((x1 - x0).coerceAtLeast(1f), size.height))
                if (prev[3] > 0 && p[0] - prev[0] <= gap) drawRect(Color(0xFF0EA5E9), Offset(x0, 0f), Size((x1 - x0).coerceAtLeast(1f), 8f))
            }
            if (!aperto) { path.moveTo(x(p[0]), y(p[1])); aperto = true } else path.lineTo(x(p[0]), y(p[1]))
        }
        if (aperto) drawPath(path, linea, style = Stroke(3f))
    }
    Muted("min %.2f V · max %.2f V · ultimo %.2f V".format(Locale.ITALY, pti.minOf { it[1] }, pti.maxOf { it[1] }, pti.last()[1]), Modifier.padding(top = 4.dp))
    Muted("Rosa: senza rete elettrica · Grigio: Pi spento · Azzurro: Cudy su SIM · Arancione 3,5 V bassa · Rosso 3,0 V da sostituire")
}

@Composable
private fun StazioniMonitor(salute: Result<JsonObject>, stato: Result<JsonObject>) = Sezione("Monitor stazioni") {
    if (salute.isFailure && stato.isFailure) { Errore(salute); return@Sezione }
    val h = salute.getOrNull() ?: JsonObject(emptyMap())
    val st = stato.getOrNull() ?: JsonObject(emptyMap())
    val hs = h.obj2("stazioni")
    val ids = (hs.keys + st.keys).toSortedSet()
    if (ids.isEmpty()) { Muted("Nessuna stazione letta finora."); return@Sezione }
    ids.forEachIndexed { i, id ->
        if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
        val a = hs.obj2(id); val b = st.obj2(id)
        val stale = a.bool("stale") ?: b.bool("stale") ?: true
        val fails = a.n("consecutive_failures")
        val eta = a.n("eta_minuti") ?: b.n("eta_minuti")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Stations.byId(id)?.name ?: id, fontWeight = FontWeight.SemiBold)
                Muted("$id · ultimo dato ${etaTesto(eta)}")
            }
            when {
                (fails ?: 0) >= 5 -> Etichetta("Irraggiungibile", ERRORE)
                stale -> Etichetta("Non aggiornata", AVVISO)
                (fails ?: 0) > 0 -> Etichetta("Errori recenti", AVVISO)
                else -> Etichetta("OK", OK)
            }
        }
        val errore = a.s("last_error")
        if (errore.isNotEmpty()) {
            val risolto = (fails ?: 0) == 0L && a.s("last_ok") > a.s("last_error_at")
            Text((if (risolto) "Risolto · " else "") + errore, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall,
                color = if (risolto) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
            Muted("${oraIso(a.s("last_error_at"))} · fallimenti consecutivi: ${fails ?: 0}")
        }
    }
    h.d("intervallo_secondi")?.let { Muted("Il monitor legge le stazioni ogni ${(it / 60).toInt()} minuti.", Modifier.padding(top = 10.dp)) }
}

@Composable
private fun CertificatoArpav(r: Result<JsonObject>) = Sezione("Collegamento ARPAV (SSL)") {
    if (Errore(r)) return@Sezione
    val s = r.getOrThrow().obj2("arpav_ssl")
    val test = s.s("self_test"); val fix = s.s("ultima_riparazione")
    Riga("Controllo all'avvio") {
        if (test.isEmpty()) Etichetta("Non eseguito", AVVISO) else if (test.startsWith("FALLITO", true)) Etichetta("Fallito", ERRORE) else Etichetta("OK", OK)
    }
    if (test.isNotEmpty()) Muted(test + " · " + oraIso(s.s("self_test_at")))
    Riga("Riparazione automatica") {
        if (fix.isEmpty()) Etichetta("Mai servita", OK) else if (fix.startsWith("fallita", true)) Etichetta("Fallita", ERRORE) else if (fix.startsWith("aggiunto", true)) Etichetta("Eseguita", AVVISO) else Etichetta("Nessuna modifica", OK)
    }
    if (fix.isNotEmpty()) Muted(fix + " · " + oraIso(s.s("ultima_riparazione_at")))
    s.s("certificato_al_guasto").takeIf { it.isNotEmpty() }?.let { Riga("Certificato al guasto") { Text(it, style = MaterialTheme.typography.bodySmall) } }
}

@Composable
private fun SensoriSoglie(r: Result<JsonObject>) = Sezione("Sensori e soglie") {
    if (Errore(r)) return@Sezione
    val d = r.getOrThrow()
    val monitor = d.obj2("monitor_state"); val logica = d.obj2("logic_state")
    var righe = 0
    monitor.keys.sorted().forEach { sid ->
        val sensori = monitor.obj2(sid).obj2("sensori")
        if (sensori.isEmpty()) return@forEach
        Text(Stations.byId(sid)?.name ?: sid, Modifier.padding(top = if (righe > 0) 12.dp else 0.dp), fontWeight = FontWeight.SemiBold)
        sensori.keys.sorted().forEach { tipo ->
            val v = sensori[tipo]
            val valore = if (v is JsonObject) "${v.s("valore").ifEmpty { "—" }} ${v.s("unita")}".trim() else v?.jsonPrimitive?.content ?: "—"
            val livello = logica["$sid:$tipo:level"]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
            righe++
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Stations.label(tipo), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(valore, Modifier.padding(horizontal = 8.dp), fontWeight = FontWeight.Medium)
                when (livello) {
                    null -> {}
                    "none" -> Etichetta("Sotto soglia", OK)
                    "giallo" -> Etichetta("Giallo", AVVISO)
                    else -> Etichetta(livello.replaceFirstChar { it.uppercase() }, ERRORE)
                }
            }
        }
    }
    if (righe == 0) Muted("Nessun valore letto finora.")
}
