package io.github.andreadp271.castelsafe.data

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import org.junit.Test
import org.junit.Assert.assertEquals

class ChiusuraTest {
    private fun c(da: String, a: String, giornaliera: Boolean) = Chiusura(
        "1", "t", "", emptyList(), LocalDateTime.of(LocalDate.of(2026, 12, 14), LocalTime.parse(da)), LocalDateTime.of(LocalDate.of(2026, 12, 20), LocalTime.parse(a)),
        "", "", emptyList(), emptyList(), giornaliera, LocalTime.parse(da), LocalTime.parse(a),
    )

    @Test fun fasciaGiornaliera() {
        val c = c("08:00", "10:00", true)
        assertEquals(Chiusura.Stato.IN_CORSO, c.stato(LocalDateTime.of(2026, 12, 16, 9, 0)))
        assertEquals(Chiusura.Stato.PROGRAMMATO, c.stato(LocalDateTime.of(2026, 12, 16, 12, 0))) // nel periodo ma fuori fascia
        assertEquals(Chiusura.Stato.PROGRAMMATO, c.stato(LocalDateTime.of(2026, 12, 13, 9, 0)))  // prima dell'inizio
        assertEquals(Chiusura.Stato.CONCLUSO, c.stato(LocalDateTime.of(2026, 12, 20, 10, 1)))    // dopo l'ultima fascia
    }

    @Test fun senzaFasciaRestaContinua() {
        assertEquals(Chiusura.Stato.IN_CORSO, c("08:00", "10:00", false).stato(LocalDateTime.of(2026, 12, 16, 12, 0)))
    }

    @Test fun fasciaNotturna() {
        val c = c("22:00", "06:00", true)
        assertEquals(Chiusura.Stato.IN_CORSO, c.stato(LocalDateTime.of(2026, 12, 16, 23, 30)))
        assertEquals(Chiusura.Stato.IN_CORSO, c.stato(LocalDateTime.of(2026, 12, 16, 5, 0)))
        assertEquals(Chiusura.Stato.PROGRAMMATO, c.stato(LocalDateTime.of(2026, 12, 16, 12, 0)))
    }
}
