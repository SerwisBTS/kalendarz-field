package pl.bts.kalendarz

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager

/**
 * Konfigurator Proxima przez USB-OTG jako surowe HID (bez roota):
 * raporty 64 B bez bajtu Report ID, przez endpointy interrupt (albo SET_REPORT, gdy brak OUT).
 */
class UsbHid(private val ctx: Context) : Transport {

    companion object {
        const val VID = 0x04D8
        const val PID = 0x55AB
        const val AKCJA_ZGODY = "pl.bts.kalendarz.USB_ZGODA"
        private const val FLAG_MUTABLE = 0x02000000 // PendingIntent.FLAG_MUTABLE (API 31)
    }

    private val um = ctx.getSystemService(Context.USB_SERVICE) as UsbManager
    private var polaczenie: UsbDeviceConnection? = null
    private var interfejs: UsbInterface? = null
    private var epIn: UsbEndpoint? = null
    private var epOut: UsbEndpoint? = null
    private var rozmiar = 64

    val otwarte: Boolean get() = polaczenie != null

    fun znajdz(): UsbDevice? {
        for (d in um.deviceList.values) if (d.vendorId == VID && d.productId == PID) return d
        return null
    }

    fun maZgode(d: UsbDevice): Boolean = um.hasPermission(d)

    fun poprosOZgode(d: UsbDevice) {
        val pi = PendingIntent.getBroadcast(ctx, 0, Intent(AKCJA_ZGODY).setPackage(ctx.packageName), FLAG_MUTABLE)
        um.requestPermission(d, pi)
    }

    /** Zwraca null przy sukcesie albo opis błędu. */
    fun otworz(d: UsbDevice): String? {
        zamknij()
        var hid: UsbInterface? = null
        for (i in 0 until d.interfaceCount) {
            val f = d.getInterface(i)
            if (f.interfaceClass == UsbConstants.USB_CLASS_HID) { hid = f; break }
        }
        if (hid == null && d.interfaceCount > 0) hid = d.getInterface(0)
        if (hid == null) return "Urządzenie nie ma interfejsu HID"
        var inn: UsbEndpoint? = null
        var out: UsbEndpoint? = null
        for (i in 0 until hid.endpointCount) {
            val e = hid.getEndpoint(i)
            if (e.direction == UsbConstants.USB_DIR_IN && inn == null) inn = e
            if (e.direction == UsbConstants.USB_DIR_OUT && out == null) out = e
        }
        if (inn == null) return "Brak endpointu IN"
        val c = um.openDevice(d) ?: return "Nie można otworzyć urządzenia (brak zgody?)"
        if (!c.claimInterface(hid, true)) { c.close(); return "Nie można przejąć interfejsu HID" }
        polaczenie = c; interfejs = hid; epIn = inn; epOut = out
        rozmiar = maxOf(64, inn.maxPacketSize)
        AppLog.d("USB: otwarto ${d.deviceName}, iface=${hid.id}, IN=0x${Integer.toHexString(inn.address)} (${inn.maxPacketSize} B), " +
            "OUT=" + (if (out != null) "0x" + Integer.toHexString(out.address) else "brak – SET_REPORT"))
        return null
    }

    fun zamknij() {
        val c = polaczenie ?: return
        try { interfejs?.let { c.releaseInterface(it) } } catch (e: Exception) { }
        c.close()
        polaczenie = null; interfejs = null; epIn = null; epOut = null
    }

    @Synchronized
    override fun transfer(raport: ByteArray, timeoutMs: Int): ByteArray? {
        val c = polaczenie ?: return null
        val inn = epIn ?: return null
        val buf = ByteArray(64)
        System.arraycopy(raport, 0, buf, 0, minOf(64, raport.size))
        val zapisano = if (epOut != null) c.bulkTransfer(epOut, buf, 64, 1000)
        else c.controlTransfer(0x21, 0x09, 0x0200, interfejs!!.id, buf, 64, 1000)
        if (zapisano < 0) { AppLog.d("USB: błąd zapisu"); return null }
        val odp = ByteArray(rozmiar)
        val n = c.bulkTransfer(inn, odp, odp.size, timeoutMs)
        if (n <= 0) { AppLog.d("USB: brak odpowiedzi (kom. ${raport[0]})"); return null }
        if (AppLog.szczegoly) AppLog.d("TX " + Hex.z(raport) + "\nRX " + Hex.z(odp.copyOf(minOf(n, 24))))
        return odp.copyOf(n)
    }
}
