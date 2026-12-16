package pl.bts.kalendarz

/**
 * Nastawy kontrolera KALENDARZ w postaci surowych bajtów pamięci – dokładnie tak,
 * jak przechowuje je oryginalny program (Urzadzenie.cs + MainWindow.WczytajUstawieniaUrzadzenia).
 */
class Konfiguracja {
    var nazwa: String = ""
    var trybAstro: Boolean = false

    /** 8 dni (Pn..Nd, dzień wolny) x 12 zdarzeń x 2 B. */
    var planGodzinowy = ByteArray(192)
    /** 8 dni x 6 zdarzeń x 2 B. */
    var planAstro = ByteArray(96)
    /** 14 bitów – dni ustawowo wolne. */
    var dniUstawowo = ByteArray(2)
    /** 14 dni + 7 bajtów miesięcy (po 4 bity); oryginał czyta i zapisuje 28 B. */
    var dniUzytkownika = ByteArray(28)
    /** [0..3] tryby przekaźników 0..7 (już po korekcie -1), [4] T1 s, [5] T2 s. */
    var konfiguracjaOdbiornika = ByteArray(6)
    /** Stopnie/minuty długości i szerokości (tylko do podglądu). */
    var wspolrzedne = ByteArray(4)

    init { wyczyscPlany() }

    fun wyczyscPlany() {
        for (d in 0 until 8) for (e in 0 until 12) {
            planGodzinowy[24 * d + 2 * e] = 96
            planGodzinowy[24 * d + 2 * e + 1] = 0
        }
        for (d in 0 until 8) for (e in 0 until 6) {
            planAstro[12 * d + 2 * e] = 24
            planAstro[12 * d + 2 * e + 1] = 0
        }
    }

    // ---------- plan godzinowy ----------
    class ZdarzenieGodz(var aktywne: Boolean, var godzina: Int, var minuta: Int, var akcja: Int)

    fun zdarzenieGodz(dzien: Int, nr: Int): ZdarzenieGodz {
        val b0 = planGodzinowy[24 * dzien + 2 * nr].toInt() and 0xFF
        val b1 = planGodzinowy[24 * dzien + 2 * nr + 1].toInt() and 0xFF
        val godz = (b0 shr 2) and 0x3F
        val akt = godz != 24
        return if (akt) ZdarzenieGodz(true, godz, b1, b0 and 3) else ZdarzenieGodz(false, 0, 0, 0)
    }

    fun ustawZdarzenieGodz(dzien: Int, nr: Int, z: ZdarzenieGodz) {
        val i = 24 * dzien + 2 * nr
        if (z.aktywne) {
            planGodzinowy[i] = (((z.godzina shl 2) and 0xFC) or (z.akcja and 3)).toByte()
            planGodzinowy[i + 1] = z.minuta.toByte()
        } else {
            planGodzinowy[i] = (96 or (z.akcja and 3)).toByte()
            planGodzinowy[i + 1] = z.minuta.toByte()
        }
    }

    // ---------- plan astro ----------
    /** tryb: 0..6 (patrz Etykiety.TRYBY_ASTRO), godzina/minuta – wartość dla wybranego trybu. */
    class ZdarzenieAstro(var aktywne: Boolean, var tryb: Int, var godzina: Int, var minuta: Int, var akcja: Int)

    fun zdarzenieAstro(dzien: Int, nr: Int): ZdarzenieAstro {
        val b0 = planAstro[12 * dzien + 2 * nr].toInt() and 0xFF
        val b1 = planAstro[12 * dzien + 2 * nr + 1].toInt() and 0xFF
        val tryb = (b0 shr 5) and 7
        val godz = b0 and 0x1F
        val akt = godz != 24
        return if (akt) ZdarzenieAstro(true, tryb, godz, b1 and 0x3F, (b1 shr 6) and 3)
        else ZdarzenieAstro(false, 0, 0, 0, 0)
    }

    fun ustawZdarzenieAstro(dzien: Int, nr: Int, z: ZdarzenieAstro) {
        val i = 12 * dzien + 2 * nr
        val g = if (z.aktywne) (z.godzina and 0x1F) else 24
        planAstro[i] = (((z.tryb shl 5) and 0xE0) or g).toByte()
        planAstro[i + 1] = ((z.minuta and 0x3F) or ((z.akcja shl 6) and 0xC0)).toByte()
    }

