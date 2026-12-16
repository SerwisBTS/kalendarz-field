package pl.bts.kalendarz

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var usb: UsbHid
    private lateinit var kal: Kalendarz

    private val kontrolery = ArrayList<Kontroler>()
    private var wybrany: Kontroler? = null
    private var konf: Konfiguracja? = null
    @Volatile private var zajety = false

    // widoki stałe
    private lateinit var korzen: LinearLayout
    private lateinit var tytul: TextView
    private lateinit var status: TextView
    private lateinit var pasek: ProgressBar
    private lateinit var tresc: ScrollView
    private lateinit var logView: TextView
    private val linieLogu = ArrayList<String>()

    // ekran kontrolera
    private var pinEdit: EditText? = null
    private var dzienPlanu = 0
    private var kontenerPlanu: LinearLayout? = null

    private val dp: Float get() = resources.displayMetrics.density
    private fun px(v: Int) = (v * dp).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppLog.plik = File(getExternalFilesDir(null), "kalendarz_log.txt")
        AppLog.naEkran = { linia -> ui.post { dopiszLog(linia) } }
        usb = UsbHid(this)
        kal = Kalendarz(Puszka(usb)) { AppLog.i(it) }

        korzen = LinearLayout(this)
        korzen.orientation = LinearLayout.VERTICAL
        korzen.setPadding(px(10), px(8), px(10), px(4))

        tytul = TextView(this)
        tytul.textSize = 20f
        tytul.setTypeface(null, Typeface.BOLD)
        korzen.addView(tytul)

        val wiersz = LinearLayout(this)
        wiersz.orientation = LinearLayout.HORIZONTAL
        wiersz.setGravity(Gravity.CENTER_VERTICAL)
        pasek = ProgressBar(this)
        pasek.isIndeterminate = true
        pasek.visibility = View.GONE
        wiersz.addView(pasek, LinearLayout.LayoutParams(px(28), px(28)))
        status = TextView(this)
        status.setPadding(px(6), 0, 0, 0)
        wiersz.addView(status, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        korzen.addView(wiersz)

        tresc = ScrollView(this)
        korzen.addView(tresc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val logScroll = ScrollView(this)
        logView = TextView(this)
        logView.textSize = 11f
        logView.typeface = Typeface.MONOSPACE
        logView.setTextColor(Color.DKGRAY)
        logScroll.addView(logView)
        logScroll.setBackgroundColor(Color.rgb(238, 238, 238))
        korzen.addView(logScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(110)))
        logView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) } }

        setContentView(korzen)
        AppLog.i("Kalendarz Polowy uruchomiony")
        pokazGlowny()
        ui.postDelayed({ polaczKonfigurator(false) }, 400)
    }

    override fun onDestroy() {
        super.onDestroy()
        kal.stop = true
        usb.zamknij()
    }

    override fun onBackPressed() {
        if (wybrany != null && !zajety) { wybrany = null; konf = null; pokazGlowny() }
        else if (!zajety) super.onBackPressed()
    }

    // ------------------------------------------------------------------ pomocnicze UI

    private fun dopiszLog(linia: String) {
        linieLogu.add(linia)
        while (linieLogu.size > 150) linieLogu.removeAt(0)
        val sb = StringBuilder()
        for (l in linieLogu) sb.append(l).append('\n')
        logView.text = sb.toString()
    }

    private fun ustawStatus(t: String) = ui.post { status.text = t }

    private fun przycisk(tekst: String, akcja: () -> Unit): Button {
        val b = Button(this)
        b.text = tekst
        b.setAllCaps(false)
        b.setOnClickListener { akcja() }
        return b
    }

    private fun rzad(vararg widoki: View): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.HORIZONTAL
        l.setGravity(Gravity.CENTER_VERTICAL)
        for (w in widoki) l.addView(w, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return l
    }

    private fun naglowek(t: String): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = 17f
        v.setTypeface(null, Typeface.BOLD)
        v.setPadding(0, px(14), 0, px(4))
        v.setTextColor(Color.rgb(30, 90, 50))
        return v
    }

    private fun tekst(t: String, rozmiar: Float = 14f): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = rozmiar
        return v
    }

    private fun spinner(elementy: Array<String>, wybor: Int, zmiana: (Int) -> Unit): Spinner {
        val s = Spinner(this)
        val a = ArrayAdapter(this, android.R.layout.simple_spinner_item, elementy)
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        s.adapter = a
        s.setSelection(if (wybor in elementy.indices) wybor else 0, false)
        s.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) { zmiana(position) }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        return s
    }

    private fun liczby(od: Int, doo: Int, szer: Int = 2): Array<String> =
        Array(doo - od + 1) { (od + it).toString().padStart(szer, '0') }

    private fun toast(t: String) = ui.post { Toast.makeText(this, t, Toast.LENGTH_LONG).show() }

    private fun komunikat(tytul: String, tresc: String) = ui.post {
        AlertDialog.Builder(this).setTitle(tytul).setMessage(tresc).setPositiveButton("OK", null).show()
    }

    private fun potwierdz(tytul: String, tresc: String, tak: () -> Unit) {
        AlertDialog.Builder(this).setTitle(tytul).setMessage(tresc)
            .setPositiveButton("Tak") { _, _ -> tak() }
            .setNegativeButton("Anuluj", null).show()
    }

    /** Operacja radiowa w tle; blokuje równoległe operacje. */
    private fun wTle(opis: String, blok: () -> Unit) {
        if (zajety) { toast("Trwa inna operacja…"); return }
        if (!usb.otwarte) { toast("Najpierw podłącz konfigurator (OTG)"); polaczKonfigurator(true); return }
        zajety = true
        pasek.visibility = View.VISIBLE
        status.text = opis + "…"
        AppLog.i(opis + "…")
        Thread {
            try {
                blok()
            } catch (e: BladOperacji) {
                AppLog.i("BŁĄD: " + e.message)
                komunikat("Błąd", e.message ?: "Nieznany błąd")
            } catch (e: Exception) {
                AppLog.i("WYJĄTEK: " + e)
                komunikat("Błąd", e.toString())
            } finally {
                zajety = false
                ui.post { pasek.visibility = View.GONE; if (status.text.toString().endsWith("…")) status.text = "Gotowe" }
            }
        }.start()
    }

    // ------------------------------------------------------------------ konfigurator USB

    private fun polaczKonfigurator(pokazBlad: Boolean) {
        if (usb.otwarte) { ustawStatus("Konfigurator podłączony"); return }
        val d = usb.znajdz()
        if (d == null) {
            ustawStatus("Nie wykryto konfiguratora – podłącz go przez OTG")
            if (pokazBlad) toast("Nie wykryto konfiguratora Proxima (USB 04D8:55AB)")
            return
        }
        if (!usb.maZgode(d)) {
            usb.poprosOZgode(d)
            ustawStatus("Zezwól na dostęp do konfiguratora…")
            Thread {
                for (i in 0 until 100) {
                    Thread.sleep(300)
                    if (usb.maZgode(d)) { ui.post { otworz(d) }; return@Thread }
                }
                ustawStatus("Brak zgody na dostęp do USB")
            }.start()
            return
        }
        otworz(d)
    }

    private fun otworz(d: android.hardware.usb.UsbDevice) {
        val blad = usb.otworz(d)
        if (blad == null) {
            AppLog.i("Konfigurator podłączony")
            ustawStatus("Konfigurator podłączony")
        } else {
            AppLog.i("USB: " + blad)
            ustawStatus("Błąd USB: " + blad)
        }
    }

    // ------------------------------------------------------------------ ekran główny

    private fun pokazGlowny() {
        tytul.text = "Kalendarz Polowy"
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL

        l.addView(rzad(
            przycisk("Połącz konfigurator") { polaczKonfigurator(true) },
            przycisk("Szukaj kontrolerów") { szukaj() }
        ))
        l.addView(rzad(
            przycisk("Stop") { kal.stop = true; AppLog.i("Zatrzymywanie…") },
            przycisk("Wyczyść listę") { if (!zajety) { kontrolery.clear(); pokazGlowny() } }
        ))
        val szczeg = CheckBox(this)
        szczeg.text = "Szczegółowy log USB (do pliku)"
        szczeg.isChecked = AppLog.szczegoly
        szczeg.setOnCheckedChangeListener { _, b -> AppLog.szczegoly = b }
        l.addView(szczeg)

        l.addView(naglowek("Znalezione kontrolery (${kontrolery.size})"))
        if (kontrolery.isEmpty()) l.addView(tekst("Brak. Stań w pobliżu kontrolera i naciśnij „Szukaj kontrolerów”."))
        for (k in kontrolery) {
            val b = przycisk(k.idTekst + "\n" + (if (k.nazwa.isEmpty()) "(nazwa nieodczytana)" else k.nazwa)) {
                if (!zajety) { wybrany = k; konf = null; pokazKontroler() }
            }
            b.setGravity(Gravity.START or Gravity.CENTER_VERTICAL)
            l.addView(b)
        }
        tresc.removeAllViews()
        tresc.addView(l)
    }

    private fun szukaj() = wTle("Szukanie kontrolerów") {
        val lista = kal.szukaj({ ustawStatus(it) }, { k ->
            ui.post {
                if (kontrolery.none { it.idTekst == k.idTekst }) kontrolery.add(k)
                if (wybrany == null) pokazGlowny()
            }
        })
        AppLog.i("Szukanie zakończone – znaleziono ${lista.size}")
        ustawStatus("Szukanie zakończone – ${lista.size} szt.")
        ui.post { if (wybrany == null) pokazGlowny() }
    }

    // ------------------------------------------------------------------ ekran kontrolera

    private fun pin(): String = pinEdit?.text?.toString() ?: "0000"

    private fun pokazKontroler() {
        val k = wybrany ?: return
        tytul.text = if (k.nazwa.isEmpty()) k.idTekst else k.nazwa
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL

        l.addView(przycisk("← Lista kontrolerów") { onBackPressed() })
        l.addView(tekst("ID: " + k.idTekst))

        val stary = pinEdit?.text?.toString() ?: "0000"
        val pe = EditText(this)
        pe.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        pe.filters = arrayOf(InputFilter.LengthFilter(4))
        pe.setText(stary)
        pinEdit = pe
        l.addView(rzad(tekst("PIN kontrolera:"), pe))

        l.addView(rzad(
            przycisk("Odczytaj nastawy") { odczytaj() },
            przycisk("Wyślij do kontrolera") { wyslij() }
        ))
        l.addView(rzad(
            przycisk("Data i GPS") { dataGps() },
            przycisk("Test zasięgu") { wTle("Test zasięgu") { kal.odezwijSie(k); AppLog.i("Kontroler odpowiada"); komunikat("Test zasięgu", "Kontroler odpowiada.") } }
        ))

        l.addView(naglowek("Piloty"))
        l.addView(rzad(
            przycisk("Liczba pilotów") {
                wTle("Odczyt liczby pilotów") {
                    val n = kal.liczbaPilotow(k, pin())
                    AppLog.i("Zarejestrowanych pilotów: $n"); komunikat("Piloty", "Zarejestrowanych pilotów: $n")
                }
            },
            przycisk("Dodaj pilota") {
                wTle("Tryb dodawania pilota") {
                    kal.piloty(k, pin(), 1)
                    komunikat("Rejestracja pilota", "Wciśnij dowolny klawisz pilota, którego chcesz zarejestrować w kontrolerze.")
                }
            }
        ))
        l.addView(rzad(
            przycisk("Usuń pilota") {
                wTle("Tryb usuwania pilota") {
                    kal.piloty(k, pin(), 2)
                    komunikat("Usuwanie pilota", "Wciśnij klawisz pilota, którego chcesz usunąć z kontrolera.")
                }
            },
            przycisk("Usuń wszystkie") {
                potwierdz("Usuń wszystkie piloty", "Na pewno usunąć WSZYSTKIE piloty z kontrolera ${k.idTekst}? Tego nie da się cofnąć.") {
                    wTle("Usuwanie wszystkich pilotów") { kal.piloty(k, pin(), 4); komunikat("Piloty", "Usunięto wszystkie piloty.") }
                }
            }
        ))

        l.addView(naglowek("PIN i kopie"))
        l.addView(rzad(
            przycisk("Zmień PIN") { zmienPin() },
            przycisk("Zapisz kopię") { zapiszKopie() },
            przycisk("Wczytaj kopię") { wczytajKopie() }
        ))

        val c = konf
        if (c == null) {
            l.addView(naglowek("Nastawy"))
            l.addView(tekst("Odczytaj nastawy z kontrolera albo wczytaj kopię, żeby je edytować."))
        } else {
            budujEdytor(l, c)
        }
        tresc.removeAllViews()
        tresc.addView(l)
    }

    private fun odczytaj() {
        val k = wybrany ?: return
        wTle("Odczyt nastaw") {
            val c = kal.odczytajNastawy(k, pin())
            AppLog.i("Odczytano nastawy: ${c.nazwa}, tryb " + (if (c.trybAstro) "astro" else "godzinowy"))
            try { File(katalogKopii(), "auto_" + nazwaPliku(k)).writeText(c.doTekstu(k.idTekst)) } catch (e: Exception) { }
            ui.post { konf = c; dzienPlanu = 0; pokazKontroler() }
        }
    }

    private fun wyslij() {
        val k = wybrany ?: return
        val c = konf
        if (c == null) { toast("Najpierw odczytaj nastawy albo wczytaj kopię"); return }
        potwierdz("Wysłać konfigurację?",
            "Wysłanie nadpisze obecną konfigurację kontrolera ${k.idTekst} bez możliwości jej przywrócenia (kopia automatyczna z odczytu jest w telefonie). Zegar kontrolera zostanie ustawiony na czas telefonu.") {
            val doWyslania = c.kopia()
            wTle("Wysyłanie nastaw") {
                kal.zapiszNastawy(k, pin(), doWyslania)
                AppLog.i("Zapisano nastawy w kontrolerze")
                komunikat("Gotowe", "Konfiguracja wysłana. Zegar kontrolera ustawiony.")
                ui.post { tytul.text = k.nazwa }
            }
        }
    }

    private fun dataGps() {
        val k = wybrany ?: return
        wTle("Odczyt daty") {
            val d = kal.odczytajDate(k, pin())
            val t = String.format(Locale.US, "%d:%02d   %02d.%02d.%d", d.godz, d.min, d.dzien, d.mies, d.rok) +
                "\n\nGPS: " + (if (d.gps) "kontroler otrzymuje dane z modułu GPS" else "brak danych z modułu GPS")
            AppLog.i("Data kontrolera: " + t.replace("\n\n", ", "))
            komunikat("Data kontrolera", t)
        }
    }

    private fun zmienPin() {
        val k = wybrany ?: return
        val e = EditText(this)
        e.inputType = InputType.TYPE_CLASS_NUMBER
        e.filters = arrayOf(InputFilter.LengthFilter(4))
        e.hint = "nowy PIN (4 cyfry, nie 0000)"
        AlertDialog.Builder(this).setTitle("Zmiana PIN").setView(e)
            .setPositiveButton("Zmień") { _, _ ->
                val nowy = e.text.toString()
                wTle("Zmiana PIN") {
                    kal.zmienPin(k, pin(), nowy)
                    AppLog.i("PIN zmieniony")
                    ui.post { pinEdit?.setText(nowy) }
                    komunikat("PIN", "PIN zmieniony na $nowy.")
                }
            }.setNegativeButton("Anuluj", null).show()
    }

    // ------------------------------------------------------------------ kopie

    private fun katalogKopii(): File {
        val d = File(getExternalFilesDir(null), "kopie")
        d.mkdirs()
        return d
    }

    private fun nazwaPliku(k: Kontroler): String =
        k.idTekst + "_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".txt"

    private fun zapiszKopie() {
        val k = wybrany ?: return
        val c = konf
        if (c == null) { toast("Brak nastaw do zapisania – najpierw je odczytaj"); return }
        val f = File(katalogKopii(), nazwaPliku(k))
        f.writeText(c.doTekstu(k.idTekst))
        AppLog.i("Kopia zapisana: " + f.name)
        komunikat("Kopia zapisana", f.absolutePath)
    }

    private fun wczytajKopie() {
        val pliki = (katalogKopii().listFiles() ?: arrayOf()).filter { it.isFile }.sortedByDescending { it.lastModified() }
        if (pliki.isEmpty()) { toast("Brak kopii w " + katalogKopii().absolutePath); return }
        val nazwy = Array(pliki.size) { pliki[it].name }
        AlertDialog.Builder(this).setTitle("Wczytaj kopię").setItems(nazwy) { _, i ->
            val c = Konfiguracja.zTekstu(pliki[i].readText())
            if (c == null) toast("Niepoprawny plik kopii")
            else {
                konf = c; dzienPlanu = 0
                AppLog.i("Wczytano kopię " + pliki[i].name + " (niewysłana – użyj „Wyślij do kontrolera”)")
                pokazKontroler()
            }
        }.setNegativeButton("Anuluj", null).show()
    }

    // ------------------------------------------------------------------ edytor nastaw

    private fun budujEdytor(l: LinearLayout, c: Konfiguracja) {
        l.addView(naglowek("Nazwa"))
        val nazwa = EditText(this)
        nazwa.setText(c.nazwa)
        nazwa.filters = arrayOf(InputFilter.LengthFilter(20))
        nazwa.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { c.nazwa = s?.toString() ?: "" }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
        })
        l.addView(nazwa)

        l.addView(naglowek("Tryb pracy"))
        l.addView(spinner(arrayOf("Godzinowy", "Astro (wschód/zachód słońca)"), if (c.trybAstro) 1 else 0) { i ->
            val astro = i == 1
            if (astro != c.trybAstro) { c.trybAstro = astro; odswiezPlan(c) }
        })

        l.addView(naglowek("Plan dnia"))
        l.addView(spinner(Etykiety.DNI, dzienPlanu) { i -> if (i != dzienPlanu) { dzienPlanu = i; odswiezPlan(c) } })
        l.addView(rzad(
            przycisk("Kopiuj z poprzedniego dnia") {
                val z = if (dzienPlanu == 0) 7 else dzienPlanu - 1
                c.kopiujDzien(z, dzienPlanu); odswiezPlan(c)
                toast("Skopiowano plan: " + Etykiety.DNI[z] + " → " + Etykiety.DNI[dzienPlanu])
            },
            przycisk("Kopiuj na Pn–Pt") {
                for (d in 0 until 5) if (d != dzienPlanu) c.kopiujDzien(dzienPlanu, d)
                toast("Plan " + Etykiety.DNI[dzienPlanu] + " skopiowany na dni robocze")
            }
        ))
        val kp = LinearLayout(this)
        kp.orientation = LinearLayout.VERTICAL
        kontenerPlanu = kp
        l.addView(kp)
        odswiezPlan(c)

        l.addView(naglowek("Przekaźniki"))
        for (i in 0 until 4) {
            l.addView(tekst("PK" + (i + 1) + ":", 13f))
            l.addView(spinner(Etykiety.PRZEKAZNIK, c.przekaznik(i)) { v -> c.ustawPrzekaznik(i, v) })
        }
        l.addView(rzad(
            tekst("T1 [s]:"), spinner(liczby(0, 59), c.t1) { v -> c.t1 = v },
            tekst("T2 [s]:"), spinner(liczby(0, 59), c.t2) { v -> c.t2 = v }
        ))

        l.addView(naglowek("Dni ustawowo wolne"))
        l.addView(tekst("Zaznaczone dni kontroler realizuje według planu „Dzień wolny”.", 12f))
        for (i in 0 until 14) {
            val cb = CheckBox(this)
            cb.text = Etykiety.SWIETA[i]
            cb.isChecked = c.dzienUstawowy(i)
            cb.setOnCheckedChangeListener { _, b -> c.ustawDzienUstawowy(i, b) }
            l.addView(cb)
        }

        l.addView(naglowek("Dni wolne użytkownika"))
        for (j in 0 until 14) {
            val du = c.dzienUzytkownika(j)
            val cb = CheckBox(this)
            cb.isChecked = du.aktywny
            val sd = spinner(liczby(1, 31), du.dzien - 1) { v -> val x = c.dzienUzytkownika(j); if (cb.isChecked) { x.dzien = v + 1; x.aktywny = true; c.ustawDzienUzytkownika(j, x) } }
            val sm = spinner(Etykiety.MIESIACE, du.miesiac - 1) { v -> val x = c.dzienUzytkownika(j); if (cb.isChecked) { x.miesiac = v + 1; x.aktywny = true; c.ustawDzienUzytkownika(j, x) } }
            cb.setOnCheckedChangeListener { _, b ->
                c.ustawDzienUzytkownika(j, Konfiguracja.DzienUzytkownika(b, sd.selectedItemPosition + 1, sm.selectedItemPosition + 1))
            }
            val r = LinearLayout(this)
            r.orientation = LinearLayout.HORIZONTAL
            r.setGravity(Gravity.CENTER_VERTICAL)
            r.addView(cb)
            r.addView(sd, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            r.addView(sm, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f))
            l.addView(r)
        }

        l.addView(naglowek("Lokalizacja (z kontrolera)"))
        val w = c.wspolrzedne
        l.addView(tekst(String.format(Locale.US, "Długość: %d° %d′   Szerokość: %d° %d′",
            w[0].toInt() and 0xFF, w[1].toInt() and 0xFF, w[2].toInt() and 0xFF, w[3].toInt() and 0xFF), 13f))

        val wyslijDol = przycisk("Wyślij do kontrolera") { wyslij() }
        wyslijDol.setPadding(0, px(12), 0, px(12))
        l.addView(wyslijDol)
    }

    private fun odswiezPlan(c: Konfiguracja) {
        val kp = kontenerPlanu ?: return
        kp.removeAllViews()
        val d = dzienPlanu
        val godziny = liczby(0, 23)
        val minuty = liczby(0, 59)
        if (!c.trybAstro) {
            kp.addView(tekst("Tryb godzinowy – " + Etykiety.DNI[d] + " (12 zdarzeń)", 13f))
            for (n in 0 until 12) {
                val z = c.zdarzenieGodz(d, n)
                val cb = CheckBox(this)
                cb.text = String.format(Locale.US, "%2d", n + 1)
                cb.isChecked = z.aktywne
                val sg = spinner(godziny, z.godzina) { v -> val x = c.zdarzenieGodz(d, n); if (x.aktywne) { x.godzina = v; c.ustawZdarzenieGodz(d, n, x) } }
                val sm = spinner(minuty, z.minuta) { v -> val x = c.zdarzenieGodz(d, n); if (x.aktywne) { x.minuta = v; c.ustawZdarzenieGodz(d, n, x) } }
                val sa = spinner(Etykiety.AKCJE, z.akcja) { v -> val x = c.zdarzenieGodz(d, n); if (x.aktywne) { x.akcja = v; c.ustawZdarzenieGodz(d, n, x) } }
                fun widocznosc(b: Boolean) { val v = if (b) View.VISIBLE else View.INVISIBLE; sg.visibility = v; sm.visibility = v; sa.visibility = v }
                widocznosc(z.aktywne)
                cb.setOnCheckedChangeListener { _, b ->
                    c.ustawZdarzenieGodz(d, n, Konfiguracja.ZdarzenieGodz(b, sg.selectedItemPosition, sm.selectedItemPosition, sa.selectedItemPosition))
                    widocznosc(b)
                }
                val r = LinearLayout(this)
                r.orientation = LinearLayout.HORIZONTAL
                r.setGravity(Gravity.CENTER_VERTICAL)
                r.addView(cb)
                r.addView(sg, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                r.addView(tekst(":"))
                r.addView(sm, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                r.addView(sa, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f))
                kp.addView(r)
            }
        } else {
            kp.addView(tekst("Tryb astro – " + Etykiety.DNI[d] + " (6 zdarzeń)", 13f))
            for (n in 0 until 6) {
                val z = c.zdarzenieAstro(d, n)
                val cb = CheckBox(this)
                cb.text = "Zdarzenie " + (n + 1)
                cb.isChecked = z.aktywne
                val st = spinner(Etykiety.TRYBY_ASTRO, z.tryb) { v -> val x = c.zdarzenieAstro(d, n); if (x.aktywne) { x.tryb = v; c.ustawZdarzenieAstro(d, n, x) } }
                val sg = spinner(godziny, z.godzina) { v -> val x = c.zdarzenieAstro(d, n); if (x.aktywne) { x.godzina = v; c.ustawZdarzenieAstro(d, n, x) } }
                val sm = spinner(minuty, z.minuta) { v -> val x = c.zdarzenieAstro(d, n); if (x.aktywne) { x.minuta = v; c.ustawZdarzenieAstro(d, n, x) } }
                val sa = spinner(Etykiety.AKCJE, z.akcja) { v -> val x = c.zdarzenieAstro(d, n); if (x.aktywne) { x.akcja = v; c.ustawZdarzenieAstro(d, n, x) } }
                val r2 = LinearLayout(this)
                r2.orientation = LinearLayout.HORIZONTAL
                r2.setGravity(Gravity.CENTER_VERTICAL)
                r2.addView(tekst("   HH:MM"))
                r2.addView(sg, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                r2.addView(tekst(":"))
                r2.addView(sm, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                r2.addView(sa, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f))
                fun widocznosc(b: Boolean) { val v = if (b) View.VISIBLE else View.GONE; st.visibility = v; r2.visibility = v }
                widocznosc(z.aktywne)
                cb.setOnCheckedChangeListener { _, b ->
                    c.ustawZdarzenieAstro(d, n, Konfiguracja.ZdarzenieAstro(b, st.selectedItemPosition, sg.selectedItemPosition, sm.selectedItemPosition, sa.selectedItemPosition))
                    widocznosc(b)
                }
                kp.addView(cb)
                kp.addView(st)
                kp.addView(r2)
            }
        }
    }
}
