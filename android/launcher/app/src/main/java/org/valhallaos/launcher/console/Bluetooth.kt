package org.valhallaos.launcher.console

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat

enum class Kind(val label: String) { PAD("Controle"), AUDIO("Fone ou caixa de som"), KEYS("Teclado ou mouse"), OTHER("Aparelho") }

data class Gadget(val address: String, val name: String, val kind: Kind, val paired: Boolean, val connected: Boolean)

/** A device asks to be paired and shows [code], when it has one. */
class Pairing(val name: String, val code: String?, val answer: (Boolean) -> Unit)

/**
 * Bluetooth for the launcher's own page. Only as part of Valhalla OS, which
 * gives the permissions. Call from the main thread.
 */
@SuppressLint("MissingPermission") // given by the system, see rom/package/default-permissions.xml
class Bluetooth(private val context: Context, private val onPairing: (Pairing) -> Unit) {
    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val found = linkedMapOf<String, BluetoothDevice>()

    var on by mutableStateOf(false)
        private set
    var searching by mutableStateOf(false)
        private set
    var gadgets by mutableStateOf(emptyList<Gadget>())
        private set
    var notice by mutableStateOf("")
        private set
    private var pairing: String? = null

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val device = IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND, BluetoothDevice.ACTION_NAME_CHANGED -> if (device != null) found[device.address] = device
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> if (device != null) bondChanged(device, intent)
                BluetoothDevice.ACTION_PAIRING_REQUEST -> if (device != null) asked(device, intent)
            }
            refresh()
        }

        private fun asked(device: BluetoothDevice, intent: Intent) {
            val variant = intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_VARIANT, -1)
            if (variant != BluetoothDevice.PAIRING_VARIANT_PASSKEY_CONFIRMATION && variant != CONSENT) return // Android's own box types codes
            abortBroadcast() // answered here
            val code = intent.getIntExtra(BluetoothDevice.EXTRA_PAIRING_KEY, -1).takeIf { it >= 0 && variant != CONSENT }
            // Chosen on this page a moment ago, and nothing to compare: that was the yes.
            if (code == null && device.address == pairing) device.setPairingConfirmation(true)
            else onPairing(Pairing(nameOf(device), code?.let { "%06d".format(it) }) { device.setPairingConfirmation(it) })
        }
    }

    fun start() {
        val filter = IntentFilter().apply {
            priority = IntentFilter.SYSTEM_HIGH_PRIORITY - 1
            listOf(
                BluetoothAdapter.ACTION_STATE_CHANGED, BluetoothAdapter.ACTION_DISCOVERY_STARTED, BluetoothAdapter.ACTION_DISCOVERY_FINISHED,
                BluetoothDevice.ACTION_FOUND, BluetoothDevice.ACTION_NAME_CHANGED, BluetoothDevice.ACTION_BOND_STATE_CHANGED,
                BluetoothDevice.ACTION_ACL_CONNECTED, BluetoothDevice.ACTION_ACL_DISCONNECTED, BluetoothDevice.ACTION_PAIRING_REQUEST,
            ).forEach(::addAction)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        refresh()
    }

    fun stop() {
        if (on) adapter?.cancelDiscovery()
        context.unregisterReceiver(receiver)
    }

    @Suppress("DEPRECATION") // still allowed to system apps
    fun toggle() {
        val done = if (on) adapter?.disable() else adapter?.enable()
        notice = if (done == true) "" else "O sistema não deixou mudar o Bluetooth."
        refresh()
    }

    fun search() {
        if (searching) return
        found.clear()
        notice = if (adapter?.startDiscovery() == true) "" else "Não foi possível procurar aparelhos."
        refresh()
    }

    /** Pairs, or connects what is already paired. */
    fun choose(gadget: Gadget) {
        val device = adapter?.getRemoteDevice(gadget.address) ?: return
        adapter.cancelDiscovery() // it slows down every connection
        val started = if (gadget.paired) hidden(device, if (gadget.connected) "disconnect" else "connect") != null
        else device.createBond().also { pairing = gadget.address }
        notice = when {
            !started -> "Não foi possível conectar a ${gadget.name}."
            gadget.connected -> ""
            gadget.paired -> "Conectando a ${gadget.name}…"
            else -> "Pareando com ${gadget.name}…"
        }
    }

    fun forget(gadget: Gadget) {
        adapter?.getRemoteDevice(gadget.address)?.let { hidden(it, "removeBond") }
        found.remove(gadget.address)
        refresh()
    }

    private fun bondChanged(device: BluetoothDevice, intent: Intent) {
        when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, 0)) {
            BluetoothDevice.BOND_BONDED -> {
                notice = ""
                if (device.address == pairing) hidden(device, "connect")
                pairing = null
            }
            BluetoothDevice.BOND_NONE -> if (device.address == pairing) {
                notice = "${nameOf(device)} não aceitou. Deixe-o em modo de pareamento e tente de novo."
                pairing = null
            }
        }
    }

    fun refresh() {
        on = adapter?.isEnabled == true
        if (!on) {
            found.clear()
            gadgets = emptyList()
            searching = false
            return
        }
        searching = adapter?.isDiscovering == true
        val paired = adapter?.bondedDevices.orEmpty()
        val near = found.values.filter { it.bondState != BluetoothDevice.BOND_BONDED && !it.name.isNullOrBlank() }
        gadgets = paired.map { Gadget(it.address, nameOf(it), kindOf(it), true, hidden(it, "isConnected") == true) }
            .sortedWith(compareByDescending<Gadget> { it.connected }.thenBy { it.name }) +
            near.map { Gadget(it.address, nameOf(it), kindOf(it), paired = false, connected = false) }
        if (gadgets.any { it.connected && notice == "Conectando a ${it.name}…" }) notice = ""
    }

    private fun nameOf(device: BluetoothDevice) = device.alias?.ifBlank { null } ?: device.name?.ifBlank { null } ?: device.address

    private fun kindOf(device: BluetoothDevice): Kind {
        val type = device.bluetoothClass ?: return Kind.OTHER
        return when (type.majorDeviceClass) {
            BluetoothClass.Device.Major.AUDIO_VIDEO -> Kind.AUDIO
            // Joystick and gamepad are the low bits of a peripheral; keyboard and pointer the high ones.
            BluetoothClass.Device.Major.PERIPHERAL -> if (type.deviceClass and 0x3C in 0x04..0x08) Kind.PAD else Kind.KEYS
            else -> Kind.OTHER
        }
    }

    /** System calls outside the public SDK, open to this app by rom/package/sysconfig.xml; null when refused. */
    private fun hidden(device: BluetoothDevice, name: String): Any? =
        runCatching { BluetoothDevice::class.java.getMethod(name).invoke(device) }.getOrNull()

    private companion object {
        const val CONSENT = 3 // BluetoothDevice.PAIRING_VARIANT_CONSENT
    }
}
