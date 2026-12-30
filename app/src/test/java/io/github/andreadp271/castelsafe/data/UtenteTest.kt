package io.github.andreadp271.castelsafe.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UtenteTest {
    @Test fun salvataEriletto() {
        val u = Utente("tok", "anna@example.org", "Anna \"Nina\" Rossi", setOf("coc"))
        assertEquals(u, Utente.da(u.json()))
        assertTrue(u.coc)
        assertFalse(u.chiusure || u.messaggi || u.segnala || u.segnalazioni)
        assertTrue(u.copy(funzioni = setOf("chiusure", "messaggi")).run { chiusure && messaggi && !coc })
        assertFalse(u.copy(funzioni = emptySet()).coc)
    }

    @Test fun datiMancantiOrotti() {
        assertNull(Utente.da(null as String?))
        assertNull(Utente.da("{}"))
        assertNull(Utente.da("rotto"))
    }
}
