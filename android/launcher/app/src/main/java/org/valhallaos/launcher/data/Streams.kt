package org.valhallaos.launcher.data

import android.content.Context
import android.net.wifi.WifiManager
import org.valhallaos.launcher.model.LibraryItem
import org.valhallaos.launcher.model.PowerChoice
import org.valhallaos.launcher.model.PowerProfile

/**
 * Apps that show a game running on another machine. The chip only plays a video
 * here, so what counts is the wait: the screen at 120 Hz, sound without the
 * equalizer and Wi-Fi that does not doze.
 */
object Streams {
    internal val PACKAGES = setOf(
        "psplay.grill.com", "com.playstation.remoteplay", "com.metallic.chiaki", // PlayStation
        "com.limelight", "com.limelight.noir", "com.valvesoftware.steamlink", // a PC at home
        "com.nvidia.geforcenow", "com.microsoft.xcloud", "com.gamepass", // over the internet
    )

    fun isStream(item: LibraryItem): Boolean = item.packageName in PACKAGES

    /** Unless the person chose another mode for that app. */
    val MODE = PowerChoice(PowerProfile.BALANCED, 120)

    /** What to tell before a stream opens; null when the Wi-Fi is good or not in use. */
    @Suppress("DEPRECATION") // the replacement answers later, through a callback
    fun wifiWarning(context: Context): String? {
        val wifi = context.getSystemService(WifiManager::class.java) ?: return null
        val now = wifi.takeIf { it.isWifiEnabled }?.connectionInfo ?: return null
        return warningFor(now.frequency, now.linkSpeed, now.rssi)
    }

    internal fun warningFor(mhz: Int, mbps: Int, dbm: Int): String? = when {
        mhz <= 0 || mbps <= 0 -> null // not connected
        mhz < 3_000 -> "Wi-Fi em 2,4 GHz, a $mbps Mbps: o jogo pode atrasar ou engasgar. Prefira uma rede de 5 GHz."
        dbm < WEAK_DBM -> "Sinal de Wi-Fi fraco: o jogo pode atrasar ou engasgar. Chegue mais perto do roteador."
        else -> null
    }

    private const val WEAK_DBM = -70
}
