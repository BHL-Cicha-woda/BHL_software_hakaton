package pl.krykom.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.ParcelUuid
import pl.krykom.mesh.Link
import java.nio.ByteBuffer
import java.util.UUID

/** What the transport reports to the mesh engine. All calls happen on the mesh handler thread. */
interface TransportListener {
    fun onLinkUp(link: Link)
    fun onFrame(link: Link, frame: ByteArray)
    fun onLinkDown(link: Link)
    fun log(line: String)
    /** Current inventory digest (to decide whether a neighbour needs a sync). */
    fun digest(): Int
    fun isLinkedTo(shortHash: Int): Boolean
}

class Neighbor(val shortHash: Int) {
    var device: BluetoothDevice? = null
    var rssi = 0
    var digest = 0
    var lastSeen = 0L
    var mismatchSince = 0L
    /** (our digest, their digest) after the last finished sync; equal again = nothing new to exchange. */
    var settled: Pair<Int, Int>? = null
}

/**
 * BLE layer: every phone advertises the app service (+ short code hash and inventory digest in the
 * scan response), scans for the same service, runs a GATT server (RX write / TX notify) and connects
 * as a GATT client to neighbours whose digest differs from ours.
 */
@SuppressLint("MissingPermission")
class BleTransport(
    private val ctx: Context,
    private val handler: Handler,
    private val listener: TransportListener,
    private val myShortHash: Int,
) {
    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("6b7a1c00-4b52-594b-4f4d-000000000001")
        val RX_UUID: UUID = UUID.fromString("6b7a1c01-4b52-594b-4f4d-000000000001")
        val TX_UUID: UUID = UUID.fromString("6b7a1c02-4b52-594b-4f4d-000000000001")
        val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val MAX_LINKS = 4
        const val WANT_MTU = 247
        /** Android rejects attribute values over 512 B; Android 14+ negotiates MTU 517 whatever we request. */
        private const val MAX_ATTR_LEN = 512
        fun frameLimit(mtu: Int) = minOf(mtu - 3, MAX_ATTR_LEN)
        private const val COOLDOWN_MS = 15_000L
        private const val NEIGHBOR_TTL_MS = 60_000L
    }

    private val manager = ctx.getSystemService(BluetoothManager::class.java)
    private val adapter get() = manager.adapter
    private var server: BluetoothGattServer? = null
    private var txChar: BluetoothGattCharacteristic? = null
    private val serverMtu = HashMap<String, Int>()
    private val serverLinks = HashMap<String, ServerLink>()
    private val clientLinks = HashMap<String, ClientLink>()
    val neighbors = HashMap<Int, Neighbor>()
    private val cooldown = HashMap<Int, Long>()

    var running = false
        private set
    var status = "wyłączony"
        private set
    private var advDigest: Int? = null
    private var advPending = false
    private var scanMode = -1
    private var lastScanStart = 0L
    private var boostUntil = 0L

    // ---------------- lifecycle ----------------

    fun start() {
        if (running) return
        val a = adapter
        if (a == null || !a.isEnabled) { status = "Bluetooth wyłączony"; return }
        try {
            openServer()
            startAdvertising(listener.digest())
            startScan()
            running = true
            status = "aktywny"
            listener.log("BLE start")
        } catch (e: SecurityException) {
            status = "brak uprawnień Bluetooth"
        } catch (e: Exception) {
            status = "błąd: ${e.message}"
        }
    }

    fun stop() {
        running = false
        status = "wyłączony"
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCb) }
        runCatching { adapter?.bluetoothLeAdvertiser?.stopAdvertising(advCb) }
        clientLinks.values.toList().forEach { it.close() }
        serverLinks.values.toList().forEach { l -> runCatching { server?.cancelConnection(l.device) } }
        serverLinks.clear()
        runCatching { server?.close() }
        server = null
        advDigest = null
        scanMode = -1
    }

    /** Called periodically by the engine. */
    fun maintain() {
        if (!running) { start(); return }
        if (adapter?.isEnabled != true) { stop(); status = "Bluetooth wyłączony"; return }
        val now = System.currentTimeMillis()
        neighbors.values.removeAll { now - it.lastSeen > NEIGHBOR_TTL_MS }
        val wanted = if (now < boostUntil) ScanSettings.SCAN_MODE_BALANCED else ScanSettings.SCAN_MODE_LOW_POWER
        if (wanted != scanMode) startScan()
        updateDigest(listener.digest())
        neighbors.values.forEach(::maybeConnect)
    }

    /** More aggressive scanning for 2 minutes (SOS/ALERT traffic). */
    fun boost() {
        boostUntil = System.currentTimeMillis() + 120_000
        if (scanMode != ScanSettings.SCAN_MODE_BALANCED) startScan()
    }

    /** A new local message: try neighbours right away. */
    fun kick() {
        cooldown.clear()
        neighbors.values.forEach { it.settled = null }
        updateDigest(listener.digest())
        handler.postDelayed({ neighbors.values.forEach(::maybeConnect) }, 300)
    }

    fun neighborCount(): Int {
        val now = System.currentTimeMillis()
        return neighbors.values.count { now - it.lastSeen < NEIGHBOR_TTL_MS }
    }

    fun linkInfo(): List<String> =
        clientLinks.values.map { "→ ${it.address} MTU ${it.mtu}${if (it.ready) "" else " (łączenie)"}" } +
            serverLinks.values.map { "← ${it.address} MTU ${it.mtu}" }

    // ---------------- advertising ----------------

    private fun startAdvertising(digest: Int) {
        val adv = adapter?.bluetoothLeAdvertiser ?: run { status = "brak advertisingu BLE"; return }
        runCatching { adv.stopAdvertising(advCb) }
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_BALANCED)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
            .setConnectable(true)
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceUuid(ParcelUuid(SERVICE_UUID))
            .build()
        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceData(ParcelUuid(SERVICE_UUID), ByteBuffer.allocate(8).putInt(myShortHash).putInt(digest).array())
            .build()
        adv.startAdvertising(settings, data, scanResponse, advCb)
        advDigest = digest
    }

    private fun updateDigest(d: Int) {
        if (!running || d == advDigest || advPending) return
        advPending = true
        handler.postDelayed({ advPending = false; if (running) startAdvertising(listener.digest()) }, 1500)
    }

    private val advCb = object : AdvertiseCallback() {
        override fun onStartFailure(errorCode: Int) {
            handler.post { listener.log("Advertising błąd $errorCode") }
        }
    }

    // ---------------- scanning ----------------

    private fun startScan() {
        val scanner = adapter?.bluetoothLeScanner ?: return
        val now = System.currentTimeMillis()
        // Android blocks apps that start scanning more than 5 times in 30 s.
        if (now - lastScanStart < 7_000) {
            handler.postDelayed({ if (running) startScan() }, 7_000 - (now - lastScanStart))
            return
        }
        val mode = if (now < boostUntil) ScanSettings.SCAN_MODE_BALANCED else ScanSettings.SCAN_MODE_LOW_POWER
        runCatching { scanner.stopScan(scanCb) }
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE_UUID)).build()
        scanner.startScan(listOf(filter), ScanSettings.Builder().setScanMode(mode).build(), scanCb)
        scanMode = mode
        lastScanStart = now
    }

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val data = result.scanRecord?.getServiceData(ParcelUuid(SERVICE_UUID))
            handler.post { onScanned(result, data) }
        }

        override fun onScanFailed(errorCode: Int) {
            handler.post { listener.log("Skanowanie błąd $errorCode"); scanMode = -1 }
        }
    }

    private fun onScanned(result: ScanResult, data: ByteArray?) {
        val hash: Int
        val digest: Int
        if (data != null && data.size >= 8) {
            val b = ByteBuffer.wrap(data); hash = b.int; digest = b.int
        } else {
            hash = result.device.address.hashCode(); digest = Int.MIN_VALUE // unknown: sync anyway
        }
        if (hash == myShortHash) return
        val n = neighbors.getOrPut(hash) { Neighbor(hash).also { listener.log("Nowy sąsiad %08x".format(hash)) } }
        n.device = result.device
        n.rssi = result.rssi
        n.digest = digest
        n.lastSeen = System.currentTimeMillis()
        maybeConnect(n)
    }

    private fun maybeConnect(n: Neighbor) {
        if (!running) return
        val now = System.currentTimeMillis()
        val mine = listener.digest()
        if (n.digest == mine) { n.mismatchSince = 0; return }
        // Digests can differ for good (e.g. a low-battery phone relays nothing, rejected fakes): do not reconnect every 15 s.
        if (n.settled == (mine to n.digest)) return
        if (n.mismatchSince == 0L) n.mismatchSince = now
        if (listener.isLinkedTo(n.shortHash) || clientLinks.values.any { it.peerHash == n.shortHash }) return
        if (clientLinks.size + serverLinks.size >= MAX_LINKS) return
        if (clientLinks.values.any { !it.ready }) return // one connection attempt at a time
        if (now < (cooldown[n.shortHash] ?: 0)) return
        // Tie-break so that two phones do not connect to each other at once; fall back after 12 s.
        if (myShortHash > n.shortHash && now - n.mismatchSince < 12_000) return
        val device = n.device ?: return
        cooldown[n.shortHash] = now + COOLDOWN_MS
        ClientLink(device, n.shortHash).connect()
    }

    // ---------------- GATT server ----------------

    private fun openServer() {
        val s = manager.openGattServer(ctx, serverCb) ?: throw IllegalStateException("GATT server")
        val service = BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val rx = BluetoothGattCharacteristic(
            RX_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE,
        )
        val tx = BluetoothGattCharacteristic(TX_UUID, BluetoothGattCharacteristic.PROPERTY_NOTIFY, BluetoothGattCharacteristic.PERMISSION_READ)
        tx.addDescriptor(BluetoothGattDescriptor(CCCD_UUID, BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE))
        service.addCharacteristic(rx)
        service.addCharacteristic(tx)
        s.addService(service)
        server = s
        txChar = tx
    }

    private val serverCb = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_DISCONNECTED) handler.post {
                serverLinks.remove(device.address)?.let { listener.onLinkDown(it) }
                serverMtu.remove(device.address)
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            handler.post { serverMtu[device.address] = mtu; serverLinks[device.address]?.mtu = mtu }
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice, requestId: Int, descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?,
        ) {
            if (responseNeeded) runCatching { server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null) }
            if (descriptor.uuid == CCCD_UUID && value != null && value.isNotEmpty() && value[0].toInt() != 0) handler.post {
                if (serverLinks.containsKey(device.address)) return@post
                val link = ServerLink(device).also { it.mtu = serverMtu[device.address] ?: 23 }
                serverLinks[device.address] = link
                listener.onLinkUp(link)
            }
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?,
        ) {
            if (responseNeeded) runCatching { server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null) }
            if (characteristic.uuid != RX_UUID || value == null) return
            val copy = value.copyOf()
            handler.post { serverLinks[device.address]?.let { listener.onFrame(it, copy) } }
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            handler.post { serverLinks[device.address]?.onSent() }
        }
    }

    /** Peer connected to our GATT server; we talk back through notifications. */
    inner class ServerLink(val device: BluetoothDevice) : Link {
        override val address: String = device.address
        var mtu = 23
        override val maxFrame get() = frameLimit(mtu)
        private val queue = ArrayDeque<ByteArray>()
        private var busy = false
        private var sentAt = 0L

        override fun send(frame: ByteArray) { queue.addLast(frame); pump() }

        fun onSent() { busy = false; pump() }

        private fun pump() {
            if (busy && System.currentTimeMillis() - sentAt > 2_000) busy = false // lost callback
            if (busy) return
            val f = queue.removeFirstOrNull() ?: return
            val s = server ?: return
            val ch = txChar ?: return
            val ok = try {
                if (Build.VERSION.SDK_INT >= 33) {
                    s.notifyCharacteristicChanged(device, ch, false, f) == BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    ch.value = f
                    @Suppress("DEPRECATION")
                    s.notifyCharacteristicChanged(device, ch, false)
                }
            } catch (e: Exception) { // never let one bad link kill the mesh thread
                listener.log("Błąd wysyłki (${f.size} B): ${e.message}"); close(); return
            }
            if (ok) { busy = true; sentAt = System.currentTimeMillis(); handler.postDelayed({ pump() }, 2_100) }
            else { queue.addFirst(f); handler.postDelayed({ pump() }, 60) }
        }

        override fun close() { runCatching { server?.cancelConnection(device) } }
    }

    // ---------------- GATT client ----------------

    inner class ClientLink(private val device: BluetoothDevice, val peerHash: Int) : Link {
        override val address: String = device.address
        var mtu = 23
        override val maxFrame get() = frameLimit(mtu)
        var ready = false
        private var gatt: BluetoothGatt? = null
        private var rx: BluetoothGattCharacteristic? = null
        private val queue = ArrayDeque<ByteArray>()
        private var busy = false
        private var failures = 0
        private var closed = false

        fun connect() {
            clientLinks[address] = this
            listener.log("Łączę z %08x".format(peerHash))
            gatt = device.connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE)
            handler.postDelayed({ if (!ready && !closed) { listener.log("Timeout połączenia"); close() } }, 12_000)
        }

        private val cb = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                handler.post {
                    if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                        g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                        if (!g.requestMtu(WANT_MTU)) g.discoverServices()
                    } else {
                        if (status != BluetoothGatt.GATT_SUCCESS) listener.log("GATT status $status")
                        close()
                    }
                }
            }

            override fun onMtuChanged(g: BluetoothGatt, newMtu: Int, status: Int) {
                handler.post { if (status == BluetoothGatt.GATT_SUCCESS) mtu = newMtu; g.discoverServices() }
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                handler.post {
                    val svc = g.getService(SERVICE_UUID)
                    val tx = svc?.getCharacteristic(TX_UUID)
                    rx = svc?.getCharacteristic(RX_UUID)
                    val cccd = tx?.getDescriptor(CCCD_UUID)
                    if (tx == null || rx == null || cccd == null) { listener.log("Brak usługi KryKom"); close(); return@post }
                    g.setCharacteristicNotification(tx, true)
                    val v = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                    if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(cccd, v)
                    else { @Suppress("DEPRECATION") run { cccd.value = v; g.writeDescriptor(cccd) } }
                }
            }

            override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
                handler.post {
                    if (status != BluetoothGatt.GATT_SUCCESS) { close(); return@post }
                    ready = true
                    listener.log("Połączono z %08x, MTU %d".format(peerHash, mtu))
                    listener.onLinkUp(this@ClientLink)
                    pump()
                }
            }

            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                handler.post { busy = false; pump() }
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
                val copy = value.copyOf()
                handler.post { if (ready) listener.onFrame(this@ClientLink, copy) }
            }

            @Deprecated("API < 33")
            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
                if (Build.VERSION.SDK_INT >= 33) return
                @Suppress("DEPRECATION") val copy = c.value?.copyOf() ?: return
                handler.post { if (ready) listener.onFrame(this@ClientLink, copy) }
            }
        }

        override fun send(frame: ByteArray) { queue.addLast(frame); pump() }

        private fun pump() {
            if (!ready || busy || closed) return
            val f = queue.removeFirstOrNull() ?: return
            val g = gatt ?: return
            val c = rx ?: return
            val ok = try {
                if (Build.VERSION.SDK_INT >= 33) {
                    g.writeCharacteristic(c, f, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
                } else {
                    @Suppress("DEPRECATION")
                    c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    @Suppress("DEPRECATION")
                    c.value = f
                    @Suppress("DEPRECATION")
                    g.writeCharacteristic(c)
                }
            } catch (e: Exception) { // never let one bad link kill the mesh thread
                listener.log("Błąd wysyłki (${f.size} B): ${e.message}"); close(); return
            }
            if (ok) { busy = true; failures = 0 }
            else {
                queue.addFirst(f)
                if (++failures > 50) { listener.log("Zapis GATT nie działa – rozłączam"); close(); return }
                handler.postDelayed({ pump() }, 50)
            }
        }

        val idle get() = queue.isEmpty() && !busy

        override fun close() {
            if (closed) return
            closed = true
            clientLinks.remove(address)
            if (ready) neighbors[peerHash]?.let { it.settled = listener.digest() to it.digest }
            runCatching { gatt?.disconnect() }
            runCatching { gatt?.close() }
            if (ready) listener.onLinkDown(this)
            ready = false
        }
    }
}
