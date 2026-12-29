package org.valhallaos.launcher.console

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.ScanResult
import android.net.wifi.WifiConfiguration
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat

/** How a network is protected, as far as this page can join it. */
enum class Security { OPEN, WPA2, WPA3, OTHER }

/** One name on the list. [level]: 0 to 4. */
data class Network(val name: String, val level: Int, val security: Security, val known: Boolean, val connected: Boolean)

/**
 * Wi-Fi for the launcher's own page. Only as part of Valhalla OS: Android lets
 * nobody but system apps turn Wi-Fi on and add networks, which is also why the
 * deprecated calls below are the right ones here. Call from the main thread.
 */
@Suppress("DEPRECATION")
@SuppressLint("MissingPermission") // given by the system, see rom/package/default-permissions.xml
@RequiresApi(31)
class Wifi(private val context: Context) {
    private val manager = context.getSystemService(WifiManager::class.java)

    var on by mutableStateOf(false)
        private set
    var networks by mutableStateOf(emptyList<Network>())
        private set

    /** What the last choice led to; empty when there is nothing to say. */
    var notice by mutableStateOf("")
        private set
    private var joining: String? = null
    private var added = -1 // by this page, and not proven right yet

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getIntExtra(WifiManager.EXTRA_SUPPLICANT_ERROR, 0) == WifiManager.ERROR_AUTHENTICATING) refused()
            refresh()
        }
    }

    fun start() {
        val filter = IntentFilter().apply {
            addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
            addAction(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION)
            addAction(WifiManager.NETWORK_STATE_CHANGED_ACTION)
            addAction(WifiManager.SUPPLICANT_STATE_CHANGED_ACTION)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        refresh()
        scan()
    }

    fun stop() = context.unregisterReceiver(receiver)

    fun scan() {
        if (manager.isWifiEnabled) manager.startScan()
    }

    fun toggle() {
        notice = if (manager.setWifiEnabled(!manager.isWifiEnabled)) "" else "O sistema não deixou mudar o Wi-Fi."
        refresh()
    }

    /** [password] is needed for a protected network that is not known yet. */
    fun join(network: Network, password: String? = null) {
        val id = if (password == null && network.known) saved(network.name)?.networkId ?: -1 else add(network, password)
        if (id == -1 || !manager.enableNetwork(id, true)) {
            notice = "Não foi possível conectar a ${network.name}."
            return
        }
        joining = network.name
        notice = "Conectando a ${network.name}…"
        refresh()
    }

    fun forget(network: Network) {
        // Android lets an app remove only what it added, and lists one network once per kind of security.
        val gone = manager.configuredNetworks.orEmpty().filter { plain(it.SSID) == network.name }
            .map { it.networkId }.distinct().all(manager::removeNetwork)
        notice = if (gone) "" else "O sistema não deixou esquecer ${network.name}: ela não foi salva pelo launcher."
        refresh()
    }

    private fun add(network: Network, password: String?): Int {
        // A password typed again replaces the one that did not work.
        saved(network.name)?.let { manager.removeNetwork(it.networkId) }
        val config = WifiConfiguration().apply {
            SSID = quoted(network.name)
            when (network.security) {
                Security.WPA2 -> setSecurityParams(WifiConfiguration.SECURITY_TYPE_PSK)
                Security.WPA3 -> setSecurityParams(WifiConfiguration.SECURITY_TYPE_SAE)
                else -> setSecurityParams(WifiConfiguration.SECURITY_TYPE_OPEN)
            }
            if (password != null) preSharedKey = quoted(password)
        }
        return manager.addNetwork(config).also { added = it }
    }

    private fun refused() {
        val name = joining ?: return
        notice = "Senha errada para $name."
        if (added != -1) manager.removeNetwork(added)
        added = -1
        joining = null
    }

    fun refresh() {
        on = manager.isWifiEnabled
        if (!on) {
            networks = emptyList()
            return
        }
        val here = manager.connectionInfo?.takeIf { it.networkId != -1 }?.let(::nameOf)
        if (here != null && here == joining) {
            notice = ""
            joining = null
            added = -1
        }
        networks = listOfNetworks(
            manager.scanResults.orEmpty(), manager.configuredNetworks.orEmpty().mapNotNull { plain(it.SSID) }.toSet(), here,
        ) { manager.calculateSignalLevel(it) * 4 / manager.maxSignalLevel.coerceAtLeast(1) }
    }

    private fun saved(name: String) = manager.configuredNetworks.orEmpty().firstOrNull { plain(it.SSID) == name }
    private fun nameOf(info: WifiInfo) = plain(info.ssid).takeIf { it != WifiManager.UNKNOWN_SSID }

    companion object {
        private fun quoted(text: String) = "\"$text\""
        private fun plain(ssid: String?) = ssid?.removeSurrounding("\"")?.ifEmpty { null }

        internal fun securityOf(capabilities: String) = when {
            "EAP" in capabilities || "WEP" in capabilities || "WAPI" in capabilities -> Security.OTHER
            "PSK" in capabilities -> Security.WPA2 // also the mixed WPA2/WPA3 ones
            "SAE" in capabilities -> Security.WPA3
            else -> Security.OPEN
        }

        /** Each name once, by its strongest antenna; the connected one first, then the known ones. */
        internal fun listOfNetworks(scan: List<ScanResult>, known: Set<String>, here: String?, level: (Int) -> Int): List<Network> =
            scan.filter { !it.SSID.isNullOrEmpty() }.groupBy { it.SSID }.map { (name, antennas) ->
                val best = antennas.maxBy { it.level }
                Network(name, level(best.level), securityOf(best.capabilities.orEmpty()), name in known, name == here)
            }.sortedWith(compareByDescending<Network> { it.connected }.thenByDescending { it.known }.thenByDescending { it.level }.thenBy { it.name })
    }
}
