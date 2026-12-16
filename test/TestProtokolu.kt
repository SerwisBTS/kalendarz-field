import pl.bts.kalendarz.*

/** Atrapa puszki + jednego kontrolera Kalendarz z pamięcią 512 B. */
class Symulator(val id: ByteArray, val pin: String) : Transport {
    val pamiec = ByteArray(512)
    val log = ArrayList<String>()
    var obudzony = false
    var dostep = false
    var radioRegs = HashMap<Int, Int>()
    var puszkaRegs = HashMap<Int, Int>()

    init {
        val n = "Brama Wjazdowa 1".toByteArray()
        for (i in 0 until 20) pamiec[1 + i] = if (i < n.size) n[i] else 32
        pamiec[273] = 1; pamiec[274] = 2; pamiec[275] = 7; pamiec[276] = 8; pamiec[277] = 5; pamiec[278] = 9
        pamiec[48] = 17
        for (d in 0 until 8) for (e in 0 until 12) pamiec[51 + 24 * d + 2 * e] = 96
    }

    override fun transfer(raport: ByteArray, timeoutMs: Int): ByteArray? {
        log.add(Hex.z(raport))
        val r = ByteArray(64)
        r[0] = raport[0]
        when (raport[0].toInt()) {
            1 -> { val n = raport[1].toInt(); var i = 0; while (i < n) { radioRegs[raport[2 + i].toInt() and 0xFF] = raport[3 + i].toInt() and 0xFF; i += 2 } }
            5 -> { val n = raport[1].toInt(); var i = 0; while (i < n) { puszkaRegs[raport[2 + i].toInt()] = raport[3 + i].toInt() and 0xFF; i += 2 } }
            4 -> {}
            2 -> {
                val p = raport.copyOfRange(2, 2 + raport[1].toInt())
                if (p.size == 30) {
                    val oczekiwana = Puszka.ramkaHcs(byteArrayOf(1, id[0], id[1], id[2], id[3], 2, 0, 0))
                    val wszystkie = Puszka.ramkaHcs(byteArrayOf(1, -1, -1, -1, -1, 2, 0, 0))
                    if (p.contentEquals(oczekiwana) || p.contentEquals(wszystkie)) obudzony = true
                }
            }
            3 -> {
                val p = raport.copyOfRange(2, 2 + raport[1].toInt())
                val doMnie = p[2] == id[0] && p[3] == id[1] && p[4] == id[2] && p[5] == id[3]
                val kom = p[6].toInt()
                if (kom == 2) {
                    // odpowiada tylko w "swoim" slocie: ostatni bajt id transmisji == id[3]
                    if (!obudzony || p[5] != id[3]) { r[0] = 0x7F; return r }
                    r[2] = 2; r[3] = 0; System.arraycopy(id, 0, r, 4, 4); return r
                }
                if (!doMnie || !obudzony) { r[0] = 0x7F; return r }
                val adr = (p[7].toInt() and 0xFF) or ((p[8].toInt() and 0xFF) shl 8)
                if (kom == 4) {
                    val dane = p.copyOfRange(9, p.size)
                    if (adr == 21) dostep = dane.contentEquals(Kalendarz.pinBajty(pin))
                    else if (adr == 23) {}
                    else if (!dostep) { r[0] = 0x7F; return r }
                    else System.arraycopy(dane, 0, pamiec, adr, dane.size)
                } else if (kom == 5) {
                    val n = p[9].toInt()
                    if (adr != 0 && !(adr == 1 && n == 20) && !dostep) { r[0] = 0x7F; return r }
                    pamiec[0] = if (dostep) 1 else 0
                    System.arraycopy(id, 0, r, 4, 4)
                    System.arraycopy(pamiec, adr, r, 8, n)
                }
            }
        }
        return r
    }
}

var bledy = 0
fun sprawdz(warunek: Boolean, opis: String) {
    if (warunek) println("OK   $opis") else { println("BŁĄD $opis"); bledy++ }
}

