package pl.bts.kalendarz

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
import android.widget.NumberPicker
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    companion object {
        const val PIN_DOMYSLNY = "1234"

        val ZIELONY = Color.rgb(46, 125, 79)
        val ZIELONY_JASNY = Color.rgb(232, 245, 237)
        val CZERWONY = Color.rgb(198, 40, 40)
        val POMARANCZ = Color.rgb(230, 126, 34)
        val SZARY = Color.rgb(110, 110, 110)
        val TLO = Color.rgb(241, 243, 242)
        val RAMKA = Color.rgb(218, 222, 220)

        val DNI_KROTKO = arrayOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd", "Wolny")
        val MIESIACE_DOP = arrayOf("stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca",
            "sierpnia", "września", "października", "listopada", "grudnia")
    }

    private val ui = Handler(Looper.getMainLooper())
    private lateinit var usb: UsbHid
    private lateinit var kal: Kalendarz
    private lateinit var prefs: SharedPreferences

    private val kontrolery = ArrayList<Kontroler>()
    private var wybrany: Kontroler? = null
    private var konf: Konfiguracja? = null
    private var zmiany = false
    @Volatile private var zajety = false

    private lateinit var tytul: TextView
    private lateinit var podtytul: TextView
    private lateinit var status: TextView
    private lateinit var pasek: ProgressBar
    private lateinit var tresc: ScrollView
    private lateinit var logScroll: ScrollView
    private lateinit var logView: TextView
    private lateinit var logPrzycisk: TextView
    private val linieLogu = ArrayList<String>()

    private var pinEdit: EditText? = null
    private var pinId: String? = null
    private var dzienPlanu = 0
    private var kontenerPlanu: LinearLayout? = null
    private var banerZmian: TextView? = null
    private var przyciskWyslij: Button? = null
    private val zwiniete = HashMap<String, Boolean>()

    private val dp: Float get() = resources.displayMetrics.density
    private fun px(v: Int) = (v * dp).toInt()

    // ====================================================================== cykl życia

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("kalendarz", Context.MODE_PRIVATE)
        AppLog.plik = File(getExternalFilesDir(null), "kalendarz_log.txt")
        AppLog.naEkran = { linia -> ui.post { dopiszLog(linia) } }
        usb = UsbHid(this)
        kal = Kalendarz(Puszka(usb)) { AppLog.i(it) }
        for (k in arrayOf("przekazniki", "swieta", "dniUzytkownika", "wiecej", "diag", "lokalizacja")) zwiniete[k] = true

        val korzen = LinearLayout(this)
        korzen.orientation = LinearLayout.VERTICAL
        korzen.setBackgroundColor(TLO)

        // pasek tytułu
        val gora = LinearLayout(this)
        gora.orientation = LinearLayout.VERTICAL
        gora.setBackgroundColor(ZIELONY)
        gora.setPadding(px(16), px(12), px(16), px(10))
        tytul = TextView(this)
        tytul.textSize = 21f
        tytul.setTextColor(Color.WHITE)
        tytul.setTypeface(null, Typeface.BOLD)
        gora.addView(tytul)
        podtytul = TextView(this)
        podtytul.textSize = 13f
        podtytul.setTextColor(Color.rgb(210, 235, 220))
        gora.addView(podtytul)
        korzen.addView(gora)

        // pasek stanu
        val wiersz = LinearLayout(this)
        wiersz.orientation = LinearLayout.HORIZONTAL
        wiersz.setGravity(Gravity.CENTER_VERTICAL)
        wiersz.setPadding(px(14), px(6), px(14), px(6))
        wiersz.setBackgroundColor(Color.WHITE)
        pasek = ProgressBar(this)
        pasek.isIndeterminate = true
        pasek.visibility = View.GONE
        wiersz.addView(pasek, LinearLayout.LayoutParams(px(22), px(22)))
        status = TextView(this)
        status.textSize = 14f
        status.setPadding(px(8), 0, 0, 0)
        wiersz.addView(status, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        korzen.addView(wiersz)

        tresc = ScrollView(this)
        korzen.addView(tresc, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        // log – zwinięty
        logPrzycisk = TextView(this)
        logPrzycisk.textSize = 12f
        logPrzycisk.setTextColor(SZARY)
        logPrzycisk.setPadding(px(14), px(6), px(14), px(6))
        logPrzycisk.setBackgroundColor(Color.rgb(228, 231, 229))
        korzen.addView(logPrzycisk)
        logScroll = ScrollView(this)
        logView = TextView(this)
        logView.textSize = 11f
        logView.typeface = Typeface.MONOSPACE
        logView.setTextColor(Color.DKGRAY)
        logView.setPadding(px(10), px(4), px(10), px(4))
        logScroll.addView(logView)
        logScroll.setBackgroundColor(Color.rgb(236, 238, 237))
        logScroll.visibility = View.GONE
        korzen.addView(logScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(150)))
        logPrzycisk.setOnClickListener {
            logScroll.visibility = if (logScroll.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            odswiezLogPrzycisk()
            logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
        }
        logView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) } }
        odswiezLogPrzycisk()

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
        if (zajety) return
        if (wybrany == null) { super.onBackPressed(); return }
        if (zmiany) {
            potwierdz("Niewysłane zmiany", "Masz zmiany, których nie wysłano do kontrolera. Wyjść i je porzucić?", "Porzuć") { wrocDoListy() }
        } else wrocDoListy()
    }

    private fun wrocDoListy() { wybrany = null; konf = null; zmiany = false; pokazGlowny() }

    // ====================================================================== styl

    private fun tlo(kolor: Int, ramka: Int = 0, promien: Int = 12): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(kolor)
        g.setCornerRadius(px(promien).toFloat())
        if (ramka != 0) g.setStroke(px(1), ramka)
        return g
    }

    private fun lp(gora: Int = 0, dol: Int = 0): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(0, px(gora), 0, px(dol))
        return p
    }

    private fun karta(): LinearLayout {
        val k = LinearLayout(this)
        k.orientation = LinearLayout.VERTICAL
        k.background = tlo(Color.WHITE, RAMKA)
        k.setPadding(px(14), px(10), px(14), px(12))
        return k
    }

    private fun dodajKarte(rodzic: LinearLayout, k: View) {
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        p.setMargins(px(10), px(6), px(10), px(6))
        rodzic.addView(k, p)
    }

    /** Karta z nagłówkiem; zwijana, jeśli podano klucz. Zwraca kontener na treść. */
    private fun sekcja(rodzic: LinearLayout, tytulSekcji: String, klucz: String? = null, opis: String? = null): LinearLayout {
        val k = karta()
        val naglowek = LinearLayout(this)
        naglowek.orientation = LinearLayout.HORIZONTAL
        naglowek.setGravity(Gravity.CENTER_VERTICAL)
        val t = TextView(this)
        t.text = tytulSekcji
        t.textSize = 17f
        t.setTypeface(null, Typeface.BOLD)
        t.setTextColor(Color.rgb(33, 33, 33))
        naglowek.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val strzalka = TextView(this)
        strzalka.textSize = 16f
        strzalka.setTextColor(SZARY)
        naglowek.addView(strzalka)
        k.addView(naglowek)
        if (opis != null) {
            val o = tekst(opis, 12.5f, SZARY)
            k.addView(o)
        }
        val wnetrze = LinearLayout(this)
        wnetrze.orientation = LinearLayout.VERTICAL
        wnetrze.setPadding(0, px(6), 0, 0)
        k.addView(wnetrze)
        if (klucz != null) {
            fun ustaw() {
                val z = zwiniete[klucz] == true
                wnetrze.visibility = if (z) View.GONE else View.VISIBLE
                strzalka.text = if (z) "▼" else "▲"
            }
            ustaw()
            naglowek.setPadding(0, px(4), 0, px(4))
            naglowek.setOnClickListener { zwiniete[klucz] = zwiniete[klucz] != true; ustaw() }
        }
        dodajKarte(rodzic, k)
        return wnetrze
    }

    private fun przycisk(tekst: String, glowny: Boolean = false, kolor: Int = ZIELONY, akcja: () -> Unit): Button {
        val b = Button(this)
        b.text = tekst
        b.setAllCaps(false)
        b.textSize = 15f
        b.minHeight = px(46)
        if (glowny) {
            b.background = tlo(kolor, 0, 10)
            b.setTextColor(Color.WHITE)
            b.setTypeface(null, Typeface.BOLD)
        } else {
            b.background = tlo(Color.WHITE, kolor, 10)
            b.setTextColor(kolor)
        }
        b.setOnClickListener { akcja() }
        return b
    }

    private fun rzad(vararg widoki: View): LinearLayout {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.HORIZONTAL
        l.setGravity(Gravity.CENTER_VERTICAL)
        for (i in widoki.indices) {
            val p = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            p.setMargins(if (i == 0) 0 else px(4), px(4), if (i == widoki.size - 1) 0 else px(4), px(4))
            l.addView(widoki[i], p)
        }
        return l
    }

    private fun tekst(t: String, rozmiar: Float = 15f, kolor: Int = Color.rgb(50, 50, 50)): TextView {
        val v = TextView(this)
        v.text = t
        v.textSize = rozmiar
        v.setTextColor(kolor)
        return v
    }

    private fun etykieta(t: String): TextView {
        val v = tekst(t, 13f, SZARY)
        v.setPadding(0, px(8), 0, px(2))
        return v
    }

    private fun spinner(elementy: Array<String>, wybor: Int, zmiana: (Int) -> Unit): Spinner {
        val s = Spinner(this)
        val a = ArrayAdapter(this, android.R.layout.simple_spinner_item, elementy)
        a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        s.adapter = a
        val start = if (wybor in elementy.indices) wybor else 0
        s.setSelection(start, false)
        s.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            var ostatni = start
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (position != ostatni) { ostatni = position; zmiana(position) }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        return s
    }

    private fun liczby(od: Int, doo: Int): Array<String> = Array(doo - od + 1) { (od + it).toString() }

    private fun numberPicker(min: Int, max: Int, wartosc: Int, dwieCyfry: Boolean): NumberPicker {
        val n = NumberPicker(this)
        n.minValue = min
        n.maxValue = max
        n.value = wartosc.coerceIn(min, max)
        if (dwieCyfry) n.setFormatter { String.format(Locale.US, "%02d", it) }
        n.wrapSelectorWheel = true
        return n
    }

    private fun hhmm(g: Int, m: Int) = String.format(Locale.US, "%02d:%02d", g, m)

    private fun kolorAkcji(a: Int) = when (a) { 2 -> ZIELONY; 1 -> CZERWONY; else -> SZARY }

    private fun toast(t: String) = ui.post { Toast.makeText(this, t, Toast.LENGTH_LONG).show() }

    private fun komunikat(tytulOkna: String, tresc: String) = ui.post {
        AlertDialog.Builder(this).setTitle(tytulOkna).setMessage(tresc).setPositiveButton("OK", null).show()
    }

    private fun potwierdz(tytulOkna: String, tresc: String, tak: String = "Tak", akcja: () -> Unit) {
        AlertDialog.Builder(this).setTitle(tytulOkna).setMessage(tresc)
            .setPositiveButton(tak) { _, _ -> akcja() }
            .setNegativeButton("Anuluj", null).show()
    }

    // ====================================================================== log i status

    private fun dopiszLog(linia: String) {
        linieLogu.add(linia)
        while (linieLogu.size > 150) linieLogu.removeAt(0)
        val sb = StringBuilder()
        for (l in linieLogu) sb.append(l).append('\n')
        logView.text = sb.toString()
        odswiezLogPrzycisk()
    }

    private fun odswiezLogPrzycisk() {
        val ost = if (linieLogu.isEmpty()) "" else "   " + linieLogu[linieLogu.size - 1].substring(minOf(10, linieLogu[linieLogu.size - 1].length))
        logPrzycisk.text = (if (logScroll.visibility == View.VISIBLE) "▼ Log" else "▲ Log") + ost
        logPrzycisk.maxLines = 1
    }

    private fun ustawStatus(t: String, kolor: Int = Color.rgb(50, 50, 50)) = ui.post { status.text = t; status.setTextColor(kolor) }

    private fun statusKonfiguratora() {
        if (usb.otwarte) ustawStatus("● Konfigurator podłączony", ZIELONY)
        else ustawStatus("● Konfigurator niepodłączony – podłącz przez OTG", CZERWONY)
    }

    /** Operacja radiowa w tle; blokuje równoległe operacje. */
    private fun wTle(opis: String, blok: () -> Unit) {
        if (zajety) { toast("Trwa inna operacja…"); return }
        if (!usb.otwarte) { toast("Najpierw podłącz konfigurator (OTG)"); polaczKonfigurator(true); return }
        zajety = true
        pasek.visibility = View.VISIBLE
        status.setTextColor(Color.rgb(50, 50, 50))
        status.text = opis + "…"
        AppLog.i(opis + "…")
        Thread {
            var ok = true
            try {
                blok()
            } catch (e: BladOperacji) {
                ok = false
                AppLog.i("BŁĄD: " + e.message)
                komunikat("Nie udało się", e.message ?: "Nieznany błąd")
            } catch (e: Exception) {
                ok = false
                AppLog.i("WYJĄTEK: " + e)
                komunikat("Błąd", e.toString())
            } finally {
                zajety = false
                ui.post {
                    pasek.visibility = View.GONE
                    if (!ok) { status.text = "✕ " + opis + " – błąd"; status.setTextColor(CZERWONY) }
                    else if (status.text.toString().endsWith("…")) { status.text = "✓ " + opis + " – gotowe"; status.setTextColor(ZIELONY) }
                }
            }
        }.start()
    }

    // ====================================================================== PIN

    private fun pinDla(k: Kontroler): String = prefs.getString("pin_" + k.idTekst, null) ?: PIN_DOMYSLNY

    private fun zapamietajPin(k: Kontroler, p: String) { prefs.edit().putString("pin_" + k.idTekst, p).apply() }

    private fun pin(): String = pinEdit?.text?.toString() ?: PIN_DOMYSLNY

    // ====================================================================== konfigurator USB

    private fun polaczKonfigurator(pokazBlad: Boolean) {
        if (usb.otwarte) { statusKonfiguratora(); return }
        val d = usb.znajdz()
        if (d == null) {
            statusKonfiguratora()
            if (pokazBlad) toast("Nie wykryto konfiguratora Proxima. Sprawdź przejściówkę OTG.")
            return
        }
        if (!usb.maZgode(d)) {
            usb.poprosOZgode(d)
            ustawStatus("Zezwól na dostęp do konfiguratora…", POMARANCZ)
            Thread {
                for (i in 0 until 100) {
                    Thread.sleep(300)
                    if (usb.maZgode(d)) { ui.post { otworz(d) }; return@Thread }
                }
                ustawStatus("Brak zgody na dostęp do USB", CZERWONY)
            }.start()
            return
        }
        otworz(d)
    }

    private fun otworz(d: android.hardware.usb.UsbDevice) {
        val blad = usb.otworz(d)
        if (blad == null) AppLog.i("Konfigurator podłączony") else AppLog.i("USB: " + blad)
        if (blad == null) statusKonfiguratora() else ustawStatus("Błąd USB: " + blad, CZERWONY)
        if (wybrany == null) pokazGlowny()
    }

    // ====================================================================== ekran główny

    private fun pokazGlowny() {
        tytul.text = "Kalendarz Polowy"
        podtytul.text = "Konfiguracja kontrolerów Proxima KALENDARZ"
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.setPadding(0, px(6), 0, px(16))

        val akcje = karta()
        if (!usb.otwarte) akcje.addView(przycisk("Połącz konfigurator", false) { polaczKonfigurator(true) }, lp(0, 6))
        akcje.addView(przycisk("Szukaj kontrolerów w pobliżu", true) { szukaj() }, lp())
        akcje.addView(tekst("Szukanie trwa do ok. minuty. Stań blisko kontrolera.", 12.5f, SZARY), lp(6))
        val zatrzymaj = przycisk("Zatrzymaj szukanie", false, CZERWONY) { kal.stop = true; AppLog.i("Zatrzymywanie…") }
        akcje.addView(zatrzymaj, lp(6))
        dodajKarte(l, akcje)

        val lista = sekcja(l, "Znalezione kontrolery (${kontrolery.size})")
        if (kontrolery.isEmpty()) {
            lista.addView(tekst("Brak. Naciśnij „Szukaj kontrolerów w pobliżu”.", 14f, SZARY))
        }
        for (k in kontrolery) {
            val w = LinearLayout(this)
            w.orientation = LinearLayout.HORIZONTAL
            w.setGravity(Gravity.CENTER_VERTICAL)
            w.background = tlo(ZIELONY_JASNY, 0, 10)
            w.setPadding(px(14), px(12), px(14), px(12))
            val opis = LinearLayout(this)
            opis.orientation = LinearLayout.VERTICAL
            val n = tekst(if (k.nazwa.isEmpty()) "(bez nazwy)" else k.nazwa, 17f, Color.rgb(25, 25, 25))
            n.setTypeface(null, Typeface.BOLD)
            opis.addView(n)
            opis.addView(tekst("ID " + k.idTekst, 13f, SZARY))
            w.addView(opis, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            w.addView(tekst("›", 26f, ZIELONY))
            w.setOnClickListener { if (!zajety) { wybrany = k; konf = null; zmiany = false; dzienPlanu = 0; pokazKontroler() } }
            lista.addView(w, lp(4, 4))
        }
        if (kontrolery.isNotEmpty())
            lista.addView(przycisk("Wyczyść listę", false, SZARY) { if (!zajety) { kontrolery.clear(); pokazGlowny() } }, lp(8))

        val opcje = sekcja(l, "Diagnostyka", "diag")
        val szczeg = CheckBox(this)
        szczeg.text = "Szczegółowy log USB (do pliku)"
        szczeg.isChecked = AppLog.szczegoly
        szczeg.setOnCheckedChangeListener { _, b -> AppLog.szczegoly = b }
        opcje.addView(szczeg)
        opcje.addView(tekst("Plik: " + (AppLog.plik?.absolutePath ?: "-"), 12f, SZARY))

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
        ustawStatus("✓ Znaleziono kontrolerów: ${lista.size}", if (lista.isEmpty()) POMARANCZ else ZIELONY)
        ui.post { if (wybrany == null) pokazGlowny() }
    }

    // ====================================================================== ekran kontrolera

    private fun oznaczZmiane() {
        if (!zmiany) { zmiany = true; odswiezBaner() }
    }

    private fun odswiezBaner() {
        banerZmian?.visibility = if (zmiany) View.VISIBLE else View.GONE
        przyciskWyslij?.background = tlo(if (zmiany) POMARANCZ else ZIELONY, 0, 10)
    }

    private fun pokazKontroler() {
        val k = wybrany ?: return
        tytul.text = if (k.nazwa.isEmpty()) "(bez nazwy)" else k.nazwa
        podtytul.text = "ID " + k.idTekst + "   ·   ‹ wstecz = lista kontrolerów"
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.setPadding(0, px(6), 0, px(24))

        // --- karta główna: PIN + odczyt/wysyłka
        val gl = karta()
        val pe = EditText(this)
        pe.inputType = InputType.TYPE_CLASS_NUMBER
        pe.filters = arrayOf(InputFilter.LengthFilter(4))
        pe.textSize = 18f
        pe.setText(if (pinId == k.idTekst && pinEdit != null) pinEdit!!.text.toString() else pinDla(k))
        pinId = k.idTekst
        pinEdit = pe
        val pinRzad = LinearLayout(this)
        pinRzad.orientation = LinearLayout.HORIZONTAL
        pinRzad.setGravity(Gravity.CENTER_VERTICAL)
        pinRzad.addView(tekst("PIN kontrolera", 15f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        pinRzad.addView(pe, LinearLayout.LayoutParams(px(100), ViewGroup.LayoutParams.WRAP_CONTENT))
        gl.addView(pinRzad)

        val baner = tekst("● Masz zmiany niewysłane do kontrolera", 14f, POMARANCZ)
        baner.setTypeface(null, Typeface.BOLD)
        baner.setPadding(0, px(6), 0, px(2))
        banerZmian = baner
        gl.addView(baner)

        val odczyt = przycisk("Odczytaj nastawy", konf == null) { odczytaj() }
        val wyslij = przycisk("Wyślij do kontrolera", true) { wyslij() }
        przyciskWyslij = wyslij
        if (konf == null) gl.addView(odczyt, lp(6))
        else gl.addView(rzad(odczyt, wyslij))
        dodajKarte(l, gl)
        odswiezBaner()

        // --- piloty
        val pil = sekcja(l, "Piloty")
        pil.addView(rzad(
            przycisk("Dodaj pilota") {
                wTle("Dodawanie pilota") {
                    kal.piloty(k, pin(), 1); zapamietajPin(k, pin())
                    komunikat("Dodawanie pilota", "Teraz wciśnij dowolny klawisz pilota, którego chcesz dodać.")
                }
            },
            przycisk("Usuń pilota") {
                wTle("Usuwanie pilota") {
                    kal.piloty(k, pin(), 2); zapamietajPin(k, pin())
                    komunikat("Usuwanie pilota", "Teraz wciśnij klawisz pilota, którego chcesz usunąć.")
                }
            }
        ))
        pil.addView(rzad(
            przycisk("Ile pilotów?") {
                wTle("Odczyt liczby pilotów") {
                    val n = kal.liczbaPilotow(k, pin()); zapamietajPin(k, pin())
                    AppLog.i("Zarejestrowanych pilotów: $n"); komunikat("Piloty", "Zarejestrowanych pilotów: $n")
                }
            },
            przycisk("Usuń wszystkie", false, CZERWONY) {
                potwierdz("Usunąć WSZYSTKIE piloty?", "Kontroler ${k.idTekst} straci wszystkie zarejestrowane piloty. Tego nie da się cofnąć.", "Usuń wszystkie") {
                    wTle("Usuwanie wszystkich pilotów") { kal.piloty(k, pin(), 4); komunikat("Piloty", "Usunięto wszystkie piloty.") }
                }
            }
        ))

        // --- edytor
        val c = konf
        if (c == null) {
            val info = karta()
            info.addView(tekst("Odczytaj nastawy, żeby zobaczyć i zmienić plan pracy, przekaźniki i dni wolne. Możesz też wczytać kopię z telefonu (niżej, „Więcej”).", 14f, SZARY))
            dodajKarte(l, info)
        } else {
            budujEdytor(l, c)
        }

        // --- więcej
        val wiecej = sekcja(l, "Więcej", "wiecej")
        wiecej.addView(rzad(
            przycisk("Data i GPS") { dataGps() },
            przycisk("Test zasięgu") {
                wTle("Test zasięgu") { kal.odezwijSie(k); AppLog.i("Kontroler odpowiada"); komunikat("Test zasięgu", "Kontroler odpowiada ✓") }
            }
        ))
        wiecej.addView(rzad(
            przycisk("Zapisz kopię") { zapiszKopie() },
            przycisk("Wczytaj kopię") { wczytajKopie() }
        ))
        wiecej.addView(przycisk("Zmień PIN kontrolera", false, POMARANCZ) { zmienPin() }, lp(4))

        tresc.removeAllViews()
        tresc.addView(l)
    }

    private fun odczytaj() {
        val k = wybrany ?: return
        val dalej = {
            wTle("Odczyt nastaw") {
                val p = pin()
                val c = kal.odczytajNastawy(k, p)
                zapamietajPin(k, p)
                AppLog.i("Odczytano nastawy: ${c.nazwa}, tryb " + (if (c.trybAstro) "astro" else "godzinowy"))
                try { File(katalogKopii(), "auto_" + nazwaPliku(k)).writeText(c.doTekstu(k.idTekst)) } catch (e: Exception) { }
                ui.post { konf = c; zmiany = false; dzienPlanu = 0; pokazKontroler() }
            }
        }
        if (zmiany) potwierdz("Odczytać ponownie?", "Niewysłane zmiany zostaną zastąpione nastawami z kontrolera.", "Odczytaj") { dalej() }
        else dalej()
    }

    private fun wyslij() {
        val k = wybrany ?: return
        val c = konf
        if (c == null) { toast("Najpierw odczytaj nastawy albo wczytaj kopię"); return }
        potwierdz("Wysłać do kontrolera?",
            "Nastawy kontrolera ${k.idTekst} zostaną nadpisane. Zegar kontrolera zostanie ustawiony na czas telefonu.\n\n(Kopia z ostatniego odczytu jest w telefonie.)", "Wyślij") {
            val doWyslania = c.kopia()
            wTle("Wysyłanie nastaw") {
                val p = pin()
                kal.zapiszNastawy(k, p, doWyslania)
                zapamietajPin(k, p)
                AppLog.i("Zapisano nastawy w kontrolerze")
                ui.post { zmiany = false; odswiezBaner(); tytul.text = k.nazwa }
                komunikat("Wysłano ✓", "Konfiguracja zapisana w kontrolerze, zegar ustawiony.")
            }
        }
    }

    private fun dataGps() {
        val k = wybrany ?: return
        wTle("Odczyt daty") {
            val d = kal.odczytajDate(k, pin())
            zapamietajPin(k, pin())
            val t = String.format(Locale.US, "Zegar kontrolera:\n%d:%02d,  %02d.%02d.%d", d.godz, d.min, d.dzien, d.mies, d.rok) +
                "\n\nGPS: " + (if (d.gps) "kontroler odbiera dane z modułu GPS ✓" else "brak danych z modułu GPS")
            AppLog.i("Data kontrolera: " + t.replace("\n", " "))
            komunikat("Data i GPS", t)
        }
    }

    private fun zmienPin() {
        val k = wybrany ?: return
        val e = EditText(this)
        e.inputType = InputType.TYPE_CLASS_NUMBER
        e.filters = arrayOf(InputFilter.LengthFilter(4))
        e.hint = "nowy PIN – 4 cyfry"
        val ramka = LinearLayout(this)
        ramka.setPadding(px(20), px(8), px(20), 0)
        ramka.addView(e, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        AlertDialog.Builder(this).setTitle("Zmiana PIN").setView(ramka)
            .setPositiveButton("Zmień") { _, _ ->
                val nowy = e.text.toString()
                wTle("Zmiana PIN") {
                    kal.zmienPin(k, pin(), nowy)
                    zapamietajPin(k, nowy)
                    AppLog.i("PIN zmieniony")
                    ui.post { pinEdit?.setText(nowy) }
                    komunikat("PIN", "PIN zmieniony na $nowy.")
                }
            }.setNegativeButton("Anuluj", null).show()
    }

    // ====================================================================== kopie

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
        val k = wybrany ?: return
        val pliki = (katalogKopii().listFiles() ?: arrayOf()).filter { it.isFile }
            .sortedWith(compareBy<File>({ !it.name.contains(k.idTekst) }, { -it.lastModified() }))
        if (pliki.isEmpty()) { toast("Brak kopii w telefonie"); return }
        val nazwy = Array(pliki.size) { pliki[it].name + (if (pliki[it].name.contains(k.idTekst)) "  ★" else "") }
        AlertDialog.Builder(this).setTitle("Wczytaj kopię (★ = ten kontroler)").setItems(nazwy) { _, i ->
            val c = Konfiguracja.zTekstu(pliki[i].readText())
            if (c == null) toast("Niepoprawny plik kopii")
            else {
                konf = c; dzienPlanu = 0; zmiany = true
                AppLog.i("Wczytano kopię " + pliki[i].name)
                pokazKontroler()
                toast("Kopia wczytana – wyślij ją do kontrolera, żeby zadziałała")
            }
        }.setNegativeButton("Anuluj", null).show()
    }

    // ====================================================================== edytor nastaw

    private fun budujEdytor(l: LinearLayout, c: Konfiguracja) {
        // --- nazwa i tryb
        val ogolne = sekcja(l, "Nazwa i tryb pracy")
        val nazwa = EditText(this)
        nazwa.setText(c.nazwa)
        nazwa.textSize = 16f
        nazwa.filters = arrayOf(InputFilter.LengthFilter(20))
        nazwa.hint = "nazwa (do 20 znaków)"
        nazwa.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val n = s?.toString() ?: ""
                if (n != c.nazwa) { c.nazwa = n; oznaczZmiane() }
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
        })
        ogolne.addView(etykieta("Nazwa"))
        ogolne.addView(nazwa)
        ogolne.addView(etykieta("Tryb pracy"))
        val tryby = RadioGroup(this)
        tryby.orientation = RadioGroup.HORIZONTAL
        val rg = RadioButton(this); rg.text = "Godzinowy"; rg.id = 1001; rg.textSize = 15f
        val ra = RadioButton(this); ra.text = "Astro (słońce)"; ra.id = 1002; ra.textSize = 15f
        tryby.addView(rg); tryby.addView(ra)
        tryby.check(if (c.trybAstro) 1002 else 1001)
        tryby.setOnCheckedChangeListener { _, id ->
            val astro = id == 1002
            if (astro != c.trybAstro) { c.trybAstro = astro; oznaczZmiane(); odswiezPlan(c) }
        }
        ogolne.addView(tryby)

        // --- plan tygodnia
        val plan = sekcja(l, "Plan tygodnia")
        val dni = LinearLayout(this)
        dni.orientation = LinearLayout.HORIZONTAL
        val przyciskiDni = ArrayList<TextView>()
        fun odswiezDni() {
            for (i in przyciskiDni.indices) {
                val v = przyciskiDni[i]
                val wyb = i == dzienPlanu
                v.background = tlo(if (wyb) ZIELONY else Color.WHITE, if (wyb) 0 else RAMKA, 8)
                v.setTextColor(if (wyb) Color.WHITE else Color.rgb(50, 50, 50))
            }
        }
        for (i in DNI_KROTKO.indices) {
            val v = TextView(this)
            v.text = DNI_KROTKO[i]
            v.textSize = 13.5f
            v.setGravity(Gravity.CENTER)
            v.setTypeface(null, Typeface.BOLD)
            v.setPadding(0, px(9), 0, px(9))
            v.setOnClickListener { dzienPlanu = i; odswiezDni(); odswiezPlan(c) }
            przyciskiDni.add(v)
            val p = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, if (i == 7) 1.7f else 1f)
            p.setMargins(px(2), 0, px(2), 0)
            dni.addView(v, p)
        }
        odswiezDni()
        plan.addView(dni)
        val kp = LinearLayout(this)
        kp.orientation = LinearLayout.VERTICAL
        kontenerPlanu = kp
        plan.addView(kp)
        odswiezPlan(c)

        // --- przekaźniki
        val prz = sekcja(l, "Przekaźniki", "przekazniki", opisPrzekaznikow(c))
        for (i in 0 until 4) {
            prz.addView(etykieta("PK" + (i + 1)))
            prz.addView(spinner(Etykiety.PRZEKAZNIK, c.przekaznik(i)) { v -> c.ustawPrzekaznik(i, v); oznaczZmiane() })
        }
        prz.addView(etykieta("Czasy T1 / T2 [sekundy]"))
        prz.addView(rzad(
            tekst("T1", 15f), spinner(liczby(0, 59), c.t1) { v -> c.t1 = v; oznaczZmiane() },
            tekst("T2", 15f), spinner(liczby(0, 59), c.t2) { v -> c.t2 = v; oznaczZmiane() }
        ))

        // --- święta
        val ileSw = (0 until 14).count { c.dzienUstawowy(it) }
        val sw = sekcja(l, "Dni ustawowo wolne ($ileSw/14)", "swieta",
            "Zaznaczone dni kontroler pracuje według planu „Wolny”.")
        sw.addView(rzad(
            przycisk("Zaznacz wszystkie", false, SZARY) { for (i in 0 until 14) c.ustawDzienUstawowy(i, true); oznaczZmiane(); pokazKontroler() },
            przycisk("Odznacz", false, SZARY) { for (i in 0 until 14) c.ustawDzienUstawowy(i, false); oznaczZmiane(); pokazKontroler() }
        ))
        for (i in 0 until 14) {
            val cb = CheckBox(this)
            cb.text = Etykiety.SWIETA[i]
            cb.textSize = 15f
            cb.isChecked = c.dzienUstawowy(i)
            cb.setOnCheckedChangeListener { _, b -> c.ustawDzienUstawowy(i, b); oznaczZmiane() }
            sw.addView(cb)
        }

        // --- dni użytkownika
        val aktywneDu = (0 until 14).filter { c.dzienUzytkownika(it).aktywny }
        val du = sekcja(l, "Własne dni wolne (${aktywneDu.size}/14)", "dniUzytkownika",
            "Dodatkowe dni (np. święto zakładowe) realizowane według planu „Wolny”.")
        if (aktywneDu.isEmpty()) du.addView(tekst("Brak.", 14f, SZARY))
        for (j in aktywneDu) {
            val d = c.dzienUzytkownika(j)
            val w = LinearLayout(this)
            w.orientation = LinearLayout.HORIZONTAL
            w.setGravity(Gravity.CENTER_VERTICAL)
            w.setPadding(px(4), px(6), 0, px(6))
            val m = if (d.miesiac in 1..12) MIESIACE_DOP[d.miesiac - 1] else "?"
            w.addView(tekst("${d.dzien} $m", 16f), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val usun = tekst("Usuń", 14f, CZERWONY)
            usun.setPadding(px(12), px(4), px(4), px(4))
            usun.setOnClickListener { c.ustawDzienUzytkownika(j, Konfiguracja.DzienUzytkownika(false, 1, 1)); oznaczZmiane(); pokazKontroler() }
            w.addView(usun)
            du.addView(w)
        }
        if (aktywneDu.size < 14) du.addView(przycisk("+ Dodaj dzień wolny") { dodajDzienWolny(c) }, lp(6))

        // --- lokalizacja
        val w = c.wspolrzedne
        val lok = sekcja(l, "Lokalizacja w kontrolerze", "lokalizacja")
        lok.addView(tekst(String.format(Locale.US, "Długość: %d° %d′\nSzerokość: %d° %d′",
            w[0].toInt() and 0xFF, w[1].toInt() and 0xFF, w[2].toInt() and 0xFF, w[3].toInt() and 0xFF), 14f))

        val wyslijDol = przycisk("Wyślij do kontrolera", true) { wyslij() }
        val p = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(54))
        p.setMargins(px(10), px(10), px(10), px(6))
        l.addView(wyslijDol, p)
    }

    private fun opisPrzekaznikow(c: Konfiguracja): String {
        val sb = StringBuilder()
        for (i in 0 until 4) {
            if (i > 0) sb.append("   ")
            sb.append("PK").append(i + 1).append(": ").append(Etykiety.PRZEKAZNIK[c.przekaznik(i)].substringBefore(" – "))
        }
        return sb.toString()
    }

    private fun dodajDzienWolny(c: Konfiguracja) {
        val j = (0 until 14).firstOrNull { !c.dzienUzytkownika(it).aktywny } ?: return
        val l = LinearLayout(this)
        l.orientation = LinearLayout.HORIZONTAL
        l.setGravity(Gravity.CENTER)
        l.setPadding(px(16), px(8), px(16), 0)
        val nd = numberPicker(1, 31, 1, false)
        val nm = numberPicker(1, 12, 1, false)
        nm.displayedValues = Etykiety.MIESIACE
        l.addView(nd)
        val odstep = View(this)
        l.addView(odstep, LinearLayout.LayoutParams(px(24), 1))
        l.addView(nm)
        AlertDialog.Builder(this).setTitle("Dodaj dzień wolny").setView(l)
            .setPositiveButton("Dodaj") { _, _ ->
                c.ustawDzienUzytkownika(j, Konfiguracja.DzienUzytkownika(true, nd.value, nm.value))
                oznaczZmiane(); pokazKontroler()
            }.setNegativeButton("Anuluj", null).show()
    }

    // ---------------------------------------------------------------------- plan dnia

    private fun odswiezPlan(c: Konfiguracja) {
        val kp = kontenerPlanu ?: return
        kp.removeAllViews()
        val d = dzienPlanu
        val tytulDnia = tekst(Etykiety.DNI[d] + (if (c.trybAstro) "  ·  tryb astro" else "  ·  tryb godzinowy"), 14f, SZARY)
        tytulDnia.setPadding(0, px(10), 0, px(4))
        kp.addView(tytulDnia)

        val maks = if (c.trybAstro) 6 else 12
        // zdarzenia aktywne, posortowane po godzinie (w pamięci zostają w swoich slotach)
        val sloty = ArrayList<Int>()
        for (n in 0 until maks) {
            val akt = if (c.trybAstro) c.zdarzenieAstro(d, n).aktywne else c.zdarzenieGodz(d, n).aktywne
            if (akt) sloty.add(n)
        }
        if (!c.trybAstro) sloty.sortWith(compareBy<Int> { c.zdarzenieGodz(d, it).godzina * 60 + c.zdarzenieGodz(d, it).minuta })

        if (sloty.isEmpty()) {
            val pusty = tekst("Brak zdarzeń w tym dniu – kontroler nic nie robi.", 14f, SZARY)
            pusty.setPadding(0, px(8), 0, px(8))
            kp.addView(pusty)
        }
        for (n in sloty) {
            val w = LinearLayout(this)
            w.orientation = LinearLayout.HORIZONTAL
            w.setGravity(Gravity.CENTER_VERTICAL)
            w.background = tlo(Color.rgb(248, 249, 248), RAMKA, 8)
            w.setPadding(px(12), px(10), px(10), px(10))
            val akcja: Int
            if (!c.trybAstro) {
                val z = c.zdarzenieGodz(d, n)
                akcja = z.akcja
                val godz = tekst(hhmm(z.godzina, z.minuta), 20f, Color.rgb(25, 25, 25))
                godz.setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                w.addView(godz, LinearLayout.LayoutParams(px(84), ViewGroup.LayoutParams.WRAP_CONTENT))
                w.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
            } else {
                val z = c.zdarzenieAstro(d, n)
                akcja = z.akcja
                w.addView(tekst(opisAstro(z), 15f, Color.rgb(25, 25, 25)), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }
            val a = tekst(Etykiety.AKCJE[akcja.coerceIn(0, 2)], 16f, kolorAkcji(akcja))
            a.setTypeface(null, Typeface.BOLD)
            a.setPadding(px(8), 0, px(8), 0)
            w.addView(a)
            w.addView(tekst("✎", 16f, SZARY))
            w.setOnClickListener { edytujZdarzenie(c, d, n, false) }
            kp.addView(w, lp(3, 3))
        }

        if (sloty.size < maks) {
            kp.addView(przycisk("+ Dodaj zdarzenie  (${sloty.size}/$maks)") {
                val wolny = (0 until maks).firstOrNull { n ->
                    if (c.trybAstro) !c.zdarzenieAstro(d, n).aktywne else !c.zdarzenieGodz(d, n).aktywne
                }
                if (wolny != null) edytujZdarzenie(c, d, wolny, true)
            }, lp(6))
        } else {
            kp.addView(tekst("Wykorzystano wszystkie $maks zdarzeń.", 12.5f, SZARY))
        }

        val poprz = if (d == 0) 7 else d - 1
        kp.addView(rzad(
            przycisk("Kopiuj z: " + DNI_KROTKO[poprz], false, SZARY) {
                potwierdz("Kopiować plan?", "Plan dnia „" + Etykiety.DNI[d] + "” zostanie zastąpiony planem „" + Etykiety.DNI[poprz] + "”.", "Kopiuj") {
                    c.kopiujDzien(poprz, d); oznaczZmiane(); odswiezPlan(c)
                }
            },
            przycisk("Ten plan na Pn–Pt", false, SZARY) {
                potwierdz("Kopiować na dni robocze?", "Plan dnia „" + Etykiety.DNI[d] + "” zastąpi plany od poniedziałku do piątku.", "Kopiuj") {
                    for (x in 0 until 5) if (x != d) c.kopiujDzien(d, x)
                    oznaczZmiane(); toast("Skopiowano na Pn–Pt")
                }
            }
        ))
    }

    private fun opisAstro(z: Konfiguracja.ZdarzenieAstro): String {
        val t = hhmm(z.godzina, z.minuta)
        return when (z.tryb) {
            0 -> "o godz. $t"
            1 -> "$t przed wschodem"
            2 -> "$t po wschodzie"
            3 -> "wschód, nie przed $t"
            4 -> "$t przed zachodem"
            5 -> "$t po zachodzie"
            6 -> "zachód, nie po $t"
            else -> t
        }
    }

    /** Okno edycji jednego zdarzenia (godzinowego albo astro). */
    private fun edytujZdarzenie(c: Konfiguracja, d: Int, n: Int, nowe: Boolean) {
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        l.setPadding(px(20), px(8), px(20), 0)

        var trybAstro: Spinner? = null
        val g0: Int; val m0: Int; val a0: Int
        if (c.trybAstro) {
            val z = c.zdarzenieAstro(d, n)
            g0 = if (nowe) 0 else z.godzina; m0 = if (nowe) 30 else z.minuta; a0 = if (nowe) 1 else z.akcja
            l.addView(etykieta("Kiedy"))
            val s = Spinner(this)
            val ad = ArrayAdapter(this, android.R.layout.simple_spinner_item, Etykiety.TRYBY_ASTRO)
            ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            s.adapter = ad
            s.setSelection(if (nowe) 5 else z.tryb.coerceIn(0, 6))
            trybAstro = s
            l.addView(s)
            l.addView(etykieta("HH:MM (godziny : minuty)"))
        } else {
            val z = c.zdarzenieGodz(d, n)
            g0 = if (nowe) 7 else z.godzina; m0 = if (nowe) 0 else z.minuta; a0 = if (nowe) 2 else z.akcja
            l.addView(etykieta("Godzina"))
        }
        val czas = LinearLayout(this)
        czas.orientation = LinearLayout.HORIZONTAL
        czas.setGravity(Gravity.CENTER)
        val ng = numberPicker(0, 23, g0, true)
        val nm = numberPicker(0, 59, m0, true)
        czas.addView(ng)
        czas.addView(tekst("  :  ", 22f))
        czas.addView(nm)
        l.addView(czas)

        l.addView(etykieta("Akcja"))
        val akcje = RadioGroup(this)
        akcje.orientation = RadioGroup.HORIZONTAL
        val kolejnosc = intArrayOf(2, 1, 0) // Otwórz, Zamknij, Odłącz
        for (a in kolejnosc) {
            val r = RadioButton(this)
            r.text = Etykiety.AKCJE[a]
            r.id = 2000 + a
            r.textSize = 15f
            r.setTextColor(kolorAkcji(a))
            akcje.addView(r)
        }
        akcje.check(2000 + a0.coerceIn(0, 2))
        l.addView(akcje)

        val b = AlertDialog.Builder(this)
            .setTitle((if (nowe) "Nowe zdarzenie – " else "Zdarzenie – ") + Etykiety.DNI[d])
            .setView(l)
            .setPositiveButton("Zapisz") { _, _ ->
                val akcja = (akcje.checkedRadioButtonId - 2000).coerceIn(0, 2)
                if (c.trybAstro) c.ustawZdarzenieAstro(d, n, Konfiguracja.ZdarzenieAstro(true, trybAstro!!.selectedItemPosition, ng.value, nm.value, akcja))
                else c.ustawZdarzenieGodz(d, n, Konfiguracja.ZdarzenieGodz(true, ng.value, nm.value, akcja))
                oznaczZmiane(); odswiezPlan(c)
            }
            .setNegativeButton("Anuluj", null)
        if (!nowe) b.setNeutralButton("Usuń") { _, _ ->
            if (c.trybAstro) c.ustawZdarzenieAstro(d, n, Konfiguracja.ZdarzenieAstro(false, 0, 0, 0, 0))
            else c.ustawZdarzenieGodz(d, n, Konfiguracja.ZdarzenieGodz(false, 0, 0, 0))
            oznaczZmiane(); odswiezPlan(c)
        }
        b.show()
    }
}
