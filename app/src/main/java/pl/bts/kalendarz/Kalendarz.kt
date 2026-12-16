package pl.bts.kalendarz

import java.nio.charset.Charset
import java.security.SecureRandom
import java.util.Calendar

/** Znaleziony kontroler KALENDARZ. */
class Kontroler(val id: ByteArray) {
    var nazwa: String = ""
    val idTekst: String get() = Hex.id(id)
    override fun toString(): String = idTekst + "   " + nazwa
}

class BladOperacji(msg: String) : Exception(msg)

/**
 * Operacje na kontrolerze KALENDARZ – odpowiednik FunkcjeUrzadzenia + Urzadzenie + sekwencji z MainWindow.
 * Każda metoda publiczna jest blokująca – wołać poza wątkiem UI.
 */
class Kalendarz(private val p: Puszka, private val log: (String) -> Unit) {

    companion object {
        val KLASA = byteArrayOf(2, 0)
        const val TIMEOUT_WYBUDZANIE = 150
        const val TIMEOUT_ODPOWIEDZ_SZUKANIE = 6
        const val TIMEOUT_ZAPIS = 200
        const val TIMEOUT_ODCZYT = 200
        val MOCE = intArrayOf(5, 10, 15)

        // komendy urządzenia (KomendaUrzadzenia)
        const val K_HEJO = 1
        const val K_PRZEDSTAW_SIE = 2
        const val K_ODEZWIJ_SIE = 3
        const val K_ZAPISZ = 4
        const val K_ODCZYTAJ = 5

        // adresy pamięci (RejestryKontroleraKalendarz)
        const val A_DOSTEP = 0
        const val A_NAZWA = 1
        const val A_CHECK_PIN = 21
        const val A_SEED = 23
        const val A_LICZBA_PILOTOW = 48
        const val A_SET_PIN = 49
        const val A_PLAN = 51
        const val A_DNI_UZYTKOWNIKA = 243
        const val A_DNI_USTAWOWO = 271
        const val A_KONF_ODBIORNIKA = 273
        const val A_DATA = 279
        const val A_GPS_WSP = 284
        const val A_TRYB_ASTRO = 288
        const val A_PILOTY = 289

        val CP1250: Charset = Charset.forName("windows-1250")

        fun pinBajty(pin: String): ByteArray {
            val c = IntArray(4) { "0123456789".indexOf(pin[it]) }
            return byteArrayOf(
                ((c[0] and 0xF) or ((c[1] shl 4) and 0xF0)).toByte(),
                ((c[2] and 0xF) or ((c[3] shl 4) and 0xF0)).toByte()
            )
        }

        fun poprawnyPin(pin: String): Boolean = pin.length == 4 && pin.all { it in '0'..'9' }

        /** Nazwa do zapisu: ASCII, 20 znaków, dopełniona spacjami (oryginał: Encoding.ASCII). */
        fun nazwaBajty(nazwa: String): ByteArray {
            val z = "ąćęłńóśźżĄĆĘŁŃÓŚŹŻ"
            val na = "acelnoszzACELNOSZZ"
            val sb = StringBuilder()
            for (ch in nazwa) {
                val k = z.indexOf(ch)
                val c = if (k >= 0) na[k] else ch
                sb.append(if (c in ' '..'~') c else '?')
            }
            val b = ByteArray(20) { 32 }
            val s = sb.toString().toByteArray(Charsets.US_ASCII)
            System.arraycopy(s, 0, b, 0, minOf(20, s.size))
            return b
        }
    }

    private val los = SecureRandom()

    private fun sprawdz(w: Wynik, co: String) {
        when (w) {
            Wynik.OK -> return
            Wynik.BRAK_PUSZKI -> throw BladOperacji("Brak odpowiedzi konfiguratora ($co). Sprawdź przewód OTG.")
            Wynik.NIEPOWODZENIE -> throw BladOperacji("Urządzenie nie odpowiedziało ($co). Za daleko, brak zasilania albo zły PIN.")
        }
    }

