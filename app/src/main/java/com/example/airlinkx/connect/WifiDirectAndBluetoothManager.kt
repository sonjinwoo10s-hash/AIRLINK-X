package com.example.airlinkx.connect

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.airlinkx.core.domain.DiscoveredPeer
import com.example.airlinkx.core.domain.TransportChannel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID

class WifiDirectManager(private val context: Context) {

    private val _peers = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val peers: StateFlow<List<DiscoveredPeer>> = _peers.asStateFlow()

    private val _status = MutableStateFlow("Idle")
    val status: StateFlow<String> = _status.asStateFlow()

    private var manager: WifiP2pManager? = null
    private var channel: WifiP2pManager.Channel? = null
    private var receiverRegistered = false

    private val p2pReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.action == WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION) {
                val mgr = manager ?: return
                val ch = channel ?: return
                if (!hasWifiP2pPermission()) return
                mgr.requestPeers(ch) { peerList ->
                    _peers.value = peerList.deviceList.map { dev: WifiP2pDevice ->
                        DiscoveredPeer(
                            id = "p2p_${dev.deviceAddress}",
                            displayName = dev.deviceName.ifBlank { dev.deviceAddress },
                            hostAddress = dev.deviceAddress,
                            port = 0,
                            channel = TransportChannel.WIFI_DIRECT,
                            isConnected = dev.status == WifiP2pDevice.CONNECTED
                        )
                    }
                    _status.value = "Found ${_peers.value.size} Wi-Fi Direct peer(s)"
                }
            }
        }
    }

    fun hasWifiP2pPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun startPeerScan() {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)) {
            _status.value = "Wi-Fi Direct hardware unavailable on this device. Use LAN / Browser Receiver."
            return
        }
        if (!hasWifiP2pPermission()) {
            _status.value = "Nearby Wi-Fi permission required for Wi-Fi Direct discovery."
            return
        }
        val mgr = (context.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager) ?: run {
            _status.value = "WifiP2pManager unavailable."
            return
        }
        manager = mgr
        if (channel == null) {
            channel = mgr.initialize(context, Looper.getMainLooper(), null)
        }
        if (!receiverRegistered) {
            val filter = IntentFilter(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            ContextCompat.registerReceiver(context, p2pReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
        val ch = channel ?: return
        _status.value = "Scanning Wi-Fi Direct peers..."
        mgr.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _status.value = "Wi-Fi Direct discovery active"
            }
            override fun onFailure(reason: Int) {
                _status.value = "Wi-Fi Direct scan failed (code $reason). Ensure Wi-Fi is enabled."
            }
        })
    }

    fun release() {
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(p2pReceiver) }
            receiverRegistered = false
        }
    }
}

class BluetoothTransferManager(private val context: Context) {

    companion object {
        val SPP_UUID: UUID = UUID.fromString("8a2d5c10-4f88-4e2f-a8c1-9a10b22f1001")
    }

    private val _devices = MutableStateFlow<List<DiscoveredPeer>>(emptyList())
    val devices: StateFlow<List<DiscoveredPeer>> = _devices.asStateFlow()

    private val _status = MutableStateFlow("Bluetooth idle (recommended only for pairing metadata or small files)")
    val status: StateFlow<String> = _status.asStateFlow()

    fun hasBluetoothPermissions(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH) == PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshBondedDevices() {
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = mgr?.adapter
        if (adapter == null) {
            _status.value = "Bluetooth hardware unavailable."
            return
        }
        if (!hasBluetoothPermissions()) {
            _status.value = "Bluetooth permission not granted."
            return
        }
        if (!adapter.isEnabled) {
            _status.value = "Bluetooth is turned off."
            return
        }
        val bonded = adapter.bondedDevices.orEmpty().map { dev ->
            DiscoveredPeer(
                id = "bt_${dev.address}",
                displayName = dev.name ?: dev.address,
                hostAddress = dev.address,
                port = 0,
                channel = TransportChannel.BLUETOOTH
            )
        }
        _devices.value = bonded
        _status.value = "Found ${bonded.size} paired Bluetooth device(s) (low-speed fallback)"
    }

    @SuppressLint("MissingPermission")
    fun sendSmallFileOverRfcomm(macAddress: String, file: File): Result<Unit> = runCatching {
        require(hasBluetoothPermissions()) { "Bluetooth permission required" }
        require(file.length() <= 10L * 1024L * 1024L) {
            "Bluetooth RFCOMM is limited to <=10 MB in AirLink X; use LAN/Browser Receiver for large files."
        }
        val mgr = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val device = mgr.adapter.getRemoteDevice(macAddress)
        val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
        socket.use { s ->
            s.connect()
            s.outputStream.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
                out.flush()
            }
        }
    }
}