fun main() {
    // 1. Ramki HCS – wektory z oryginalnej biblioteki .NET
    sprawdz(Hex.id(Puszka.ramkaHcs(byteArrayOf(1, -1, -1, -1, -1, 2, 0, 0))) ==
        "9B-6D-B6-92-49-24-92-49-24-92-49-24-92-49-24-D3-6D-B6-DB-6D-B6-DB-6D-B6-D0-00-00-00-00-00", "ramka HCS (wszystkie)")
    sprawdz(Hex.id(Puszka.ramkaHcs(byteArrayOf(1, 0x12, 0x34, 0x56, 0x78, 2, 0, 0))) ==
        "9B-6D-B6-D3-69-B6-DA-69-36-D2-69-A6-DB-49-26-D3-6D-B6-DB-6D-B6-DB-6D-B6-D0-00-00-00-00-00", "ramka HCS (konkretne ID)")

    // 2. Układ raportów
    val s0 = Symulator(byteArrayOf(0x12, 0x34, 0x56, 0x78), "1234")
    val p0 = Puszka(s0)
    p0.zmienTimeOut(150)
    sprawdz(s0.log.last() == "050400960100", "timeout 150 ms = 05 04 00 96 01 00")
    p0.ustawRejestryRadia(TabeleRadia.SERWISOWA_KALENDARZ)
    sprawdz(s0.log[s0.log.size - 2].startsWith("013C0101") && s0.log.last().startsWith("01"), "54 rejestry w porcjach 30+24")
    sprawdz(s0.log.last().substring(2, 4) == "30", "druga porcja 24 pary = 0x30 bajtów")
    sprawdz(s0.radioRegs.size == 54 && s0.radioRegs[0x4D] == 0x87, "wszystkie rejestry dotarły")
    p0.ustawMocNadawania(15)
    sprawdz(s0.radioRegs[9] == 0xFF, "moc 15 -> PACONFIG 0xFF")
    sprawdz(Hex.z(Kalendarz.pinBajty("1234")) == "2143", "PIN 1234 -> 21 43")

    // 3. Wyszukiwanie
    val s = Symulator(byteArrayOf(0x12, 0x34, 0x56, 0x78), "1234")
    val k = Kalendarz(Puszka(s)) { }
    // symulator odpowiada w slocie id[3]=0x78 – kontroler odpowiada zawsze, gdy bajt slotu = 0x78
    val znalezione = k.szukaj({ }, { })
    sprawdz(znalezione.size == 1 && znalezione[0].idTekst == "12-34-56-78", "wyszukiwanie znalazło 12-34-56-78")
    sprawdz(znalezione[0].nazwa == "Brama Wjazdowa 1", "nazwa odczytana: '${znalezione[0].nazwa}'")

    // 4. Zły PIN
    val ktr = znalezione[0]
    var zlyPin = false
    try { k.odczytajNastawy(ktr, "0000") } catch (e: BladOperacji) { zlyPin = e.message!!.contains("PIN") || e.message!!.contains("odpowiedzia") }
    sprawdz(zlyPin, "zły PIN odrzucony")

    // 5. Odczyt -> edycja -> zapis -> odczyt
    val c = k.odczytajNastawy(ktr, "1234")
    sprawdz(!c.trybAstro, "tryb godzinowy")
    sprawdz(c.przekaznik(0) == 0 && c.przekaznik(1) == 1 && c.przekaznik(2) == 6 && c.przekaznik(3) == 7, "przekaźniki po korekcie -1")
    sprawdz(c.t1 == 5 && c.t2 == 9, "T1/T2")
    c.ustawZdarzenieGodz(0, 0, Konfiguracja.ZdarzenieGodz(true, 7, 30, 2))
    c.ustawZdarzenieGodz(0, 1, Konfiguracja.ZdarzenieGodz(true, 18, 5, 1))
    c.ustawDzienUstawowy(11, true)
    c.ustawDzienUzytkownika(3, Konfiguracja.DzienUzytkownika(true, 15, 9))
    c.ustawPrzekaznik(0, 3)
    c.nazwa = "Brama Łąkowa"
    k.zapiszNastawy(ktr, "1234", c)
    sprawdz((s.pamiec[51].toInt() and 0xFF) == (7 shl 2 or 2) && s.pamiec[52].toInt() == 30, "zdarzenie 07:30 Otwórz w pamięci")
    sprawdz(s.pamiec[273].toInt() == 4, "przekaźnik 1 zapisany +1")
    sprawdz(s.pamiec[288].toInt() == 0, "flaga trybu = 0")
    val c2 = k.odczytajNastawy(ktr, "1234")
    val z = c2.zdarzenieGodz(0, 1)
    sprawdz(z.aktywne && z.godzina == 18 && z.minuta == 5 && z.akcja == 1, "zdarzenie 18:05 Zamknij po ponownym odczycie")
    sprawdz(!c2.zdarzenieGodz(0, 2).aktywne && !c2.zdarzenieGodz(5, 0).aktywne, "puste zdarzenia nieaktywne")
    sprawdz(c2.dzienUstawowy(11) && !c2.dzienUstawowy(10), "Wigilia zaznaczona")
    val du = c2.dzienUzytkownika(3)
    sprawdz(du.aktywny && du.dzien == 15 && du.miesiac == 9, "dzień użytkownika 15.09")
    sprawdz(c2.nazwa == "Brama Lakowa", "nazwa bez polskich znaków: '${c2.nazwa}'")
    sprawdz(s.pamiec[283].toInt() in 24..40, "zapisano rok zegara")

    // 6. Astro
    c2.trybAstro = true
    c2.ustawZdarzenieAstro(7, 5, Konfiguracja.ZdarzenieAstro(true, 4, 0, 20, 1))
    k.zapiszNastawy(ktr, "1234", c2)
    sprawdz(s.pamiec[288].toInt() == 1, "flaga trybu astro = 1")
    val c3 = k.odczytajNastawy(ktr, "1234")
    val za = c3.zdarzenieAstro(7, 5)
    sprawdz(c3.trybAstro && za.aktywne && za.tryb == 4 && za.minuta == 20 && za.akcja == 1, "astro: 0:20 przed zachodem, Zamknij")

    // 7. Kopia do tekstu i z powrotem
    val txt = c3.doTekstu(ktr.idTekst)
    val c4 = Konfiguracja.zTekstu(txt)!!
    sprawdz(c4.planAstro.contentEquals(c3.planAstro) && c4.dniUzytkownika.contentEquals(c3.dniUzytkownika) && c4.trybAstro, "kopia zapasowa – zgodna")

    // 8. Piloty, PIN
    sprawdz(k.liczbaPilotow(ktr, "1234") == 17, "liczba pilotów 17")
    k.piloty(ktr, "1234", 1)
    sprawdz(s.pamiec[289].toInt() == 1, "komenda wgraj pilota")
    k.zmienPin(ktr, "1234", "5678")
    sprawdz(Hex.z(s.pamiec.copyOfRange(49, 51)) == "6587", "nowy PIN zapisany pod 49")

    println(if (bledy == 0) "\nWSZYSTKO OK" else "\nBŁĘDÓW: $bledy")
    if (bledy > 0) System.exit(1)
}