    fun kopiujDzien(z: Int, doDnia: Int) {
        System.arraycopy(planGodzinowy, 24 * z, planGodzinowy, 24 * doDnia, 24)
        System.arraycopy(planAstro, 12 * z, planAstro, 12 * doDnia, 12)
    }

    // ---------- dni wolne ----------
    fun dzienUstawowy(i: Int): Boolean = ((dniUstawowo[i / 8].toInt() shr (i % 8)) and 1) == 1

    fun ustawDzienUstawowy(i: Int, v: Boolean) {
        val m = 1 shl (i % 8)
        val b = dniUstawowo[i / 8].toInt()
        dniUstawowo[i / 8] = (if (v) b or m else b and m.inv()).toByte()
    }

    class DzienUzytkownika(var aktywny: Boolean, var dzien: Int, var miesiac: Int)

    fun dzienUzytkownika(j: Int): DzienUzytkownika {
        val d = dniUzytkownika[j].toInt() and 0xFF
        val mb = dniUzytkownika[j / 2 + 14].toInt() and 0xFF
        val m = if (j % 2 == 0) (mb shr 4) and 0xF else mb and 0xF
        val akt = d != 0 && m != 0
        return if (akt) DzienUzytkownika(true, d, m) else DzienUzytkownika(false, 1, 1)
    }

    fun ustawDzienUzytkownika(j: Int, du: DzienUzytkownika) {
        val k = j / 2 + 14
        var mb = dniUzytkownika[k].toInt() and 0xFF
        if (du.aktywny) {
            dniUzytkownika[j] = du.dzien.toByte()
            mb = if (j % 2 == 0) (mb and 0x0F) or ((du.miesiac shl 4) and 0xF0) else (mb and 0xF0) or (du.miesiac and 0xF)
        } else {
            dniUzytkownika[j] = 0
            mb = if (j % 2 == 0) mb and 0x0F else mb and 0xF0
        }
        dniUzytkownika[k] = mb.toByte()
    }

    // ---------- przekaźniki ----------
    fun przekaznik(i: Int): Int {
        val v = konfiguracjaOdbiornika[i].toInt() and 0xFF
        return if (v in 0..7) v else 0
    }
    fun ustawPrzekaznik(i: Int, tryb: Int) { konfiguracjaOdbiornika[i] = tryb.toByte() }
    var t1: Int
        get() = minOf(konfiguracjaOdbiornika[4].toInt() and 0xFF, 59)
        set(v) { konfiguracjaOdbiornika[4] = v.toByte() }
    var t2: Int
        get() = minOf(konfiguracjaOdbiornika[5].toInt() and 0xFF, 59)
        set(v) { konfiguracjaOdbiornika[5] = v.toByte() }

    // ---------- kopia zapasowa ----------
    fun doTekstu(id: String): String {
        val sb = StringBuilder()
        sb.append("KALENDARZ_KOPIA=1\n")
        sb.append("id=").append(id).append('\n')
        sb.append("nazwa=").append(nazwa.replace('\n', ' ')).append('\n')
        sb.append("tryb=").append(if (trybAstro) "astro" else "godzinowy").append('\n')
        sb.append("planGodzinowy=").append(Hex.z(planGodzinowy)).append('\n')
        sb.append("planAstro=").append(Hex.z(planAstro)).append('\n')
        sb.append("dniUstawowo=").append(Hex.z(dniUstawowo)).append('\n')
        sb.append("dniUzytkownika=").append(Hex.z(dniUzytkownika)).append('\n')
        sb.append("konfiguracjaOdbiornika=").append(Hex.z(konfiguracjaOdbiornika)).append('\n')
        sb.append("wspolrzedne=").append(Hex.z(wspolrzedne)).append('\n')
        return sb.toString()
    }

    fun kopia(): Konfiguracja {
        val k = Konfiguracja()
        k.nazwa = nazwa; k.trybAstro = trybAstro
        k.planGodzinowy = planGodzinowy.copyOf(); k.planAstro = planAstro.copyOf()
        k.dniUstawowo = dniUstawowo.copyOf(); k.dniUzytkownika = dniUzytkownika.copyOf()
        k.konfiguracjaOdbiornika = konfiguracjaOdbiornika.copyOf(); k.wspolrzedne = wspolrzedne.copyOf()
        return k
    }