    private fun naglowek(id: ByteArray, komenda: Int, reszta: Int): ByteArray {
        val b = ByteArray(7 + reszta)
        b[0] = KLASA[0]; b[1] = KLASA[1]
        b[2] = id[0]; b[3] = id[1]; b[4] = id[2]; b[5] = id[3]
        b[6] = komenda.toByte()
        return b
    }

    // ---------------- FunkcjeUrzadzenia ----------------

    fun przedstawSie(id: ByteArray): Pair<Wynik, ByteArray?> {
        val (w, odp) = p.wyslijPakietAck(naglowek(id, K_PRZEDSTAW_SIE, 0))
        if (w != Wynik.OK || odp == null || odp.size < 6) return Pair(w, null)
        return Pair(w, odp.copyOfRange(2, 6))
    }

    fun odezwijSie(id: ByteArray): Wynik = p.wyslijPakietAck(naglowek(id, K_ODEZWIJ_SIE, 0)).first

    fun zapisz(id: ByteArray, adres: Int, dane: ByteArray): Wynik {
        var w = Wynik.NIEPOWODZENIE
        for (proba in 0 until 3) {
            val b = naglowek(id, K_ZAPISZ, 2 + dane.size)
            b[7] = (adres and 0xFF).toByte()
            b[8] = ((adres shr 8) and 0xFF).toByte()
            System.arraycopy(dane, 0, b, 9, dane.size)
            w = p.wyslijPakietAck(b).first
            if (w == Wynik.OK) return w
        }
        return w
    }

    fun odczytaj(id: ByteArray, adres: Int, n: Int): Pair<Wynik, ByteArray?> {
        var w = Wynik.NIEPOWODZENIE
        for (proba in 0 until 3) {
            val b = naglowek(id, K_ODCZYTAJ, 3)
            b[7] = (adres and 0xFF).toByte()
            b[8] = ((adres shr 8) and 0xFF).toByte()
            b[9] = n.toByte()
            val r = p.wyslijPakietAck(b)
            w = r.first
            val odp = r.second
            if (w == Wynik.OK && odp != null && odp.size >= 6 + n) return Pair(w, odp.copyOfRange(6, 6 + n))
            if (w == Wynik.BRAK_PUSZKI) return Pair(w, null)
        }
        return Pair(if (w == Wynik.OK) Wynik.NIEPOWODZENIE else w, null)
    }

    private fun odczytajLubBlad(id: ByteArray, adres: Int, n: Int, co: String): ByteArray {
        val (w, d) = odczytaj(id, adres, n)
        sprawdz(w, co)
        return d ?: throw BladOperacji("Pusta odpowiedź ($co)")
    }

    private fun zapiszLubBlad(id: ByteArray, adres: Int, dane: ByteArray, co: String) =
        sprawdz(zapisz(id, adres, dane), co)

    // ---------------- budzenie ----------------

    private fun wybudz(id: ByteArray?): Wynik {
        val d = byteArrayOf(1, -1, -1, -1, -1, KLASA[0], KLASA[1], 0)
        if (id != null) { d[1] = id[0]; d[2] = id[1]; d[3] = id[2]; d[4] = id[3] }
        val ramka = Puszka.ramkaHcs(d)
        for (i in 0 until 3) {
            val w = p.wyslijPakietNack(ramka)
            if (w != Wynik.OK) return w
        }
        return Wynik.OK
    }

