package com.example.vpn

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.Process
import com.example.data.NetworkMode
import com.example.data.TrafficEventEntity
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.DatagramChannel
import java.nio.channels.SelectionKey
import java.nio.channels.Selector
import java.nio.channels.SocketChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class TunPacketForwarder(
    private val vpnService: VpnService,
    private val tunFd: ParcelFileDescriptor,
    private val capturedTargets: List<CapturedAppTarget>,
    private val cellularNetwork: Network?,
    private val onEvent: (TrafficEventEntity) -> Unit,
) {
    private val running = AtomicBoolean(true)
    private val connectivityManager =
        vpnService.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val packageManager: PackageManager = vpnService.packageManager

    private val targetsByPackage = capturedTargets.associateBy { it.packageName }
    private val lastLogTimestamps = ConcurrentHashMap<String, Long>()

    private data class SessionKey(
        val protocol: Int,
        val srcPort: Int,
        val dstIp: String,
        val dstPort: Int,
    )

    private data class UdpSession(
        val key: SessionKey,
        val channel: DatagramChannel,
        val srcIp: ByteArray,
        val dstIpBytes: ByteArray,
        val target: CapturedAppTarget,
        var lastActiveMs: Long = System.currentTimeMillis(),
    )

    private data class TcpSession(
        val key: SessionKey,
        val channel: SocketChannel,
        val srcIp: ByteArray,
        val dstIpBytes: ByteArray,
        val target: CapturedAppTarget,
        var mySeq: Long,
        var clientAck: Long,
        var connected: Boolean = false,
        var closed: Boolean = false,
        var lastActiveMs: Long = System.currentTimeMillis(),
    )

    private val udpSessions = ConcurrentHashMap<SessionKey, UdpSession>()
    private val tcpSessions = ConcurrentHashMap<SessionKey, TcpSession>()
    private val selector: Selector = Selector.open()
    private val tunOutputLock = Any()

    private var readerThread: Thread? = null
    private var selectorThread: Thread? = null
    private var tunOut: FileOutputStream? = null

    fun start() {
        val fd = tunFd.fileDescriptor
        val tunIn = FileInputStream(fd)
        val out = FileOutputStream(fd)
        tunOut = out

        selectorThread = Thread({
            runSelectorLoop(out)
        }, "NetSwitch-Selector").apply { start() }

        readerThread = Thread({
            runTunReaderLoop(tunIn, out)
        }, "NetSwitch-TunReader").apply { start() }
    }

    fun stop() {
        running.set(false)
        runCatching { selector.wakeup() }
        udpSessions.values.forEach { runCatching { it.channel.close() } }
        tcpSessions.values.forEach { runCatching { it.channel.close() } }
        udpSessions.clear()
        tcpSessions.clear()
        runCatching { selector.close() }
        readerThread?.interrupt()
        selectorThread?.interrupt()
    }

    private fun runTunReaderLoop(tunIn: FileInputStream, tunOut: FileOutputStream) {
        val packetBuffer = ByteArray(32767)
        while (running.get()) {
            val readLen = try {
                tunIn.read(packetBuffer)
            } catch (_: Exception) {
                break
            }
            if (readLen < 0) break
            if (readLen == 0) continue

            val parsed = IpPacketParser.parse(packetBuffer, readLen) ?: continue
            val target = resolveAppTarget(parsed) ?: continue

            when (target.disposition) {
                CaptureDisposition.BLOCK_OFFLINE,
                CaptureDisposition.BLOCK_WRONG_NETWORK,
                -> {
                    handleBlockedPacket(parsed, target, tunOut)
                }
                CaptureDisposition.FORWARD_CELLULAR -> {
                    val cellNet = cellularNetwork
                    if (cellNet == null) {
                        handleBlockedPacket(parsed, target, tunOut)
                    } else {
                        forwardOverCellular(packetBuffer, parsed, target, cellNet, tunOut)
                    }
                }
            }
        }
    }

    private fun handleBlockedPacket(
        packet: IpPacketParser.ParsedIpPacket,
        target: CapturedAppTarget,
        tunOut: FileOutputStream,
    ) {
        VpnStatusManager.incrementBlockedPacket()
        if (packet.protocol == IpPacketParser.PROTO_TCP && (packet.tcpFlags and IpPacketParser.TCP_SYN) != 0) {
            val rst = IpPacketParser.buildTcpRstReply(packet)
            writeToTun(tunOut, rst)
        }
        val action = when (target.mode) {
            NetworkMode.WIFI_ONLY -> "BLOCKED_MOBILE_LEAK"
            NetworkMode.MOBILE_ONLY -> "BLOCKED_WIFI_LEAK"
            NetworkMode.BLOCKED -> "BLOCKED_OFFLINE"
            NetworkMode.AUTO -> "BLOCKED"
        }
        emitThrottledEvent(
            target = target,
            action = action,
            protocol = if (packet.protocol == IpPacketParser.PROTO_TCP) "TCP" else "UDP",
            destination = "${packet.dstIpString}:${packet.dstPort}",
            bytes = packet.totalLength.toLong(),
        )
    }

    private fun forwardOverCellular(
        rawBuffer: ByteArray,
        packet: IpPacketParser.ParsedIpPacket,
        target: CapturedAppTarget,
        cellularNetwork: Network,
        tunOut: FileOutputStream,
    ) {
        val key = SessionKey(packet.protocol, packet.srcPort, packet.dstIpString, packet.dstPort)
        if (packet.protocol == IpPacketParser.PROTO_UDP) {
            var session = udpSessions[key]
            if (session == null) {
                session = createUdpSession(key, packet, target, cellularNetwork) ?: return
            }
            session.lastActiveMs = System.currentTimeMillis()
            val payload = IpPacketParser.copyPayload(rawBuffer, packet)
            if (payload.isNotEmpty()) {
                runCatching {
                    session.channel.write(ByteBuffer.wrap(payload))
                    VpnStatusManager.addMobileRoutedBytes(payload.size.toLong())
                    emitThrottledEvent(
                        target = target,
                        action = "ROUTED_MOBILE",
                        protocol = "UDP",
                        destination = "${packet.dstIpString}:${packet.dstPort}",
                        bytes = payload.size.toLong(),
                    )
                }
            }
        } else if (packet.protocol == IpPacketParser.PROTO_TCP) {
            handleTcpClientPacket(rawBuffer, packet, key, target, cellularNetwork, tunOut)
        }
    }

    private fun createUdpSession(
        key: SessionKey,
        packet: IpPacketParser.ParsedIpPacket,
        target: CapturedAppTarget,
        cellularNetwork: Network,
    ): UdpSession? {
        return try {
            val channel = DatagramChannel.open()
            channel.configureBlocking(false)
            vpnService.protect(channel.socket())
            cellularNetwork.bindSocket(channel.socket())
            channel.connect(InetSocketAddress(packet.dstAddress, packet.dstPort))
            val session = UdpSession(
                key = key,
                channel = channel,
                srcIp = packet.srcIpBytes,
                dstIpBytes = packet.dstIpBytes,
                target = target,
            )
            udpSessions[key] = session
            selector.wakeup()
            channel.register(selector, SelectionKey.OP_READ, session)
            session
        } catch (_: Exception) {
            null
        }
    }

    private fun handleTcpClientPacket(
        rawBuffer: ByteArray,
        packet: IpPacketParser.ParsedIpPacket,
        key: SessionKey,
        target: CapturedAppTarget,
        cellularNetwork: Network,
        tunOut: FileOutputStream,
    ) {
        if ((packet.tcpFlags and IpPacketParser.TCP_RST) != 0) {
            tcpSessions.remove(key)?.let { runCatching { it.channel.close() } }
            return
        }

        if ((packet.tcpFlags and IpPacketParser.TCP_SYN) != 0 && (packet.tcpFlags and IpPacketParser.TCP_ACK) == 0) {
            // New outbound TCP connection
            tcpSessions.remove(key)?.let { runCatching { it.channel.close() } }
            try {
                val channel = SocketChannel.open()
                channel.configureBlocking(false)
                vpnService.protect(channel.socket())
                cellularNetwork.bindSocket(channel.socket())
                val connectedImmediately = channel.connect(InetSocketAddress(packet.dstAddress, packet.dstPort))
                val initialSeq = (System.nanoTime() and 0x7FFFFFFFL)
                val session = TcpSession(
                    key = key,
                    channel = channel,
                    srcIp = packet.srcIpBytes,
                    dstIpBytes = packet.dstIpBytes,
                    target = target,
                    mySeq = initialSeq,
                    clientAck = (packet.tcpSeq + 1L) and 0xFFFFFFFFL,
                    connected = connectedImmediately,
                )
                tcpSessions[key] = session
                selector.wakeup()
                val ops = if (connectedImmediately) SelectionKey.OP_READ else SelectionKey.OP_CONNECT
                channel.register(selector, ops, session)
                if (connectedImmediately) {
                    sendTcpSynAck(session, tunOut)
                }
            } catch (_: Exception) {
                writeToTun(tunOut, IpPacketParser.buildTcpRstReply(packet))
            }
            return
        }

        val session = tcpSessions[key] ?: return
        session.lastActiveMs = System.currentTimeMillis()

        if ((packet.tcpFlags and IpPacketParser.TCP_FIN) != 0) {
            session.clientAck = (packet.tcpSeq + packet.payloadLength + 1L) and 0xFFFFFFFFL
            val ack = IpPacketParser.buildTcpPacket(
                srcIp = session.dstIpBytes,
                dstIp = session.srcIp,
                srcPort = key.dstPort,
                dstPort = key.srcPort,
                seqNum = session.mySeq,
                ackNum = session.clientAck,
                flags = IpPacketParser.TCP_FIN or IpPacketParser.TCP_ACK,
            )
            writeToTun(tunOut, ack)
            tcpSessions.remove(key)
            runCatching { session.channel.close() }
            return
        }

        if (packet.payloadLength > 0 && session.connected) {
            val payload = IpPacketParser.copyPayload(rawBuffer, packet)
            session.clientAck = (packet.tcpSeq + payload.size) and 0xFFFFFFFFL
            runCatching {
                val buf = ByteBuffer.wrap(payload)
                while (buf.hasRemaining()) {
                    session.channel.write(buf)
                }
                VpnStatusManager.addMobileRoutedBytes(payload.size.toLong())
                val ackPkt = IpPacketParser.buildTcpPacket(
                    srcIp = session.dstIpBytes,
                    dstIp = session.srcIp,
                    srcPort = key.dstPort,
                    dstPort = key.srcPort,
                    seqNum = session.mySeq,
                    ackNum = session.clientAck,
                    flags = IpPacketParser.TCP_ACK,
                )
                writeToTun(tunOut, ackPkt)
                emitThrottledEvent(
                    target = target,
                    action = "ROUTED_MOBILE",
                    protocol = "TCP",
                    destination = "${packet.dstIpString}:${packet.dstPort}",
                    bytes = payload.size.toLong(),
                )
            }.onFailure {
                tcpSessions.remove(key)
                runCatching { session.channel.close() }
                writeToTun(tunOut, IpPacketParser.buildTcpRstReply(packet))
            }
        }
    }

    private fun runSelectorLoop(tunOut: FileOutputStream) {
        val readBuf = ByteBuffer.allocate(16384)
        var lastSweepMs = System.currentTimeMillis()

        while (running.get()) {
            try {
                selector.select(500L)
                val keys = selector.selectedKeys().iterator()
                while (keys.hasNext()) {
                    val key = keys.next()
                    keys.remove()
                    if (!key.isValid) continue

                    when (val attachment = key.attachment()) {
                        is UdpSession -> {
                            if (key.isReadable) {
                                readBuf.clear()
                                val bytesRead = runCatching { attachment.channel.read(readBuf) }.getOrDefault(-1)
                                if (bytesRead > 0) {
                                    attachment.lastActiveMs = System.currentTimeMillis()
                                    val data = ByteArray(bytesRead)
                                    readBuf.flip()
                                    readBuf.get(data)
                                    VpnStatusManager.addMobileRoutedBytes(bytesRead.toLong())
                                    val resp = IpPacketParser.buildUdpResponse(
                                        srcIp = attachment.dstIpBytes,
                                        dstIp = attachment.srcIp,
                                        srcPort = attachment.key.dstPort,
                                        dstPort = attachment.key.srcPort,
                                        payload = data,
                                        payloadLength = bytesRead,
                                    )
                                    writeToTun(tunOut, resp)
                                }
                            }
                        }
                        is TcpSession -> {
                            if (key.isConnectable) {
                                val finished = runCatching { attachment.channel.finishConnect() }.getOrDefault(false)
                                if (finished) {
                                    attachment.connected = true
                                    key.interestOps(SelectionKey.OP_READ)
                                    sendTcpSynAck(attachment, tunOut)
                                } else {
                                    tcpSessions.remove(attachment.key)
                                    runCatching { attachment.channel.close() }
                                }
                            } else if (key.isReadable) {
                                readBuf.clear()
                                val bytesRead = runCatching { attachment.channel.read(readBuf) }.getOrDefault(-1)
                                if (bytesRead > 0) {
                                    attachment.lastActiveMs = System.currentTimeMillis()
                                    val data = ByteArray(bytesRead)
                                    readBuf.flip()
                                    readBuf.get(data)
                                    VpnStatusManager.addMobileRoutedBytes(bytesRead.toLong())
                                    val resp = IpPacketParser.buildTcpPacket(
                                        srcIp = attachment.dstIpBytes,
                                        dstIp = attachment.srcIp,
                                        srcPort = attachment.key.dstPort,
                                        dstPort = attachment.key.srcPort,
                                        seqNum = attachment.mySeq,
                                        ackNum = attachment.clientAck,
                                        flags = IpPacketParser.TCP_ACK or IpPacketParser.TCP_PSH,
                                        payload = data,
                                        payloadLength = bytesRead,
                                    )
                                    attachment.mySeq = (attachment.mySeq + bytesRead) and 0xFFFFFFFFL
                                    writeToTun(tunOut, resp)
                                } else if (bytesRead < 0) {
                                    val fin = IpPacketParser.buildTcpPacket(
                                        srcIp = attachment.dstIpBytes,
                                        dstIp = attachment.srcIp,
                                        srcPort = attachment.key.dstPort,
                                        dstPort = attachment.key.srcPort,
                                        seqNum = attachment.mySeq,
                                        ackNum = attachment.clientAck,
                                        flags = IpPacketParser.TCP_FIN or IpPacketParser.TCP_ACK,
                                    )
                                    writeToTun(tunOut, fin)
                                    tcpSessions.remove(attachment.key)
                                    runCatching { attachment.channel.close() }
                                }
                            }
                        }
                    }
                }

                val now = System.currentTimeMillis()
                if (now - lastSweepMs > 15_000L) {
                    lastSweepMs = now
                    sweepExpiredSessions(now)
                }
            } catch (_: Exception) {
                if (!running.get()) break
            }
        }
    }

    private fun sendTcpSynAck(session: TcpSession, tunOut: FileOutputStream) {
        val synAck = IpPacketParser.buildTcpPacket(
            srcIp = session.dstIpBytes,
            dstIp = session.srcIp,
            srcPort = session.key.dstPort,
            dstPort = session.key.srcPort,
            seqNum = session.mySeq,
            ackNum = session.clientAck,
            flags = IpPacketParser.TCP_SYN or IpPacketParser.TCP_ACK,
        )
        session.mySeq = (session.mySeq + 1L) and 0xFFFFFFFFL
        writeToTun(tunOut, synAck)
    }

    private fun sweepExpiredSessions(nowMs: Long) {
        udpSessions.entries.removeIf { (_, s) ->
            val expired = nowMs - s.lastActiveMs > 45_000L
            if (expired) runCatching { s.channel.close() }
            expired
        }
        tcpSessions.entries.removeIf { (_, s) ->
            val expired = nowMs - s.lastActiveMs > 120_000L
            if (expired) runCatching { s.channel.close() }
            expired
        }
    }

    private fun writeToTun(tunOut: FileOutputStream, data: ByteArray) {
        synchronized(tunOutputLock) {
            runCatching { tunOut.write(data) }
        }
    }

    private fun resolveAppTarget(packet: IpPacketParser.ParsedIpPacket): CapturedAppTarget? {
        if (capturedTargets.isEmpty()) return null
        if (capturedTargets.size == 1) return capturedTargets.first()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val uid = runCatching {
                connectivityManager.getConnectionOwnerUid(
                    packet.protocol,
                    InetSocketAddress(packet.srcAddress, packet.srcPort),
                    InetSocketAddress(packet.dstAddress, packet.dstPort),
                )
            }.getOrNull() ?: Process.INVALID_UID

            if (uid != Process.INVALID_UID) {
                val pkgs = packageManager.getPackagesForUid(uid)
                if (pkgs != null) {
                    for (pkg in pkgs) {
                        targetsByPackage[pkg]?.let { return it }
                    }
                }
            }
        }
        return capturedTargets.first()
    }

    private fun emitThrottledEvent(
        target: CapturedAppTarget,
        action: String,
        protocol: String,
        destination: String,
        bytes: Long,
    ) {
        val now = System.currentTimeMillis()
        val throttleKey = "${target.packageName}:$action:$destination"
        val prev = lastLogTimestamps[throttleKey] ?: 0L
        if (now - prev < 3_000L) return
        lastLogTimestamps[throttleKey] = now
        onEvent(
            TrafficEventEntity(
                packageName = target.packageName,
                appName = target.appName,
                action = action,
                protocol = protocol,
                destination = destination,
                bytes = bytes,
                timestamp = now,
            ),
        )
    }
}
