package io.github.andreadp271.castelsafe.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SchedaRegioneTest {
    // stessa struttura di una scheda reale, con dati inventati
    private val testo = """
MODULO ACCREDITAMENTO SQUADRA IDENTIFICATIVO
SQUADRA 111111
Associazione: Associazione Esempio -
Nucleo Volontario di P.C. - Sezione di Prova (TV)
Caposquadra
Mario Rossi
Attivazione a cura di Regione del Veneto (id attivazione 1)
Recapito caposquadra
3331112222
N COGNOME E NOME CODICE FISCALE TELEFONO PERIODO DI IMPIEGO ART. 39
DAL AL
1 Bianchi Luca BNCLCU80A01C111X 3331110000 10/12/2026 10/12/2026 SI
2 Rossi Mario RSSMRA70A01C111Y 3331112222 10/12/2026 10/12/2026 SI
TIPO TARGA SPECIFICHE MEZZO E DOTAZIONI PARTICOLARI PERIODO IMPIEGO
DAL AL
automezzo AA111BB Autocarro 10/12/20
26
10/12/20
26
Furgone Ford Tourneo
GG196RB 10/12/20
26
Divise
complete, Calzature
Dispositivi di protezione Individuali 10/12/20
26
""".trimIndent()

    @Test fun leggeLaScheda() {
        val s = SchedaRegione.parse(testo)!!
        assertEquals("Associazione Esempio - Nucleo Volontario di P.C. - Sezione di Prova (TV)", s.provenienza)
        assertEquals("Rossi Mario", s.capo)  // scritto come in tabella, così non diventa un duplicato
        assertEquals("3331112222", s.telefono)
        assertEquals(listOf("Bianchi Luca", "Rossi Mario"), s.membri)
        assertEquals(listOf("automezzo AA111BB Autocarro", "Furgone Ford Tourneo GG196RB"), s.mezzi)
        assertEquals(listOf("Divise complete, Calzature", "Dispositivi di protezione Individuali"), s.attrezzi)
    }

    @Test fun nonEUnaScheda() = assertNull(SchedaRegione.parse("Fattura n. 12 del 3 maggio"))
}