    /** Wspólny wstęp każdej operacji (jak w MainWindow): radio 433, bez szyfru, budzenie, łącze serwisowe. */
    private fun przygotuj(k: Kontroler, timeout: Int) {
        sprawdz(p.zmienRadio(RejestryPuszki.RADIO_433), "wybór radia")
        sprawdz(p.wylaczSzyfrowanie(), "wyłączenie szyfrowania")
        sprawdz(p.ustawRejestryRadia(TabeleRadia.HCS_NADAWANIE), "konfiguracja nadawania")
        sprawdz(p.zmienTimeOut(TIMEOUT_WYBUDZANIE), "timeout")
        sprawdz(wybudz(k.id), "budzenie")
        sprawdz(p.ustawRejestryRadia(TabeleRadia.SERWISOWA_KALENDARZ), "konfiguracja serwisowa")
        sprawdz(p.zmienTimeOut(timeout), "timeout")
    }

    /** Losowe ziarno -> zapis do kontrolera (adres 23) -> szyfrowanie w puszce. */
    private fun szyfruj(k: Kontroler) {
        val seed = ByteArray(4)
        los.nextBytes(seed)
        sprawdz(zapisz(k.id, A_SEED, seed), "zapis ziarna szyfrowania")
        sprawdz(p.wlaczSzyfrowanie(seed), "włączenie szyfrowania")
    }

    private fun <T> sesja(k: Kontroler, timeout: Int, zSzyfrem: Boolean, blok: () -> T): T {
        przygotuj(k, timeout)
        try {
            if (zSzyfrem) szyfruj(k)
            return blok()
        } finally {
            p.wylaczSzyfrowanie()
        }
    }

    private fun sprawdzPin(k: Kontroler, pin: String) {
        if (!poprawnyPin(pin)) throw BladOperacji("PIN musi mieć 4 cyfry.")
        zapiszLubBlad(k.id, A_CHECK_PIN, pinBajty(pin), "sprawdzenie PIN")
        val d = odczytajLubBlad(k.id, A_DOSTEP, 1, "sprawdzenie PIN")
        if (d[0].toInt() == 0) throw BladOperacji("Niepoprawny PIN.")
    }

    // ---------------- wyszukiwanie (PoszukiwaczUrzadzen.Szukaj) ----------------

    @Volatile var stop = false

    fun szukaj(postep: (String) -> Unit, znaleziony: (Kontroler) -> Unit): List<Kontroler> {
        stop = false
        val wynik = LinkedHashMap<String, Kontroler>()
        val idTransmisji = ByteArray(3)
        los.nextBytes(idTransmisji)

        sprawdz(p.zmienRadio(RejestryPuszki.RADIO_433), "wybór radia")
        sprawdz(p.resetujRadio(), "reset radia")
        sprawdz(p.wylaczSzyfrowanie(), "wyłączenie szyfrowania")

        for (i in MOCE.indices) {
            var dalej = true
            var proby = 0
            var pusteNaMax = 0
            while (dalej) {
                proby++
                postep("Moc ${MOCE[i]}, przebieg $proby – znaleziono ${wynik.size}")
                sprawdz(p.ustawRejestryRadia(TabeleRadia.HCS_NADAWANIE), "konfiguracja nadawania")
                sprawdz(p.ustawMocNadawania(MOCE[i]), "moc")
                sprawdz(p.zmienTimeOut(TIMEOUT_WYBUDZANIE), "timeout")
                sprawdz(wybudz(null), "budzenie wszystkich")
                sprawdz(p.ustawRejestryRadia(TabeleRadia.SERWISOWA_KALENDARZ), "konfiguracja serwisowa")
                sprawdz(p.zmienTimeOut(TIMEOUT_ODPOWIEDZ_SZUKANIE), "timeout")

                var cos = false
                for (n in 0 until 256) {
                    if (stop) break
                    val id = byteArrayOf(idTransmisji[0], idTransmisji[1], idTransmisji[2], n.toByte())
                    val (w, odpId) = przedstawSie(id)
                    if (w == Wynik.BRAK_PUSZKI) sprawdz(w, "odpytywanie")
                    if (w == Wynik.OK && odpId != null) {
                        val pak = byteArrayOf(KLASA[0], KLASA[1], odpId[0], odpId[1], odpId[2], odpId[3])
                        p.wyslijPakietNack(pak) // potwierdzenie – urządzenie przestaje odpowiadać w tym przebiegu
                        val k = Kontroler(odpId)
                        if (!wynik.containsKey(k.idTekst)) {
                            wynik[k.idTekst] = k
                            log("Znaleziono kontroler ${k.idTekst}")
                            znaleziony(k)
                        }
                        cos = true
                    }
                }
                if (cos) pusteNaMax = 0
                else if (i + 1 != MOCE.size) dalej = false
                else { pusteNaMax++; if (pusteNaMax >= 2) dalej = false }
                if (proby >= 5) dalej = false
                if (stop) break
                Thread.sleep(200)
            }
            if (stop) break
        }
        Thread.sleep(300)
        // odczyt nazw
        for (k in wynik.values) {
            try {
                postep("Odczyt nazwy ${k.idTekst}")
                sprawdz(p.ustawRejestryRadia(TabeleRadia.HCS_NADAWANIE), "konfiguracja nadawania")
                sprawdz(p.ustawMocNadawania(MOCE[MOCE.size - 1]), "moc")
                sprawdz(p.zmienTimeOut(TIMEOUT_WYBUDZANIE), "timeout")
                sprawdz(wybudz(k.id), "budzenie")
                sprawdz(p.ustawRejestryRadia(TabeleRadia.SERWISOWA_KALENDARZ), "konfiguracja serwisowa")
                sprawdz(p.zmienTimeOut(TIMEOUT_ODCZYT), "timeout")
                val (w, d) = odczytaj(k.id, A_NAZWA, 20)
                k.nazwa = if (w == Wynik.OK && d != null) String(d, CP1250).trimEnd() else "(błąd odczytu nazwy)"
                znaleziony(k)
            } catch (e: BladOperacji) {
                k.nazwa = "(błąd odczytu nazwy)"
            }
            Thread.sleep(100)
        }
        return wynik.values.toList()
    }

