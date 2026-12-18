package io.github.andreadp271.castelsafe.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SchedaRegioneTest {
    private val righe = listOf(
        "REGIONE DEL VENETO | MODULO ACCREDITAMENTO SQUADRA 154908",
        "Associazione: PROTEZIONE CIVILE MONTEBELLUNA - ODV | Caposquadra Mario Rossi",
        "Attivazione del 12/12/2026 | Recapito caposquadra 333 1234567",
        "N | C O G N O M E | NOME | CODICE FISCALE | TELEFONO | NATO IL",
        "1 | Rossi Mario | RSSMRA80A01H501U | 333-1234567 | 01/01/1980",
        "2 | Bianchi Luca | BNCLCU85B02H501X | 3479876543 | 02/02/1985",
        "TIPO | TARGA | DAL | AL",
        "Pickup 4x4 | AB123CD | 12/12/2026 | 14/12/2026",
        "con modulo",
        "Motopompa | 12/12/26 | 14/12/26",
    )

    @Test fun leggeLaScheda() {
        val s = SchedaRegione.leggi(righe)!!
        assertEquals("154908", s.id)
        assertEquals("PROTEZIONE CIVILE MONTEBELLUNA - ODV", s.provenienza)
        assertEquals("PROTEZIONE CIVILE MONTEBELLUNA", s.nome)
        assertEquals("Rossi Mario", s.capo) // scritto come in tabella
        assertEquals("333-1234567".replace("-", ""), s.telefono)
        assertEquals(listOf("Rossi Mario", "Bianchi Luca"), s.membri)
        assertEquals(listOf("Pickup 4x4 con modulo AB123CD"), s.mezzi)
        assertEquals(listOf("Motopompa"), s.attrezzi)
    }

    // impaginazione del modulo vero (dati inventati), con le varianti che un PDF può dare: colonne attaccate,
    // telefono mancante o scritto strano
    @Test fun leggeLeVariantiDellaTabella() {
        val s = SchedaRegione.leggi(listOf(
            "MODULO ACCREDITAMENTO SQUADRA | IDENTIFICATIVO",
            "SQUADRA 150001",
            "Associazione: Gruppo di Prova - | Caposquadra",
            "Nucleo di P.C. | Mario Rossi",
            "Attivazione a cura di Regione del Veneto (id attivazione | Recapito caposquadra",
            "58000) | 3331234567",
            "N | COGNOME E NOME | CODICE FISCALE | TELEFONO | PERIODO DI IMPIEGO | ART. 39",
            "DAL | AL",
            "1 | Bianchi Luca | BNCLCU85B02C111X | 3479876543 | 10/12/2026 10/12/2026 SI",
            "2 | Rossi Mario | RSSMRA80A01C111U 3331234567 | 10/12/2026 10/12/2026 SI",
            "3 | Verdi Anna | VRDNNA90C41C111Y | 33412813.8 | 10/12/2026 10/12/2026 SI",
            "4 | Neri Paolo | NREPLA70D05C111Z | 10/12/2026 10/12/2026 SI",
            "5 | De Gialli Rosa | DGLRSO75E45C111W3401112223 | 10/12/2026 10/12/2026 SI",
            "6Russo Gino | RSSGNI66H10C111V | 340 555 6667 | 10/12/2026 10/12/2026 SI",
            "TIPO | TARGA | SPECIFICHE MEZZO E DOTAZIONI PARTICOLARI | PERIODO IMPIEGO",
        ))!!
        assertEquals(listOf("Bianchi Luca", "Rossi Mario", "Verdi Anna", "Neri Paolo", "De Gialli Rosa", "Russo Gino"), s.membri)
        assertEquals("Rossi Mario", s.capo)
        assertEquals("3331234567", s.telefono)
        assertEquals("2026-12-10", s.impiegoDal) // il modulo ha solo i giorni, non le ore
        assertEquals("2026-12-10", s.impiegoAl)
    }

    // celle strette (dati inventati): l'anno della data, l'ultima lettera del codice fiscale e i nomi lunghi vanno a capo
    @Test fun leggeLeCelleAndateACapo() {
        val s = SchedaRegione.leggi(listOf(
            "MODULO ACCREDITAMENTO SQUADRA | IDENTIFICATIVO",
            "SQUADRA 150002",
            "Associazione: Gruppo di Prova - | Caposquadra",
            "Nucleo di P.C. | Mario Rossi",
            "Attivazione a cura di Regione del Veneto (id attivazione | Recapito caposquadra",
            "58000) | 3330000000",
            "N | COGNOME E NOME | CODICE FISCALE | TELEFONO | PERIODO DI | ART. 39",
            "IMPIEGO",
            "DAL | AL",
            "1 | Bianchi Luca | BNCLCU85B02C111X | 3479876543 | 15/12/202 | 15/12/202 | SI",
            "6 | 6",
            "2 | Verdi Anna | VRDNNA90C41C111 | 3341281388 | 15/12/202 | 15/12/202 | SI",
            "Y | 6 | 6",
            "3 | Lunghissimo Giovanni | LNGGNN07H19A703B | 3519900000 | 15/12/202 | 15/12/202 | SI",
            "alessandro | 6 | 6",
            "4 | Rossi Mario | RSSMRA80A01C111 | 3331234567 | 15/12/202 | 15/12/202 | SI",
            "U | 6 | 6",
            "TIPO | TARGA | SPECIFICHE MEZZO E DOTAZIONI PARTICOLARI | PERIODO IMPIEGO",
            "DAL | AL",
            "automezzo | ZA000AA | Autocarro | 15/12/20 | 15/12/20",
            "26 | 26",
        ))!!
        assertEquals(listOf("Bianchi Luca", "Verdi Anna", "Lunghissimo Giovanni alessandro", "Rossi Mario"), s.membri)
        assertEquals("Rossi Mario", s.capo)
        assertEquals("3331234567", s.telefono)
        assertEquals(listOf("automezzo Autocarro ZA000AA"), s.mezzi)
    }

    @Test fun nonUnaScheda() {
        assertNull(SchedaRegione.leggi(listOf("Verbale di riunione", "Presenti: tutti")))
    }
}
