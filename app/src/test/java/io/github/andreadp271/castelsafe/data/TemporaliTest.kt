package io.github.andreadp271.castelsafe.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TemporaliTest {
    private fun cl(tag: String, title: String) = Classifier.classify(FeedItem(1, 0, title, "", tag))

    @Test fun temporaleSeguePerLivello() {
        assertEquals(Categoria.TEMPORALI to Level.ROSSO, cl("temporale-1", "🔴 Temporale in arrivo").let { it.categoria to it.livello })
        assertEquals(Categoria.TEMPORALI to Level.ARANCIONE, cl("temporale-2", "🟠 Temporale in arrivo").let { it.categoria to it.livello })
    }

    @Test fun informativoHaLivelloNessuno() {
        val c = cl("temporale-info-3", "🔴 Cella forte a 25 km")  // il bollino rosso non conta: è la voce a parte, senza livelli
        assertEquals(Categoria.TEMPORALI to Level.NESSUNO, c.categoria to c.livello)
    }
}
