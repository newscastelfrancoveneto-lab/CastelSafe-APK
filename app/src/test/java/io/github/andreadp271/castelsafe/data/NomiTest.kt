package io.github.andreadp271.castelsafe.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NomiTest {
    private fun way(name: String, highway: String, vararg p: Pair<Double, Double>) =
        """{"type":"way","tags":{"name":"$name","highway":"$highway"},"geometry":[${p.joinToString(",") { """{"lat":${it.first},"lon":${it.second}}""" }}]}"""

    @Test fun etichetteDelleVie() {
        // via dritta di ~1,6 km verso est: 7 etichette (una ogni ~220 m), quella di mezzo al centro, tratti di ±150 m
        val lunga = way("Via Lunga", "residential", 45.67 to 11.90, 45.67 to 11.92)
        // stessa via spezzata in un pezzo vicino: niente doppione entro 150 m
        val pezzo = way("Via Lunga", "residential", 45.6701 to 11.909, 45.6701 to 11.911)
        val proposta = way("Via Futura", "proposed", 45.66 to 11.90, 45.66 to 11.92)
        val corta = way("Vicolo", "service", 45.65 to 11.90, 45.65 to 11.9001) // ~8 m
        val paese = """{"type":"node","lat":45.68,"lon":11.93,"tags":{"name":"Treville","place":"village"}}"""
        val r = Api.parseNomi("""{"elements":[$lunga,$pezzo,$proposta,$corta,$paese]}""")
        assertEquals(listOf("Treville") + List(7) { "Via Lunga" }, r.map { it.nome })
        val via = r[4]
        assertEquals(11.91, via.lon, 1e-6)
        val m = 111320 * kotlin.math.cos(Math.toRadians(45.67))
        assertEquals(300.0, (via.tratto.last().second - via.tratto.first().second) * m, 1.0)
        assertTrue(r[0].tratto.isEmpty() && r[0].zoom == 12)
    }

    @Test fun piazzaAlCentro() {
        // due tratti della stessa piazza: un solo nome, al centro del riquadro, senza tratto
        val a = way("Piazza Giorgione", "tertiary", 45.670 to 11.920, 45.670 to 11.930)
        val b = way("Piazza Giorgione", "service", 45.672 to 11.925, 45.671 to 11.926)
        val r = Api.parseNomi("""{"elements":[$a,$b]}""")
        assertEquals(1, r.size)
        assertTrue(r[0].piazza && r[0].tratto.isEmpty() && r[0].zoom == 16)
        assertEquals(45.671, r[0].lat, 1e-9); assertEquals(11.925, r[0].lon, 1e-9)
    }

    @Test fun sottoIlPonte() {
        // corso d'acqua est-ovest tagliato a metà da un ponte nord-sud: 3 pezzi, quello in mezzo lungo 14 m
        val pezzi = Api.spezzaSottoPonti(listOf(45.67 to 11.90, 45.67 to 11.91), listOf(listOf(45.669 to 11.905, 45.671 to 11.905)))
        assertEquals(listOf(false, true, false), pezzi.map { it.second })
        val m = 111320 * kotlin.math.cos(Math.toRadians(45.67))
        assertEquals(14.0, (pezzi[1].first.last().second - pezzi[1].first.first().second) * m, 0.5)
        // nessun ponte: un pezzo solo
        assertEquals(1, Api.spezzaSottoPonti(listOf(45.67 to 11.90, 45.67 to 11.91), emptyList()).size)
    }

    @Test fun bacinoAMonte() {
        fun via(id: Int, nome: String, vararg p: Pair<Double, Double>) =
            """{"type":"way","id":$id,"tags":{"name":"$nome","waterway":"stream"},"geometry":[${p.joinToString(",") { """{"lat":${it.first},"lon":${it.second}}""" }}]}"""
        val comune = """{"elements":[${via(1, "fresco", 45.70 to 11.9, 45.67 to 11.9)}]}"""
        val bacino = """{"elements":[${via(1, "vecchio", 45.70 to 11.9, 45.67 to 11.9)},${via(2, "monte", 45.80 to 11.9, 45.70 to 11.9)}]}"""
        val r = Api.parseCorsiAcqua(comune, bacino)
        assertEquals(listOf("fresco", "monte"), r.map { it.nome }) // niente doppioni, vince il comune
        assertEquals(setOf(1), Api.flussoAcqua(r.map { it.linea }, 0).monte.keys)
        // file vero incluso nell'app: dal tratto più a sud del Muson si risale fino alle colline
        val vero = Api.parseCorsiAcqua(java.io.File("src/main/assets/seed/corsi_acqua_v5.txt").readText())
        val linee = vero.map { if (it.tipo == Api.ACQUA || it.linea.size < 2) emptyList() else it.linea }
        val muson = vero.indexOfFirst { it.nome == "Muson dei Sassi" }
        val monte = Api.flussoAcqua(linee, muson, vero.filter { it.tipo == Api.ACQUA }.map { it.linea }).monte.keys.map { vero[it].nome }
        assertTrue("torrente Muson di Monfumo" in monte && "Torrente Avenale" in monte)
    }

    @Test fun monteEValle() {
        // A -> B; T entra dove finisce A; S si stacca dove inizia B (fratello di B); D esce a metà di A;
        // M sfocia a metà di B (punto 1); E si stacca da metà di B (punto 2)
        val a = listOf(0.0 to 0.0, 0.0 to 0.5, 0.0 to 1.0); val b = listOf(0.0 to 1.0, 0.0 to 1.5, 0.0 to 2.0, 0.0 to 3.0)
        val t = listOf(1.0 to 1.0, 0.0 to 1.0); val s = listOf(0.0 to 1.0, -1.0 to 1.0); val d = listOf(0.0 to 0.5, -1.0 to 0.5)
        val m = listOf(1.0 to 1.5, 0.0 to 1.5); val e = listOf(0.0 to 2.0, -1.0 to 2.0)
        val l = listOf(a, b, t, s, d, m, e)
        assertEquals(Api.Flusso(emptyMap<Int, Int>(), mapOf(1 to 0, 3 to 0, 4 to 0, 6 to 0)), Api.flussoAcqua(l, 0))
        assertEquals(Api.Flusso(mapOf(0 to 2, 2 to 1, 5 to 1), mapOf(6 to 0)), Api.flussoAcqua(l, 1))
        assertEquals(Api.Flusso(emptyMap<Int, Int>(), mapOf(1 to 1, 6 to 0)), Api.flussoAcqua(l, 5))
        assertEquals(Api.Flusso(mapOf(1 to 2, 0 to 2, 2 to 1, 5 to 1), emptyMap<Int, Int>()), Api.flussoAcqua(l, 6))
    }

    @Test fun laghetto() {
        // I finisce dentro il lago, O esce dal bordo (nodo in comune), X passa fuori, P prosegue O
        val lago = listOf(0.0 to 10.0, 0.0 to 11.0, 1.0 to 11.0, 1.0 to 10.0, 0.0 to 10.0)
        val l = listOf(listOf(0.5 to 9.0, 0.5 to 10.5), listOf(1.0 to 11.0, 1.0 to 12.0), listOf(2.0 to 9.0, 2.0 to 12.0), listOf(1.0 to 12.0, 1.0 to 13.0))
        val v = Api.flussoAcqua(l, 0, listOf(lago))
        assertEquals(setOf(1, 3), v.valle.keys); assertEquals(setOf(0), v.areeValle)
        val m = Api.flussoAcqua(l, 3, listOf(lago))
        assertEquals(setOf(0, 1), m.monte.keys); assertEquals(setOf(0), m.areeMonte)
        assertTrue(Api.flussoAcqua(l, 0).valle.isEmpty()) // senza aree resta come prima
    }
}