    companion object {
        fun zTekstu(tekst: String): Konfiguracja? {
            val m = HashMap<String, String>()
            for (linia in tekst.split('\n')) {
                val p = linia.indexOf('=')
                if (p > 0) m[linia.substring(0, p).trim()] = linia.substring(p + 1).trim()
            }
            if (m["KALENDARZ_KOPIA"] == null) return null
            val k = Konfiguracja()
            k.nazwa = m["nazwa"] ?: ""
            k.trybAstro = m["tryb"] == "astro"
            fun wczytaj(klucz: String, cel: ByteArray): Boolean {
                val b = Hex.na(m[klucz] ?: return false) ?: return false
                if (b.size != cel.size) return false
                System.arraycopy(b, 0, cel, 0, b.size); return true
            }
            if (!wczytaj("planGodzinowy", k.planGodzinowy)) return null
            if (!wczytaj("planAstro", k.planAstro)) return null
            if (!wczytaj("dniUstawowo", k.dniUstawowo)) return null
            if (!wczytaj("dniUzytkownika", k.dniUzytkownika)) return null
            if (!wczytaj("konfiguracjaOdbiornika", k.konfiguracjaOdbiornika)) return null
            wczytaj("wspolrzedne", k.wspolrzedne)
            return k
        }
    }
}

object Hex {
    fun z(b: ByteArray): String {
        val sb = StringBuilder()
        for (x in b) sb.append(String.format("%02X", x.toInt() and 0xFF))
        return sb.toString()
    }
    fun na(s: String): ByteArray? {
        if (s.length % 2 != 0) return null
        val out = ByteArray(s.length / 2)
        for (i in out.indices) {
            val v = s.substring(2 * i, 2 * i + 2).toIntOrNull(16) ?: return null
            out[i] = v.toByte()
        }
        return out
    }
    fun id(b: ByteArray): String {
        val sb = StringBuilder()
        for (i in b.indices) {
            if (i > 0) sb.append('-')
            sb.append(String.format("%02X", b[i].toInt() and 0xFF))
        }
        return sb.toString()
    }
}

object Etykiety {
    val DNI = arrayOf("Poniedziałek", "Wtorek", "Środa", "Czwartek", "Piątek", "Sobota", "Niedziela", "Dzień wolny")
    val AKCJE = arrayOf("Odłącz", "Zamknij", "Otwórz")
    /** Kolejność jak w ZdarzeniePlanuDniaAstroViewModel (indeks = tryb w pamięci). */
    val TRYBY_ASTRO = arrayOf(
        "O godzinie HH:MM",
        "HH:MM przed wschodem słońca",
        "HH:MM po wschodzie słońca",
        "O wschodzie słońca, ale nie przed HH:MM",
        "HH:MM przed zachodem słońca",
        "HH:MM po zachodzie słońca",
        "O zachodzie słońca, ale nie po HH:MM"
    )
    val TRYBY_ASTRO_KROTKO = arrayOf(
        "o godz.", "przed wschodem", "po wschodzie", "wschód, nie przed",
        "przed zachodem", "po zachodzie", "zachód, nie po"
    )
    val PRZEKAZNIK = arrayOf(
        "TDJO – załączony tak długo jak brama jest otwarta",
        "TDJZ – załączony tak długo jak brama jest zamknięta",
        "Przez 1 s po otwarciu",
        "Przez 2 s po otwarciu",
        "Przez 1 s po zamknięciu",
        "Przez 2 s po zamknięciu",
        "Po czasie T1, tak długo jak brama jest zamknięta",
        "Po czasie T2, tak długo jak brama jest otwarta"
    )
    val SWIETA = arrayOf(
        "Nowy Rok (1.01)", "Trzech Króli (6.01)", "Wielkanoc (niedziela)", "Wielkanoc (poniedziałek)",
        "Święto Pracy (1.05)", "Konstytucji 3 Maja (3.05)", "Zielone Świątki", "Boże Ciało",
        "Wniebowzięcie NMP (15.08)", "Wszystkich Świętych (1.11)", "Dz. Niepodległości (11.11)",
        "Wigilia (24.12)", "Boże Narodzenie (25.12)", "Boże Narodzenie (26.12)"
    )
    val MIESIACE = arrayOf("Styczeń", "Luty", "Marzec", "Kwiecień", "Maj", "Czerwiec", "Lipiec",
        "Sierpień", "Wrzesień", "Październik", "Listopad", "Grudzień")
}