    // ---------------- operacje na wybranym kontrolerze ----------------

    fun odezwijSie(k: Kontroler) = sesja(k, TIMEOUT_ODCZYT, false) {
        sprawdz(odezwijSie(k.id), "odezwij się")
    }

    fun odczytajNastawy(k: Kontroler, pin: String): Konfiguracja = sesja(k, TIMEOUT_ODCZYT, true) {
        sprawdzPin(k, pin)
        val c = Konfiguracja()
        val tryb = odczytajLubBlad(k.id, A_TRYB_ASTRO, 1, "tryb")
        c.trybAstro = tryb[0].toInt() == 1
        if (!c.trybAstro) {
            for (i in 0 until 8) {
                val d = odczytajLubBlad(k.id, A_PLAN + i * 24, 24, "plan godzinowy ${i + 1}/8")
                System.arraycopy(d, 0, c.planGodzinowy, i * 24, 24)
            }
        } else {
            for (i in 0 until 4) {
                val d = odczytajLubBlad(k.id, A_PLAN + i * 24, 24, "plan astro ${i + 1}/4")
                System.arraycopy(d, 0, c.planAstro, i * 24, 24)
            }
        }
        c.dniUstawowo = odczytajLubBlad(k.id, A_DNI_USTAWOWO, 2, "dni ustawowo wolne")
        c.dniUzytkownika = odczytajLubBlad(k.id, A_DNI_UZYTKOWNIKA, 28, "dni użytkownika")
        val ko = odczytajLubBlad(k.id, A_KONF_ODBIORNIKA, 6, "przekaźniki")
        for (i in 0 until 4) ko[i] = (ko[i] - 1).toByte()
        c.konfiguracjaOdbiornika = ko
        c.wspolrzedne = odczytajLubBlad(k.id, A_GPS_WSP, 4, "współrzędne")
        val n = odczytajLubBlad(k.id, A_NAZWA, 20, "nazwa")
        c.nazwa = String(n, CP1250).trimEnd()
        k.nazwa = c.nazwa
        c
    }

