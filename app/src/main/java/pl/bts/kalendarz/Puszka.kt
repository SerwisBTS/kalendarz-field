package pl.bts.kalendarz

/**
 * Konfigurator radiowy Proxima ("puszka") – modem radiowy SX127x za mikrokontrolerem,
 * widoczny jako USB HID (VID 0x04D8, PID 0x55AB, producent "Proxima s. j.").
 *
 * Protokół przeniesiony 1:1 z ObslugaPuszki.dll (program "Uniwersalny Konfigurator Radiowy" v1.0.0.32):
 *  raport 64 B: [komenda, długość, dane...]; odpowiedź zaczyna się tą samą komendą, gdy się udało.
 */
enum class Wynik { OK, NIEPOWODZENIE, BRAK_PUSZKI }

/** Warstwa transportowa – na telefonie USB HID, w testach atrapa. */
interface Transport {
    /** Wysyła raport (bez bajtu Report ID) i zwraca odpowiedź albo null przy braku odpowiedzi. */
    fun transfer(raport: ByteArray, timeoutMs: Int): ByteArray?
}

object Komenda {
    const val USTAW_REJESTRY_RADIA = 1
    const val WYSLIJ_PAKIET_NACK = 2
    const val WYSLIJ_PAKIET_ACK = 3
    const val RESETUJ_RADIO = 4
    const val ZMIEN_USTAWIENIA_PUSZKI = 5
    const val ODBIERZ_HCS = 6
}

object RejestryPuszki {
    const val TIMEOUT_LSB = 0
    const val TIMEOUT_MSB = 1
    const val SZYFRUJ_TRANSMISJE = 2
    const val SZYFR_0 = 3
    const val SZYFR_1 = 4
    const val SZYFR_2 = 5
    const val SZYFR_3 = 6
    const val WYBOR_RADIA = 7

    const val RADIO_868 = 1
    const val RADIO_433 = 2
    const val SZYFR_WYLACZONY = 1
    const val SZYFR_WLACZONY = 2
}

/** Pary (adres rejestru SX127x, wartość) – zrzucone z oryginalnych bibliotek. */
object TabeleRadia {
    const val REG_PACONFIG = 0x09

    /** UstawieniaHCS.RejestryRadiaWysylanieJakoPakiet – nadawanie ramki budzącej (OOK, HCS). */
    val HCS_NADAWANIE: List<Pair<Int, Int>> = listOf(
        0x01 to 0x21, 0x02 to 0x32, 0x03 to 0x00, 0x04 to 0x00, 0x05 to 0x52, 0x06 to 0x6C,
        0x07 to 0x7A, 0x08 to 0xE1, 0x25 to 0x00, 0x26 to 0x02, 0x27 to 0x91, 0x28 to 0xAA,
        0x29 to 0x00, 0x30 to 0x00, 0x31 to 0x40, 0x32 to 0x1E, 0x09 to 0xFF, 0x4D to 0x87
    )

    /** Urzadzenie.konfiguracjaRadiaSerwisowa (Kalendarz) – dwukierunkowa łączność serwisowa (FSK). */
    val SERWISOWA_KALENDARZ: List<Pair<Int, Int>> = listOf(
        0x01 to 0x01, 0x02 to 0x02, 0x03 to 0x80, 0x04 to 0x03, 0x05 to 0x33, 0x06 to 0x6C,
        0x07 to 0x40, 0x08 to 0x00, 0x09 to 0xFF, 0x0A to 0x19, 0x0B to 0x0B, 0x0C to 0x20,
        0x0D to 0x00, 0x0E to 0x02, 0x0F to 0x0A, 0x10 to 0x6C, 0x12 to 0x00, 0x13 to 0x0B,
        0x14 to 0x28, 0x15 to 0x0C, 0x16 to 0x00, 0x1A to 0x00, 0x1F to 0x40, 0x20 to 0x00,
        0x21 to 0x00, 0x23 to 0x00, 0x24 to 0x05, 0x25 to 0x00, 0x26 to 0x03, 0x27 to 0x93,
        0x28 to 0x33, 0x29 to 0x81, 0x2A to 0x7E, 0x2B to 0x96, 0x2C to 0x00, 0x2D to 0x00,
        0x2E to 0x00, 0x2F to 0x00, 0x30 to 0xD0, 0x31 to 0x40, 0x32 to 0x42, 0x33 to 0x00,
        0x34 to 0x00, 0x35 to 0x8F, 0x36 to 0x00, 0x37 to 0x00, 0x38 to 0x00, 0x39 to 0xF5,
        0x3A to 0x20, 0x3B to 0x02, 0x3D to 0x02, 0x40 to 0x00, 0x41 to 0x00, 0x4D to 0x87
    )
}

class Puszka(private val t: Transport) {

    /** Zapas na czas USB ponad timeout ustawiony w puszce. */
    var timeoutPuszkiMs: Int = 200

    private fun usbTimeout(): Int = timeoutPuszkiMs + 800

    private fun pary(lista: List<Pair<Int, Int>>): ByteArray {
        val b = ByteArray(lista.size * 2)
        for (i in lista.indices) {
            b[2 * i] = lista[i].first.toByte()
            b[2 * i + 1] = lista[i].second.toByte()
        }
        return b
    }

    private fun prosta(raport: ByteArray): Wynik {
        val r = t.transfer(raport, usbTimeout()) ?: return Wynik.BRAK_PUSZKI
        if (r.isEmpty()) return Wynik.BRAK_PUSZKI
        return if (r[0] == raport[0]) Wynik.OK else Wynik.NIEPOWODZENIE
    }

