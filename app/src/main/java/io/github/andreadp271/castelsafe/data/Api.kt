package io.github.andreadp271.castelsafe.data

import android.util.Xml
import io.github.andreadp271.castelsafe.BuildConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.IOException
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/** Accesso al server CastelSafe (Raspberry) e parsing delle risposte. */
object Api {
    val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", "CastelSafe-Android/${BuildConfig.VERSION_NAME}").build())
        }
        .build()

    private val overpassClient = client.newBuilder().readTimeout(60, TimeUnit.SECONDS).build()

    private fun getBytes(url: String, c: OkHttpClient = client): ByteArray {
        c.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("Il server ha risposto ${r.code}")
            return r.body!!.bytes()
        }
    }

    fun getText(url: String): String = decode(getBytes(url))

    /** UTF-8 se valido, altrimenti ISO-8859-1 (alcuni XML ARPAV, es. stazione 0102). */
    fun decode(bytes: ByteArray): String = try {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes)).toString()
    } catch (e: CharacterCodingException) {
        String(bytes, Charsets.ISO_8859_1)
    }

    private fun url(path: String) = Config.API_BASE + path

    // ── Endpoints ────────────────────────────────────────────────────────────

    suspend fun allertaRaw(): String = withContext(Dispatchers.IO) { getText(url("/api/allerta")) }
    fun parseAllerta(s: String): Allerta = json.decodeFromString(Allerta.serializer(), s)

    suspend fun monitorRaw(): String = withContext(Dispatchers.IO) { getText(url("/api/monitor/stato")) }
    fun parseMonitor(s: String): Map<String, StatoStazione> =
        json.parseToJsonElement(s).jsonObject.mapValues { json.decodeFromJsonElement(StatoStazione.serializer(), it.value) }

    suspend fun closuresRaw(): String = withContext(Dispatchers.IO) { getText(url("/api/closures")) }
    suspend fun segnalazioniRaw(): String = withContext(Dispatchers.IO) { getText(url("/api/segnalazioni")) }
    fun parseSegnalazioni(s: String): List<kotlinx.serialization.json.JsonObject> = json.parseToJsonElement(s).jsonArray.map { it.jsonObject }
    suspend fun meteoRaw(): String = withContext(Dispatchers.IO) { getText(url("/api/arpav/bollettino-utenti")) }
    suspend fun stationXml(id: String): String = withContext(Dispatchers.IO) { getText(url("/api/arpav/xml/$id")) }

    suspend fun feed(after: Long): FeedResponse = withContext(Dispatchers.IO) {
        json.decodeFromString(FeedResponse.serializer(), getText(url("/api/notifiche/feed?dopo=$after&limite=50")))
    }

    /** Statistiche anonime: stesso schema della PWA (ID casuale, nessun IP salvato). */
    suspend fun analyticsHit(cid: String) = withContext(Dispatchers.IO) {
        val body = """{"cid":"$cid","standalone":true}""".toRequestBody("application/json".toMediaType())
        runCatching {
            client.newCall(Request.Builder().url(url("/api/analytics/hit")).post(body).build()).execute().close()
        }
    }

    /** Mirror Overpass pubblici, gli stessi della PWA (overpass.osm.ch escluso: risponde subito ma vuoto). */
    private val overpassMirrors = listOf(
        "https://overpass.private.coffee/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
        "https://overpass.monicz.dev/api/interpreter",
        "https://overpass.openstreetmap.fr/api/interpreter",
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
        "https://overpass-api.de/api/interpreter",
        "https://lz4.overpass-api.de/api/interpreter",
    )

    private val emptyElements = Regex(""""elements"\s*:\s*\[\s*]""")

    /**
     * Query Overpass "multicanale" come la PWA: la stessa richiesta parte in parallelo verso tutti
     * i mirror e il proxy del server, vince la prima risposta valida e le altre vengono annullate.
     * Una risposta senza elementi vale solo se nessun altro canale ne dà una piena.
     */
    suspend fun overpass(query: String): String = coroutineScope {
        val endpoints = listOf(url("/api/overpass")) + overpassMirrors
        val winner = CompletableDeferred<String>()
        var empty: String? = null
        var last: Exception? = null
        val jobs = endpoints.map { endpoint ->
            launch(Dispatchers.IO) {
                try {
                    val body = FormBody.Builder().add("data", query).build()
                    val call = overpassClient.newCall(Request.Builder().url(endpoint).post(body).build())
                    val text = kotlinx.coroutines.runInterruptible { call.execute() }.use { r ->
                        if (!r.isSuccessful) throw IOException("OpenStreetMap: HTTP ${r.code}")
                        r.body!!.string()
                    }
                    if (!text.trimStart().startsWith("{")) throw IOException("OpenStreetMap: risposta non valida")
                    if (emptyElements.containsMatchIn(text)) empty = text
                    else winner.complete(text)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    last = e
                }
            }
        }
        launch { jobs.joinAll(); winner.complete(empty ?: throw (last ?: IOException("OpenStreetMap non raggiungibile"))) }
        try { winner.await() } finally { coroutineContext.cancelChildren() }
    }

    // ── Parsing chiusure (GeoJSON) ───────────────────────────────────────────

    fun parseClosures(s: String): List<Chiusura> =
        json.parseToJsonElement(s).jsonArray.mapNotNull { f ->
            runCatching {
                val o = f.jsonObject
                val p = o["properties"]?.jsonObject ?: JsonObject(emptyMap())
                fun str(k: String) = p[k]?.jsonPrimitive?.contentOrNull.orEmpty()
                val giornaliera = p["daily"]?.jsonPrimitive?.contentOrNull == "true"
                val forme = mutableListOf<List<Pair<Double, Double>>>()
                val punti = mutableListOf<Pair<Double, Double>>()
                o["geometry"]?.let { collectGeometry(it, forme, punti) }
                Chiusura(
                    id = str("id"),
                    titolo = str("title").ifBlank { "Avviso" },
                    descrizione = str("description"),
                    aree = (p["osmNames"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(),
                    inizio = Chiusura.dataOra(str("startDate"), str("startTime"), LocalTime.MIN),
                    fine = Chiusura.dataOra(str("endDate"), str("endTime"), LocalTime.of(23, 59)),
                    // fascia giornaliera: «dal 12/12/2026 al 19/12/2026, ogni giorno dalle 08:00 alle 10:00»
                    inizioTesto = if (giornaliera) itDate(str("startDate")) else listOf(itDate(str("startDate")), str("startTime")).filter { it.isNotBlank() }.joinToString(" "),
                    fineTesto = if (giornaliera) "${itDate(str("endDate"))}, ogni giorno dalle ${str("startTime").ifBlank { "00:00" }} alle ${str("endTime").ifBlank { "23:59" }}"
                        else listOf(itDate(str("endDate")), str("endTime")).filter { it.isNotBlank() }.joinToString(" "),
                    giornaliera = giornaliera,
                    daOra = runCatching { LocalTime.parse(str("startTime")) }.getOrDefault(LocalTime.MIN),
                    aOra = runCatching { LocalTime.parse(str("endTime")) }.getOrDefault(LocalTime.of(23, 59)),
                    forme = forme,
                    punti = punti,
                )
            }.getOrNull()
        }

    private fun itDate(iso: String) = runCatching {
        java.time.LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
    }.getOrDefault(iso)

    private fun coord(e: JsonElement): Pair<Double, Double>? {
        val a = e.jsonArray
        val lon = a.getOrNull(0)?.jsonPrimitive?.doubleOrNull ?: return null
        val lat = a.getOrNull(1)?.jsonPrimitive?.doubleOrNull ?: return null
        return lat to lon
    }

    private fun collectGeometry(g: JsonElement, forme: MutableList<List<Pair<Double, Double>>>, punti: MutableList<Pair<Double, Double>>) {
        val o = g.jsonObject
        val c = o["coordinates"]
        when (o["type"]?.jsonPrimitive?.contentOrNull) {
            "Point" -> c?.let { coord(it) }?.let(punti::add)
            "MultiPoint" -> c?.jsonArray?.mapNotNull { coord(it) }?.let(punti::addAll)
            "LineString" -> c?.jsonArray?.mapNotNull { coord(it) }?.let(forme::add)
            "MultiLineString", "Polygon" -> c?.jsonArray?.forEach { r -> forme.add(r.jsonArray.mapNotNull { coord(it) }) }
            "MultiPolygon" -> c?.jsonArray?.forEach { poly -> poly.jsonArray.forEach { r -> forme.add(r.jsonArray.mapNotNull { coord(it) }) } }
            "GeometryCollection" -> o["geometries"]?.jsonArray?.forEach { collectGeometry(it, forme, punti) }
        }
    }

    // ── Parsing previsioni meteo (XML ARPAV) ─────────────────────────────────

    fun parseMeteo(xml: String, zone: String = Config.WEATHER_ZONE): Meteo {
        val p = Xml.newPullParser()
        p.setInput(StringReader(xml.substringAfter("?>", xml)))
        var emissione = ""
        var aggiornamento = ""
        val scadenze = mutableListOf<Scadenza>()
        var inZone = false
        var label = ""
        var values = mutableMapOf<String, String>()
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "data_emissione" -> emissione = p.getAttributeValue(null, "date").orEmpty()
                    "data_aggiornamento" -> aggiornamento = p.getAttributeValue(null, "date").orEmpty()
                    "meteogramma" -> inZone = p.getAttributeValue(null, "name") == zone
                    "scadenza" -> if (inZone) { label = p.getAttributeValue(null, "data").orEmpty(); values = mutableMapOf() }
                    "previsione" -> if (inZone) values[p.getAttributeValue(null, "title").orEmpty()] = p.getAttributeValue(null, "value").orEmpty()
                }
                XmlPullParser.END_TAG -> when (p.name) {
                    "meteogramma" -> if (inZone) inZone = false
                    "scadenza" -> if (inZone) {
                        val m = Regex("""^(.*?)\s+(mattina|pomeriggio|sera|notte)$""", RegexOption.IGNORE_CASE).find(label.trim())
                        scadenze += Scadenza(
                            etichetta = label,
                            giorno = m?.groupValues?.get(1) ?: label,
                            fascia = m?.groupValues?.get(2),
                            simbolo = values["Simbolo"].orEmpty(),
                            cielo = values["Cielo"].orEmpty(),
                            temperatura = values["Temperatura"].orEmpty().replace(Regex("""\s*C$"""), "°C"),
                            precipitazioni = values["Precipitazioni"].orEmpty(),
                            probabilita = values["Probabilita' precipitazione"].orEmpty(),
                            quotaNeve = values["Quota neve"].orEmpty(),
                            attendibilita = values["Attendibilita'"].orEmpty(),
                        )
                    }
                }
            }
        }
        if (scadenze.isEmpty()) throw IOException("Zona \"$zone\" non trovata nel bollettino meteo")
        return Meteo(emissione, aggiornamento, scadenze)
    }

    // ── Parsing storico stazione (XML ARPAV) ─────────────────────────────────

    /**
     * Gli ISTANTE dei dati sono già in ora legale italiana (la converte il server, che manda anche
     * SOLARE: l'ora solare ARPAV, senza ripetizioni, per ordinare e fare i conti).
     */
    private val arpavTime = DateTimeFormatter.ofPattern("yyyyMMddHHmm")

    fun parseStation(xml: String): List<Serie> {
        val p = Xml.newPullParser()
        p.setInput(StringReader(xml.substringAfter("?>", xml)))
        val out = mutableListOf<Serie>()
        var type = ""; var nome = ""; var unita = ""
        var punti = mutableListOf<Punto>()
        var istante: LocalDateTime? = null
        var solare: LocalDateTime? = null
        var text = StringBuilder()
        var inSensore = false
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> {
                    text = StringBuilder()
                    when (p.name) {
                        "SENSORE" -> { inSensore = true; type = ""; nome = ""; unita = ""; punti = mutableListOf() }
                        "DATI" -> {
                            istante = runCatching { LocalDateTime.parse(p.getAttributeValue(null, "ISTANTE"), arpavTime) }.getOrNull()
                            // SOLARE arriva dal server; con un server vecchio si ricava dall'ora legale
                            solare = p.getAttributeValue(null, "SOLARE")?.let { runCatching { LocalDateTime.parse(it, arpavTime) }.getOrNull() }
                                ?: istante?.let { Tempo.aSolare(it) }
                        }
                    }
                }
                XmlPullParser.TEXT -> text.append(p.text)
                XmlPullParser.END_TAG -> if (inSensore) when (p.name) {
                    "TYPE" -> type = text.toString().trim()
                    "PARAMNM" -> nome = text.toString().trim()
                    "UNITNM" -> unita = text.toString().trim()
                    "VM" -> istante?.let { punti += Punto(it, text.toString().trim().replace(',', '.').toDoubleOrNull(), solare ?: it) }
                    "SENSORE" -> { inSensore = false; if (type.isNotEmpty()) out += Serie(type, nome, unita, punti.sortedBy { it.solare }) }
                }
            }
        }
        return out
    }

    // ── OpenStreetMap: aree di protezione civile e corsi d'acqua ─────────────

    /** Confine comunale di Castelfranco Veneto (relazione OSM 45549). */
    private const val AREA = "area(3600045549)->.a;"

    val queryAree = """
        [out:json][timeout:30];$AREA
        (
          way["emergency"~"^(waiting_area|camp_area|staging_area)$"](area.a);
          way["emergency:waiting_area"="yes"](area.a);
          way["emergency:camp_area"="yes"](area.a);
          way["emergency:staging_area"](area.a);
        );
        out geom qt;
    """.trimIndent()

    val queryCorsiAcqua = """
        [out:json][timeout:30];$AREA
        (
          way["waterway"~"^(river|stream|canal|drain|ditch)$"](area.a);
          node["waterway"~"^(lock_gate|sluice_gate)$"](area.a);
          way["natural"="water"]["water"!~"^(river|stream|canal|ditch|drain)$"](area.a);
          way["bridge"]["bridge"!="no"]["highway"](area.a);
          way["bridge"]["bridge"!="no"]["railway"](area.a);
        );
        out geom qt;
    """.trimIndent()

    /** Vie con nome e località attorno al comune, per lo sfondo "mista" (come la PWA). */
    val queryNomi = """[out:json][timeout:40][bbox:45.6130,11.8670,45.7080,12.0020];(way["highway"]["highway"!~"^(proposed|construction|planned|abandoned|disused|razed)$"]["name"];node["place"]["name"];);out geom qt;"""

    private val noStrada = Regex("^(proposed|construction|planned|abandoned|disused|razed)$") // strade che non ci sono (ancora o più)
    private val piazza = Regex("^(piazza|piazzale|piazzetta|largo|campo)\\b", RegexOption.IGNORE_CASE) // nome al centro, dritto, su più righe
    private val zoomLuogo = mapOf("city" to 11, "town" to 11, "village" to 12, "suburb" to 13, "hamlet" to 14, "quarter" to 14, "neighbourhood" to 15, "locality" to 15, "isolated_dwelling" to 16)

    /** Un'etichetta ogni ~200 m di via (col pezzo di strada lungo cui scriverla, da zoom 16), le piazze al centro e le località dal loro zoom. */
    fun parseNomi(s: String): List<NomeOsm> {
        val m = 111320.0; val k = kotlin.math.cos(Math.toRadians(45.67))
        val visti = HashMap<String, MutableList<NomeOsm>>()
        // i tratti della stessa piazza (stesso nome, a meno di 300 m dal suo riquadro) si sommano nel riquadro: [sud, ovest, nord, est]
        val piazze = mutableListOf<Pair<String, DoubleArray>>()
        val strade = ways(s).filter { (t, _) -> t["name"] != null && !noStrada.matches(t["highway"].orEmpty()) }
        strade.filter { (t, g) -> piazza.containsMatchIn(t["name"]!!) || (g.first() == g.last() && t["area"] == "yes") }.forEach { (t, g) ->
            val n = t["name"]!!
            val (la0, lo0) = g[0]
            val pz = piazze.firstOrNull { (pn, r) -> pn == n && kotlin.math.hypot(maxOf(r[0] - la0, 0.0, la0 - r[2]) * m, maxOf(r[1] - lo0, 0.0, lo0 - r[3]) * k * m) < 300 }?.second
                ?: doubleArrayOf(la0, lo0, la0, lo0).also { piazze += n to it }
            g.forEach { (la, lo) -> pz[0] = minOf(pz[0], la); pz[1] = minOf(pz[1], lo); pz[2] = maxOf(pz[2], la); pz[3] = maxOf(pz[3], lo) }
        }
        val vie = strade.filter { (t, g) -> !piazza.containsMatchIn(t["name"]!!) && !(g.first() == g.last() && t["area"] == "yes") }.map { (t, g) ->
            Triple(t["name"]!!, g, (1 until g.size).map { i -> kotlin.math.hypot((g[i].second - g[i - 1].second) * k * m, (g[i].first - g[i - 1].first) * m) })
        }.sortedByDescending { it.third.sum() }.flatMap { (n, g, seg) ->
            val len = seg.sum()
            if (len < 60) return@flatMap emptyList()
            fun pt(i: Int, t: Double) = (g[i].first + (g[i + 1].first - g[i].first) * t) to (g[i].second + (g[i + 1].second - g[i].second) * t)
            val gia = visti.getOrPut(n) { mutableListOf() }
            val quanti = maxOf(1, (len / 200).toInt())
            // un nome ogni ~200 m di via, ciascuno col suo tratto di strada (±150 m), come la PWA
            (0 until quanti).mapNotNull { q ->
                val mid = (q + 0.5) * len / quanti; val da = mid - 150; val fino = mid + 150
                val tratto = mutableListOf<Pair<Double, Double>>(); var s0 = 0.0; var centro: Pair<Double, Double>? = null
                for (i in seg.indices) {
                    val s1 = s0 + seg[i]
                    fun t(x: Double) = if (seg[i] > 0) (x - s0) / seg[i] else 0.0
                    if (centro == null && s1 >= mid) centro = pt(i, t(mid))
                    if (s1 >= da && s0 <= fino) {
                        if (tratto.isEmpty()) tratto += pt(i, kotlin.math.max(0.0, t(da)))
                        if (s1 <= fino) tratto += g[i + 1] else { tratto += pt(i, t(fino)); break }
                    }
                    s0 = s1
                }
                val c = centro ?: return@mapNotNull null
                if (gia.any { kotlin.math.hypot((it.lat - c.first) * m, (it.lon - c.second) * k * m) < 150 }) return@mapNotNull null
                NomeOsm(n, c.first, c.second, 16, tratto).also { gia += it }
            }
        }
        val luoghi = json.parseToJsonElement(s).jsonObject["elements"]?.jsonArray.orEmpty().mapNotNull { el ->
            val o = el.jsonObject
            if (o["type"]?.jsonPrimitive?.contentOrNull != "node") return@mapNotNull null
            val t = o["tags"]?.jsonObject ?: return@mapNotNull null
            val nome = t["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val z = zoomLuogo[t["place"]?.jsonPrimitive?.contentOrNull] ?: return@mapNotNull null
            NomeOsm(nome, o["lat"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null, o["lon"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null, z)
        } + piazze.map { (n, r) -> NomeOsm(n, (r[0] + r[2]) / 2, (r[1] + r[3]) / 2, 16, piazza = true) }
        return luoghi.sortedBy { it.zoom } + vie
    }

    private fun elementi(s: String): List<JsonElement> = json.parseToJsonElement(s).jsonObject["elements"]?.jsonArray.orEmpty()

    private fun ways(s: String) = ways(elementi(s))

    private fun ways(elementi: List<JsonElement>): List<Pair<Map<String, String>, List<Pair<Double, Double>>>> =
        elementi.mapNotNull { el ->
            val o = el.jsonObject
            if (o["type"]?.jsonPrimitive?.contentOrNull != "way") return@mapNotNull null
            val tags = o["tags"]?.jsonObject?.mapValues { it.value.jsonPrimitive.contentOrNull.orEmpty() }.orEmpty()
            val geom = o["geometry"]?.jsonArray.orEmpty().mapNotNull { pt ->
                val po = pt.jsonObject
                val lat = po["lat"]?.jsonPrimitive?.doubleOrNull
                val lon = po["lon"]?.jsonPrimitive?.doubleOrNull
                if (lat != null && lon != null) lat to lon else null
            }
            if (geom.size < 2) null else tags to geom
        }

    fun parseAree(s: String): List<AreaPC> = ways(s).map { (t, g) ->
        val tipo = when {
            t["emergency"] == "camp_area" || t["emergency:camp_area"] == "yes" -> AreaPC.Tipo.RICOVERO
            t["emergency"] == "staging_area" || t.containsKey("emergency:staging_area") -> AreaPC.Tipo.AMMASSAMENTO
            else -> AreaPC.Tipo.ATTESA
        }
        AreaPC(tipo, t["name"] ?: t["ref"], g)
    }

    /**
     * Corsi d'acqua (linee) e chiuse (un solo punto). [bacino]: Avenale e Muson a monte del comune (stesso formato,
     * da tools/bacino.js della PWA); dove i due si sovrappongono vince [s], più fresco.
     */
    fun parseCorsiAcqua(s: String, bacino: String? = null): List<CorsoAcqua> {
        fun id(e: JsonElement) = e.jsonObject.let { it["type"] to it["id"] }
        val base = elementi(s); val gia = base.mapTo(HashSet(), ::id)
        val elementi = base + bacino?.let(::elementi).orEmpty().filter { id(it) !in gia }
        val tutte = ways(elementi)
        val ponti = tutte.filter { (t, _) -> t["bridge"].let { it != null && it != "no" } }.map { it.second }
        return tutte.filter { (t, _) -> t["waterway"] != null }.flatMap { (t, g) ->
            val nome = t["name"] ?: t["ref"]; val tipo = t["waterway"]!!
            val interrato = t["tunnel"].let { it != null && it != "no" } || t["covered"] == "yes" || (t["layer"]?.toDoubleOrNull() ?: 0.0) < 0
            // i tratti già interrati restano interi: sono comunque tratteggiati
            if (interrato) listOf(CorsoAcqua(nome, tipo, g, true)) else spezzaSottoPonti(g, ponti).map { (pezzo, ponte) -> CorsoAcqua(nome, tipo, pezzo, ponte) }
        } + chiuse(elementi) +
            // natural=water (laghetti, fossato, casse): non disegnate, servono a collegare chi entra e chi esce
            tutte.filter { (t, g) -> t["natural"] == "water" && t["waterway"] == null && g.size >= 4 && g.first() == g.last() }
                .map { (t, g) -> CorsoAcqua(t["name"], ACQUA, g) }
    }

    /** Tipo dei [CorsoAcqua] che sono aree natural=water. */
    const val ACQUA = "natural=water"

    /** Incrocio dei segmenti p-q e r-s (in metri): frazione lungo p-q, o null. */
    private fun incrocio(p: DoubleArray, q: DoubleArray, r: DoubleArray, s: DoubleArray): Double? {
        val d = (q[0] - p[0]) * (s[1] - r[1]) - (q[1] - p[1]) * (s[0] - r[0])
        if (d == 0.0) return null
        val t = ((r[0] - p[0]) * (s[1] - r[1]) - (r[1] - p[1]) * (s[0] - r[0])) / d
        val u = ((r[0] - p[0]) * (q[1] - p[1]) - (r[1] - p[1]) * (q[0] - p[0])) / d
        return if (t in 0.0..1.0 && u in 0.0..1.0) t else null
    }

    /**
     * Pezzi di un corso d'acqua (lat, lon): sotto i ponti (±7 m dall'incrocio con una strada o ferrovia su ponte,
     * la larghezza della strada) true, il resto false. OSM segna il ponte solo sulla strada. Come la PWA.
     */
    fun spezzaSottoPonti(g: List<Pair<Double, Double>>, ponti: List<List<Pair<Double, Double>>>): List<Pair<List<Pair<Double, Double>>, Boolean>> {
        val kx = kotlin.math.cos(Math.toRadians(45.67)) * 111320; val ky = 111320.0
        fun xy(c: Pair<Double, Double>) = doubleArrayOf(c.second * kx, c.first * ky)
        val cum = DoubleArray(g.size)
        for (i in 1 until g.size) { val a = xy(g[i - 1]); val b = xy(g[i]); cum[i] = cum[i - 1] + kotlin.math.hypot(b[0] - a[0], b[1] - a[1]) }
        val l = cum.last(); val tagli = mutableListOf<Double>()
        // riquadro di ogni ponte: [sud, ovest, nord, est]
        val box = ponti.map { p -> doubleArrayOf(p.minOf { it.first }, p.minOf { it.second }, p.maxOf { it.first }, p.maxOf { it.second }) }
        for (i in 1 until g.size) {
            val a = g[i - 1]; val b = g[i]
            for ((k, p) in ponti.withIndex()) {
                val r = box[k]
                if (r[1] > maxOf(a.second, b.second) || r[3] < minOf(a.second, b.second) || r[0] > maxOf(a.first, b.first) || r[2] < minOf(a.first, b.first)) continue
                for (j in 1 until p.size) incrocio(xy(a), xy(b), xy(p[j - 1]), xy(p[j]))?.let { tagli += cum[i - 1] + it * (cum[i] - cum[i - 1]) }
            }
        }
        if (tagli.isEmpty()) return listOf(g to false)
        val iv = mutableListOf<DoubleArray>()
        tagli.sorted().forEach { d ->
            val a = maxOf(0.0, d - 7); val b = minOf(l, d + 7)
            if (iv.isNotEmpty() && a <= iv.last()[1]) iv.last()[1] = b else iv += doubleArrayOf(a, b)
        }
        fun at(d: Double): Pair<Double, Double> {
            var i = 1; while (i < g.size - 1 && cum[i] < d) i++
            val t = (d - cum[i - 1]) / (cum[i] - cum[i - 1]).let { if (it == 0.0) 1.0 else it }
            return (g[i - 1].first + (g[i].first - g[i - 1].first) * t) to (g[i - 1].second + (g[i].second - g[i - 1].second) * t)
        }
        fun pezzo(a: Double, b: Double) = listOf(at(a)) + g.filterIndexed { i, _ -> cum[i] > a && cum[i] < b } + at(b)
        val out = mutableListOf<Pair<List<Pair<Double, Double>>, Boolean>>(); var prima = 0.0
        iv.forEach { (a, b) -> if (a > prima) out += pezzo(prima, a) to false; out += pezzo(a, b) to true; prima = b }
        if (prima < l) out += pezzo(prima, l) to false
        return out
    }

    /** Tratti a monte e a valle: linea -> indice del punto di confluenza; aree d'acqua attraversate (indici in aree). */
    data class Flusso(val monte: Map<Int, Int>, val valle: Map<Int, Int>, val areeMonte: Set<Int> = emptySet(), val areeValle: Set<Int> = emptySet())

    /**
     * Linee a monte e a valle della linea i (indici in [linee]). In OSM una via d'acqua è disegnata nel verso
     * della corrente. A valle conta la linea dal punto di confluenza in poi, a monte fino a lì.
     * [aree]: anelli natural=water; chi vi finisce dentro (o sul bordo) prosegue in chi ne esce. Come la PWA.
     * shortcut: solo la rete scaricata (comune, più il bacino a monte di Avenale e Muson) e verso come in OSM; vie disegnate al contrario sbagliano.
     */
    fun flussoAcqua(linee: List<List<Pair<Double, Double>>>, i: Int, aree: List<List<Pair<Double, Double>>> = emptyList()): Flusso {
        val punti = HashMap<Pair<Double, Double>, MutableList<Pair<Int, Int>>>()
        linee.forEachIndexed { j, c -> c.forEachIndexed { q, p -> punti.getOrPut(p) { mutableListOf() } += j to q } }
        fun fine(j: Int) = linee[j].size - 1
        fun dentro(p: Pair<Double, Double>, a: List<Pair<Double, Double>>): Boolean {
            var d = false; var y = a.size - 1
            for (x in a.indices) {
                if (a[x] == p) return true // nodo in comune col bordo
                if ((a[x].second > p.second) != (a[y].second > p.second) &&
                    p.first < (a[y].first - a[x].first) * (p.second - a[x].second) / (a[y].second - a[x].second) + a[x].first) d = !d
                y = x
            }
            return d
        }
        val box = aree.map { a -> doubleArrayOf(a.minOf { it.first }, a.maxOf { it.first }, a.minOf { it.second }, a.maxOf { it.second }) }
        fun aree(p: Pair<Double, Double>) = aree.indices.filter { n -> val b = box[n]; p.first in b[0]..b[1] && p.second in b[2]..b[3] && dentro(p, aree[n]) }
        val escono = List(aree.size) { mutableListOf<Int>() }; val entrano = List(aree.size) { mutableListOf<Int>() }
        val inizioIn = linee.map { if (it.isEmpty()) emptyList() else aree(it.first()) }; val fineIn = linee.map { if (it.isEmpty()) emptyList() else aree(it.last()) }
        linee.indices.forEach { m -> inizioIn[m].forEach { escono[it] += m }; fineIn[m].forEach { entrano[it] += m } }
        // a valle: dai punti dopo l'ingresso, le linee che lì iniziano; dalla fine, anche quelle in cui si sfocia a metà
        // e quelle che escono dall'area d'acqua in cui si finisce. Il punto d'ingresso è escluso: lì partono rami fratelli.
        val valle = hashMapOf(i to 0); val areeValle = mutableSetOf<Int>()
        val cv = ArrayDeque(listOf(i))
        while (cv.isNotEmpty()) { val j = cv.removeLast()
            fun su(m: Int, s: Int) { if (m != j && (valle[m] ?: Int.MAX_VALUE) > s) { valle[m] = s; cv += m } }
            for (r in valle.getValue(j) + 1..fine(j)) for ((m, s) in punti.getValue(linee[j][r])) if (s == 0 || (r == fine(j) && s < fine(m))) su(m, s)
            for (a in fineIn[j]) { areeValle += a; escono[a].forEach { su(it, 0) } }
        }
        // a monte: simmetrico (linee che finiscono qui; dall'inizio, quella da cui ci si stacca a metà e chi entra nell'area)
        val monte = hashMapOf(i to fine(i)); val areeMonte = mutableSetOf<Int>()
        val cm = ArrayDeque(listOf(i))
        while (cm.isNotEmpty()) { val j = cm.removeLast()
            fun su(m: Int, s: Int) { if (m != j && (monte[m] ?: -1) < s) { monte[m] = s; cm += m } }
            for (r in 0 until monte.getValue(j)) for ((m, s) in punti.getValue(linee[j][r])) if (s == fine(m) || (r == 0 && s > 0)) su(m, s)
            for (a in inizioIn[j]) { areeMonte += a; entrano[a].forEach { su(it, fine(it)) } }
        }
        return Flusso(monte - i, valle - i, areeMonte, areeValle)
    }

    /** Chiuse: un solo punto. */
    private fun chiuse(elementi: List<JsonElement>) =
        elementi.mapNotNull { el ->
            val o = el.jsonObject
            if (o["type"]?.jsonPrimitive?.contentOrNull != "node") return@mapNotNull null
            val t = o["tags"]?.jsonObject?.mapValues { it.value.jsonPrimitive.contentOrNull.orEmpty() }.orEmpty()
            val lat = o["lat"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            val lon = o["lon"]?.jsonPrimitive?.doubleOrNull ?: return@mapNotNull null
            CorsoAcqua(t["name"], t["waterway"].orEmpty(), listOf(lat to lon))
        }

    /** Confine comunale (Nominatim, relazione 45549), disegnato tratteggiato come nella PWA. */
    suspend fun confineRaw(): String = withContext(Dispatchers.IO) {
        getText("https://nominatim.openstreetmap.org/lookup?osm_type=R&osm_ids=45549&format=json&polygon_geojson=1")
    }

    fun parseConfine(s: String): List<List<Pair<Double, Double>>> {
        val geo = json.parseToJsonElement(s).jsonArray.firstOrNull()?.jsonObject?.get("geojson") ?: throw IOException("Confine non trovato")
        val forme = mutableListOf<List<Pair<Double, Double>>>()
        collectGeometry(geo, forme, mutableListOf())
        return forme
    }

    // ── Radar DPC (VMI): stessa sorgente e palette della PWA ─────────────────

    /** Istante (ms UTC) dell'ultima mappa radar disponibile. */
    suspend fun radarLast(): Long = withContext(Dispatchers.IO) {
        val o = json.parseToJsonElement(getText("https://radar-api.protezionecivile.it/findLastProductByType?type=VMI")).jsonObject
        o["lastProducts"]?.jsonArray?.firstOrNull()?.jsonObject?.get("time")?.jsonPrimitive?.contentOrNull?.toLongOrNull()
            ?: throw IOException("Nessun prodotto radar")
    }

    suspend fun radarTile(time: Long, z: Int, x: Int, y: Int): ByteArray? = withContext(Dispatchers.IO) {
        val d = java.time.Instant.ofEpochMilli(time).atZone(ZoneOffset.UTC)
        val path = "%04d/%02d/%02d/%02d%02d".format(d.year, d.monthValue, d.dayOfMonth, d.hour, d.minute)
        runCatching {
            client.newCall(Request.Builder().url("https://s3-prod-dpc-radar-webp-cache.s3.eu-south-1.amazonaws.com/VMI/$path/$z/$x/$y/vmi.webp").build())
                .execute().use { r -> if (r.isSuccessful) r.body!!.bytes() else null }
        }.getOrNull()
    }

    /** "2026-10-17T16:45:20.786683" → ora locale. */
    fun parseIso(s: String?): LocalDateTime? = runCatching { LocalDateTime.parse(s) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(s).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime() }.getOrNull()
}