    fun zapiszNastawy(k: Kontroler, pin: String, c: Konfiguracja) = sesja(k, TIMEOUT_ODCZYT, true) {
        sprawdzPin(k, pin)
        if (!c.trybAstro) {
            for (i in 0 until 8)
                zapiszLubBlad(k.id, A_PLAN + 24 * i, c.planGodzinowy.copyOfRange(24 * i, 24 * i + 24), "plan godzinowy ${i + 1}/8")
            zapiszLubBlad(k.id, A_TRYB_ASTRO, byteArrayOf(0), "tryb")
        } else {
            for (i in 0 until 4)
                zapiszLubBlad(k.id, A_PLAN + 24 * i, c.planAstro.copyOfRange(24 * i, 24 * i + 24), "plan astro ${i + 1}/4")
            zapiszLubBlad(k.id, A_TRYB_ASTRO, byteArrayOf(1), "tryb")
        }
        zapiszLubBlad(k.id, A_DNI_USTAWOWO, c.dniUstawowo, "dni ustawowo wolne")
        zapiszLubBlad(k.id, A_DNI_UZYTKOWNIKA, c.dniUzytkownika, "dni użytkownika")
        val ko = c.konfiguracjaOdbiornika.copyOf()
        for (i in 0 until 4) ko[i] = (ko[i] + 1).toByte()
        zapiszLubBlad(k.id, A_KONF_ODBIORNIKA, ko, "przekaźniki")
        val cal = Calendar.getInstance()
        val data = byteArrayOf(
            cal.get(Calendar.HOUR_OF_DAY).toByte(), cal.get(Calendar.MINUTE).toByte(),
            cal.get(Calendar.DAY_OF_MONTH).toByte(), (cal.get(Calendar.MONTH) + 1).toByte(),
            (cal.get(Calendar.YEAR) - 2000).toByte()
        )
        zapiszLubBlad(k.id, A_DATA, data, "data i godzina")
        zapiszLubBlad(k.id, A_NAZWA, nazwaBajty(c.nazwa), "nazwa")
        k.nazwa = String(nazwaBajty(c.nazwa), CP1250).trimEnd()
    }

    fun zmienPin(k: Kontroler, pin: String, nowy: String) = sesja(k, TIMEOUT_ODCZYT, true) {
        if (!poprawnyPin(nowy) || nowy == "0000") throw BladOperacji("Nowy PIN: 4 cyfry, inny niż 0000.")
        sprawdzPin(k, pin)
        zapiszLubBlad(k.id, A_SET_PIN, pinBajty(nowy), "zmiana PIN")
    }

    class DataKontrolera(val godz: Int, val min: Int, val dzien: Int, val mies: Int, val rok: Int, val gps: Boolean)

    fun odczytajDate(k: Kontroler, pin: String): DataKontrolera = sesja(k, TIMEOUT_ODCZYT, true) {
        sprawdzPin(k, pin)
        val d = odczytajLubBlad(k.id, A_DATA, 6, "data")
        fun u(i: Int) = d[i].toInt() and 0xFF
        DataKontrolera(u(0), u(1), u(2), u(3), u(4) + 2000, u(5) == 1)
    }

    fun liczbaPilotow(k: Kontroler, pin: String): Int = sesja(k, TIMEOUT_ODCZYT, true) {
        sprawdzPin(k, pin)
        odczytajLubBlad(k.id, A_LICZBA_PILOTOW, 1, "liczba pilotów")[0].toInt() and 0xFF
    }

    /** kod: 1 = wgraj pilota, 2 = usuń pilota, 4 = usuń wszystkie. */
    fun piloty(k: Kontroler, pin: String, kod: Int) = sesja(k, TIMEOUT_ODCZYT, true) {
        sprawdzPin(k, pin)
        zapiszLubBlad(k.id, A_PILOTY, byteArrayOf(kod.toByte()), "piloty")
    }
}
