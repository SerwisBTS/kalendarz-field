package pl.bts.kalendarz

import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Log na ekranie + w pliku Android/data/pl.bts.kalendarz/files/kalendarz_log.txt */
object AppLog {
    var plik: File? = null
    var szczegoly = false
    var naEkran: ((String) -> Unit)? = null
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val fmtPlik = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun i(msg: String) {
        zapisz(msg)
        naEkran?.invoke(fmt.format(Date()) + "  " + msg)
    }

    /** Tylko do pliku (szczegóły techniczne). */
    fun d(msg: String) = zapisz(msg)

    @Synchronized
    private fun zapisz(msg: String) {
        val f = plik ?: return
        try {
            if (f.length() > 2_000_000) f.delete()
            FileWriter(f, true).use { it.write(fmtPlik.format(Date()) + "  " + msg + "\n") }
        } catch (e: Exception) { }
    }
}
