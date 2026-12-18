package io.github.andreadp271.castelsafe.data

/** Dati di una squadra ricavati dal «Modulo accreditamento squadra» della Regione. */
data class SchedaSquadra(
    val id: String, val provenienza: String, val capo: String, val telefono: String,
    val membri: List<String>, val mezzi: List<String>, val attrezzi: List<String>,
    /** Giorni di impiego (AAAA-MM-GG, il modulo non ha le ore: le imposta il COC); vuoti se non si leggono. */
    val impiegoDal: String = "", val impiegoAl: String = "",
) {
    /** Nome proposto per la squadra: l'associazione senza il resto, oppure «Squadra <numero>». */
    val nome get() = provenienza.split(" - ")[0].ifEmpty { "Squadra $id" }
}

/**
 * Stessa lettura di leggiScheda() della pagina web (squadre/static/index.html): le righe arrivano con « | »
 * tra una colonna e l'altra. Codici fiscali e telefoni dei singoli volontari restano nel PDF.
 * Ritorna null se le righe non sono di una scheda.
 */
object SchedaRegione {
    // riga della tabella persone: numero, nome, codice fiscale, telefono (può mancare), data. Il codice fiscale è
    // riconosciuto dalla sua forma, così la riga si legge anche se nel PDF due colonne arrivano attaccate. Nelle
    // celle strette l'ultima lettera del codice fiscale e l'anno della data vanno a capo: bastano le prime 15 lettere
    // e «gg/mm/».
    private const val CF = "[A-Z]{6}[0-9LMNPQRSTUV]{2}[A-EHLMPR-T][0-9LMNPQRSTUV]{2}[A-Z][0-9LMNPQRSTUV]{3}[A-Z]?"
    private val rigaPersona = Regex("""^\d{1,3} ?(.+?) ?$CF ?([+\d][\d .\-/]*?)? ?\d{2}/\d{2}/""")
    // resto di un nome lungo andato a capo (una lettera sola è invece la fine del codice fiscale)
    private val restoNome = Regex("""^\p{L}[\p{L}' .\-]+$""")
    private val targa = Regex("""\b[A-Z]{2}\d{3}[A-Z]{2}\b""")

    fun leggi(righe: List<String>): SchedaSquadra? {
        val r = righe.map { it.replace(Regex("[ \t]+"), " ").trim() }.filter { it.isNotEmpty() }
        fun piatta(l: String) = l.replace(" | ", " ")
        fun nudo(l: String) = l.replace(Regex("""[\s|]"""), "") // nel PDF le intestazioni a volte hanno le lettere distanziate
        val iTab = r.indexOfFirst { Regex("^NCOGNOME", RegexOption.IGNORE_CASE).containsMatchIn(nudo(it)) }
        val iM = r.indexOfFirst { Regex("^TIPOTARGA", RegexOption.IGNORE_CASE).containsMatchIn(nudo(it)) }
        val persone = mutableListOf<Pair<String, String>>()
        var dopo = -1 // indice della riga in cui è finita l'ultima persona letta
        r.forEachIndexed { i, l ->
            val m = rigaPersona.find(piatta(l))
            if (m != null) { persone.add(m.groupValues[1].trim() to m.groupValues[2].replace(Regex("""[^\d+]"""), "")); dopo = i }
            else if (persone.isNotEmpty() && dopo == i - 1 && (iM < 0 || i < iM)) {
                val resto = l.split(" | ")[0].trim()
                if (restoNome.matches(resto)) { persone[persone.lastIndex] = persone.last().let { (n, t) -> "$n $resto" to t }; dopo = i }
            }
        }
        val testa = r.subList(0, if (iTab < 0) r.size else iTab)
        // intestazione su due colonne: a sinistra associazione e ente, a destra caposquadra e recapito
        val sx = testa.joinToString(" ") { it.split(" | ")[0] }
        val dx = testa.joinToString(" ") { it.split(" | ").drop(1).joinToString(" ") }
        val capoRaw = Regex("Caposquadra (.+?) Recapito", RegexOption.IGNORE_CASE).find(dx)?.groupValues?.get(1).orEmpty()
        if (persone.isEmpty() && capoRaw.isEmpty()) return null
        val provenienza = Regex("""Associazione:\s*(.+?) Attivazione""", RegexOption.IGNORE_CASE).find(sx)?.groupValues?.get(1).orEmpty()
            .replace(Regex("""\s+"""), " ").take(80)
        val id = Regex("""SQUADRA (\d+)""").find(testa.joinToString(" "))?.groupValues?.get(1).orEmpty()
        // nel modulo il caposquadra è «Nome Cognome», in tabella «Cognome Nome»: vale la scrittura della tabella
        fun chiave(s: String) = s.lowercase().split(" ").filter { it.isNotEmpty() }.sorted().joinToString(" ")
        val pc = persone.firstOrNull { chiave(it.first) == chiave(capoRaw) }
        val telefono = pc?.second?.takeIf { it.isNotEmpty() }
            ?: Regex("""Recapito caposquadra\s+([+\d ]{6,})""", RegexOption.IGNORE_CASE).find(dx)?.groupValues?.get(1).orEmpty().replace(Regex("""\s"""), "")

        // tabella mezzi: una riga comincia dove compaiono le date; le righe dopo, senza date, ne sono la continuazione
        val mezzi = mutableListOf<String>(); val attrezzi = mutableListOf<String>()
        val voci = mutableListOf<String>()
        if (iM >= 0) for (l in r.drop(iM + 1)) {
            val p = piatta(l).replace(Regex("""\d{1,2}/\d{1,2}/\d{2,4}"""), "").replace(Regex("""\b(DAL|AL|PERIODO|IMPIEGO)\b"""), "")
                .replace(Regex("""(^| )\d{2}(?= |$)"""), "").replace(Regex("""\s+"""), " ").trim()
            if (Regex("""\d{1,2}/\d{1,2}/\d{2}""").containsMatchIn(l)) voci.add(p) else if (p.isNotEmpty() && voci.isNotEmpty()) voci[voci.lastIndex] += " $p"
        }
        for (v in voci.filter { it.isNotEmpty() }) {
            val t = targa.find(v)?.value
            if (t != null) mezzi.add((v.replaceFirst(t, " ") + " " + t).replace(Regex("""\s+"""), " ").trim()) else attrezzi.add(v)
        }
        // giorni di impiego: le date «gg/mm/aaaa» delle righe delle persone (come leggiScheda() del web)
        val giorni = r.filter { rigaPersona.containsMatchIn(piatta(it)) }.flatMap { Regex("""\b\d{2}/\d{2}/\d{4}\b""").findAll(piatta(it)).map { m -> m.value } }
            .map { it.split("/").reversed().joinToString("-") }.sorted()
        return SchedaSquadra(id, provenienza, pc?.first ?: capoRaw, telefono, persone.map { it.first }, mezzi, attrezzi, giorni.firstOrNull().orEmpty(), giorni.lastOrNull().orEmpty())
    }
}