    /** Komenda 1 – zapis rejestrów radia, porcjami po 30 par (jak w oryginale). */
    fun ustawRejestryRadia(lista: List<Pair<Int, Int>>): Wynik {
        var i = 0
        while (i < lista.size) {
            val porcja = lista.subList(i, minOf(i + 30, lista.size))
            val dane = pary(porcja)
            val raport = ByteArray(64)
            raport[0] = Komenda.USTAW_REJESTRY_RADIA.toByte()
            raport[1] = dane.size.toByte()
            System.arraycopy(dane, 0, raport, 2, dane.size)
            val w = prosta(raport)
            if (w != Wynik.OK) return w
            i += 30
        }
        return Wynik.OK
    }

    /** Komenda 5 – ustawienia samej puszki. */
    fun zmienUstawieniaPuszki(lista: List<Pair<Int, Int>>): Wynik {
        val dane = pary(lista)
        val raport = ByteArray(dane.size + 2)
        raport[0] = Komenda.ZMIEN_USTAWIENIA_PUSZKI.toByte()
        raport[1] = dane.size.toByte()
        System.arraycopy(dane, 0, raport, 2, dane.size)
        return prosta(raport)
    }

    /** Komenda 2 – wyślij pakiet bez czekania na odpowiedź urządzenia. */
    fun wyslijPakietNack(pakiet: ByteArray): Wynik {
        val raport = ByteArray(pakiet.size + 2)
        raport[0] = Komenda.WYSLIJ_PAKIET_NACK.toByte()
        raport[1] = pakiet.size.toByte()
        System.arraycopy(pakiet, 0, raport, 2, pakiet.size)
        return prosta(raport)
    }

    /** Komenda 3 – wyślij pakiet i odbierz odpowiedź urządzenia (dane od bajtu 2 raportu). */
    fun wyslijPakietAck(pakiet: ByteArray): Pair<Wynik, ByteArray?> {
        val raport = ByteArray(pakiet.size + 2)
        raport[0] = Komenda.WYSLIJ_PAKIET_ACK.toByte()
        raport[1] = pakiet.size.toByte()
        System.arraycopy(pakiet, 0, raport, 2, pakiet.size)
        val r = t.transfer(raport, usbTimeout()) ?: return Pair(Wynik.BRAK_PUSZKI, null)
        if (r.size < 2) return Pair(Wynik.BRAK_PUSZKI, null)
        val odp = r.copyOfRange(2, r.size)
        return Pair(if (r[0] == raport[0]) Wynik.OK else Wynik.NIEPOWODZENIE, odp)
    }

    /** Komenda 4. */
    fun resetujRadio(): Wynik = prosta(byteArrayOf(Komenda.RESETUJ_RADIO.toByte()))

    // --- UstawieniaPuszki ---

    fun zmienTimeOut(ms: Int): Wynik {
        val w = zmienUstawieniaPuszki(listOf(
            RejestryPuszki.TIMEOUT_LSB to (ms and 0xFF),
            RejestryPuszki.TIMEOUT_MSB to ((ms shr 8) and 0xFF)
        ))
        if (w == Wynik.OK) timeoutPuszkiMs = ms
        return w
    }

    fun wlaczSzyfrowanie(seed: ByteArray): Wynik = zmienUstawieniaPuszki(listOf(
        RejestryPuszki.SZYFR_0 to (seed[0].toInt() and 0xFF),
        RejestryPuszki.SZYFR_1 to (seed[1].toInt() and 0xFF),
        RejestryPuszki.SZYFR_2 to (seed[2].toInt() and 0xFF),
        RejestryPuszki.SZYFR_3 to (seed[3].toInt() and 0xFF),
        RejestryPuszki.SZYFRUJ_TRANSMISJE to RejestryPuszki.SZYFR_WLACZONY
    ))

    fun wylaczSzyfrowanie(): Wynik =
        zmienUstawieniaPuszki(listOf(RejestryPuszki.SZYFRUJ_TRANSMISJE to RejestryPuszki.SZYFR_WYLACZONY))

    fun zmienRadio(radio: Int): Wynik = zmienUstawieniaPuszki(listOf(RejestryPuszki.WYBOR_RADIA to radio))

    // --- UstawieniaRadia ---

    fun ustawMocNadawania(moc: Int): Wynik =
        ustawRejestryRadia(listOf(TabeleRadia.REG_PACONFIG to ((moc + 240) and 0xFF)))

    companion object {
        /** UstawieniaHCS.GenerujRamkeHCS_8B_danych – ramka budząca (8 B danych -> 30 B). */
        fun ramkaHcs(dane: ByteArray): ByteArray {
            val out = ByteArray(3 * dane.size + 1 + 5)
            for (i in dane.indices) {
                val b = dane[i].toInt().inv() and 0xFF
                fun bit(n: Int) = (b shr n) and 1
                out[3 * i] = (146 + (bit(0) shl 6) + (bit(1) shl 3) + (bit(2) shl 0)).toByte()
                out[3 * i + 1] = (73 + (bit(3) shl 5) + (bit(4) shl 2)).toByte()
                out[3 * i + 2] = (36 + (bit(5) shl 7) + (bit(6) shl 4) + (bit(7) shl 1)).toByte()
            }
            out[24] = 208.toByte()
            for (k in 25..29) out[k] = 0
            return out
        }
    }
}
