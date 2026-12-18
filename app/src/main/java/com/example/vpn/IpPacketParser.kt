package com.example.vpn

import java.net.InetAddress
import java.nio.ByteBuffer

object IpPacketParser {
    const val PROTO_TCP = 6
    const val PROTO_UDP = 17

    const val TCP_FIN = 0x01
    const val TCP_SYN = 0x02
    const val TCP_RST = 0x04
    const val TCP_PSH = 0x08
    const val TCP_ACK = 0x10

    data class ParsedIpPacket(
        val version: Int,
        val ihlBytes: Int,
        val totalLength: Int,
        val protocol: Int,
        val srcIpBytes: ByteArray,
        val dstIpBytes: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val tcpSeq: Long,
        val tcpAck: Long,
        val tcpFlags: Int,
        val payloadOffset: Int,
        val payloadLength: Int,
    ) {
        val srcAddress: InetAddress
            get() = InetAddress.getByAddress(srcIpBytes)

        val dstAddress: InetAddress
            get() = InetAddress.getByAddress(dstIpBytes)

        val dstIpString: String
            get() = "${dstIpBytes[0].toInt() and 0xFF}.${dstIpBytes[1].toInt() and 0xFF}.${dstIpBytes[2].toInt() and 0xFF}.${dstIpBytes[3].toInt() and 0xFF}"
    }

    fun parse(buffer: ByteArray, length: Int): ParsedIpPacket? {
        if (length < 20) return null
        val version = (buffer[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null

        val ihlBytes = (buffer[0].toInt() and 0x0F) * 4
        if (ihlBytes < 20 || length < ihlBytes) return null

        val totalLength = ((buffer[2].toInt() and 0xFF) shl 8) or (buffer[3].toInt() and 0xFF)
        if (totalLength < ihlBytes || totalLength > length) return null

        val protocol = buffer[9].toInt() and 0xFF
        val srcIp = buffer.copyOfRange(12, 16)
        val dstIp = buffer.copyOfRange(16, 20)

        return when (protocol) {
            PROTO_UDP -> {
                if (totalLength < ihlBytes + 8) return null
                val srcPort = readUShort(buffer, ihlBytes)
                val dstPort = readUShort(buffer, ihlBytes + 2)
                val payloadOffset = ihlBytes + 8
                val payloadLength = (totalLength - payloadOffset).coerceAtLeast(0)
                ParsedIpPacket(
                    version = version,
                    ihlBytes = ihlBytes,
                    totalLength = totalLength,
                    protocol = protocol,
                    srcIpBytes = srcIp,
                    dstIpBytes = dstIp,
                    srcPort = srcPort,
                    dstPort = dstPort,
                    tcpSeq = 0L,
                    tcpAck = 0L,
                    tcpFlags = 0,
                    payloadOffset = payloadOffset,
                    payloadLength = payloadLength,
                )
            }
            PROTO_TCP -> {
                if (totalLength < ihlBytes + 20) return null
                val srcPort = readUShort(buffer, ihlBytes)
                val dstPort = readUShort(buffer, ihlBytes + 2)
                val tcpSeq = readUInt(buffer, ihlBytes + 4)
                val tcpAck = readUInt(buffer, ihlBytes + 8)
                val dataOffsetBytes = ((buffer[ihlBytes + 12].toInt() ushr 4) and 0x0F) * 4
                if (dataOffsetBytes < 20 || totalLength < ihlBytes + dataOffsetBytes) return null
                val tcpFlags = buffer[ihlBytes + 13].toInt() and 0x3F
                val payloadOffset = ihlBytes + dataOffsetBytes
                val payloadLength = (totalLength - payloadOffset).coerceAtLeast(0)
                ParsedIpPacket(
                    version = version,
                    ihlBytes = ihlBytes,
                    totalLength = totalLength,
                    protocol = protocol,
                    srcIpBytes = srcIp,
                    dstIpBytes = dstIp,
                    srcPort = srcPort,
                    dstPort = dstPort,
                    tcpSeq = tcpSeq,
                    tcpAck = tcpAck,
                    tcpFlags = tcpFlags,
                    payloadOffset = payloadOffset,
                    payloadLength = payloadLength,
                )
            }
            else -> null
        }
    }

    fun buildUdpResponse(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray,
        payloadLength: Int,
    ): ByteArray {
        val totalLength = 20 + 8 + payloadLength
        val out = ByteArray(totalLength)
        writeIpv4Header(out, totalLength, PROTO_UDP, srcIp, dstIp)

        val udpLen = 8 + payloadLength
        writeUShort(out, 20, srcPort)
        writeUShort(out, 22, dstPort)
        writeUShort(out, 24, udpLen)
        writeUShort(out, 26, 0)
        if (payloadLength > 0) {
            System.arraycopy(payload, 0, out, 28, payloadLength)
        }
        val udpChecksum = computeTransportChecksum(srcIp, dstIp, PROTO_UDP, out, 20, udpLen)
        writeUShort(out, 26, if (udpChecksum == 0) 0xFFFF else udpChecksum)
        return out
    }

    fun buildTcpPacket(
        srcIp: ByteArray,
        dstIp: ByteArray,
        srcPort: Int,
        dstPort: Int,
        seqNum: Long,
        ackNum: Long,
        flags: Int,
        windowSize: Int = 65535,
        payload: ByteArray? = null,
        payloadLength: Int = 0,
    ): ByteArray {
        val totalLength = 20 + 20 + payloadLength
        val out = ByteArray(totalLength)
        writeIpv4Header(out, totalLength, PROTO_TCP, srcIp, dstIp)

        writeUShort(out, 20, srcPort)
        writeUShort(out, 22, dstPort)
        writeUInt(out, 24, seqNum)
        writeUInt(out, 28, ackNum)
        out[32] = (5 shl 4).toByte() // 20-byte TCP header
        out[33] = (flags and 0x3F).toByte()
        writeUShort(out, 34, windowSize)
        writeUShort(out, 36, 0) // checksum placeholder
        writeUShort(out, 38, 0) // urgent pointer
        if (payload != null && payloadLength > 0) {
            System.arraycopy(payload, 0, out, 40, payloadLength)
        }
        val tcpLen = 20 + payloadLength
        val tcpChecksum = computeTransportChecksum(srcIp, dstIp, PROTO_TCP, out, 20, tcpLen)
        writeUShort(out, 36, tcpChecksum)
        return out
    }

    fun buildTcpRstReply(packet: ParsedIpPacket): ByteArray {
        val seq = if ((packet.tcpFlags and TCP_ACK) != 0) packet.tcpAck else 0L
        val ack = (packet.tcpSeq + packet.payloadLength + if ((packet.tcpFlags and TCP_SYN) != 0) 1L else 0L) and 0xFFFFFFFFL
        val flags = if ((packet.tcpFlags and TCP_ACK) != 0) TCP_RST else (TCP_RST or TCP_ACK)
        return buildTcpPacket(
            srcIp = packet.dstIpBytes,
            dstIp = packet.srcIpBytes,
            srcPort = packet.dstPort,
            dstPort = packet.srcPort,
            seqNum = seq,
            ackNum = ack,
            flags = flags,
            windowSize = 0,
        )
    }

    private fun writeIpv4Header(
        out: ByteArray,
        totalLength: Int,
        protocol: Int,
        srcIp: ByteArray,
        dstIp: ByteArray,
    ) {
        out[0] = 0x45.toByte() // IPv4, IHL=5 (20 bytes)
        out[1] = 0
        writeUShort(out, 2, totalLength)
        writeUShort(out, 4, (System.nanoTime() and 0xFFFF).toInt())
        writeUShort(out, 6, 0x4000) // Don't fragment
        out[8] = 64.toByte() // TTL
        out[9] = protocol.toByte()
        writeUShort(out, 10, 0)
        System.arraycopy(srcIp, 0, out, 12, 4)
        System.arraycopy(dstIp, 0, out, 16, 4)
        val ipChecksum = onesComplementChecksum(out, 0, 20)
        writeUShort(out, 10, ipChecksum)
    }

    private fun computeTransportChecksum(
        srcIp: ByteArray,
        dstIp: ByteArray,
        protocol: Int,
        packet: ByteArray,
        transportOffset: Int,
        transportLength: Int,
    ): Int {
        var sum = 0L
        sum += ((srcIp[0].toInt() and 0xFF) shl 8) or (srcIp[1].toInt() and 0xFF)
        sum += ((srcIp[2].toInt() and 0xFF) shl 8) or (srcIp[3].toInt() and 0xFF)
        sum += ((dstIp[0].toInt() and 0xFF) shl 8) or (dstIp[1].toInt() and 0xFF)
        sum += ((dstIp[2].toInt() and 0xFF) shl 8) or (dstIp[3].toInt() and 0xFF)
        sum += protocol.toLong()
        sum += transportLength.toLong()

        var i = 0
        while (i + 1 < transportLength) {
            val hi = packet[transportOffset + i].toInt() and 0xFF
            val lo = packet[transportOffset + i + 1].toInt() and 0xFF
            sum += ((hi shl 8) or lo).toLong()
            i += 2
        }
        if (i < transportLength) {
            val hi = packet[transportOffset + i].toInt() and 0xFF
            sum += (hi shl 8).toLong()
        }

        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFFL).toInt()
    }

    private fun onesComplementChecksum(data: ByteArray, offset: Int, length: Int): Int {
        var sum = 0L
        var i = offset
        val end = offset + length
        while (i + 1 < end) {
            val hi = data[i].toInt() and 0xFF
            val lo = data[i + 1].toInt() and 0xFF
            sum += ((hi shl 8) or lo).toLong()
            i += 2
        }
        if (i < end) {
            sum += ((data[i].toInt() and 0xFF) shl 8).toLong()
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFFL) + (sum ushr 16)
        }
        return (sum.inv() and 0xFFFFL).toInt()
    }

    private fun readUShort(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)

    private fun readUInt(buf: ByteArray, offset: Int): Long =
        ((buf[offset].toLong() and 0xFFL) shl 24) or
            ((buf[offset + 1].toLong() and 0xFFL) shl 16) or
            ((buf[offset + 2].toLong() and 0xFFL) shl 8) or
            (buf[offset + 3].toLong() and 0xFFL)

    private fun writeUShort(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 1] = (value and 0xFF).toByte()
    }

    private fun writeUInt(buf: ByteArray, offset: Int, value: Long) {
        buf[offset] = ((value ushr 24) and 0xFFL).toByte()
        buf[offset + 1] = ((value ushr 16) and 0xFFL).toByte()
        buf[offset + 2] = ((value ushr 8) and 0xFFL).toByte()
        buf[offset + 3] = (value and 0xFFL).toByte()
    }

    fun copyPayload(buffer: ByteArray, packet: ParsedIpPacket): ByteArray {
        return if (packet.payloadLength > 0) {
            buffer.copyOfRange(packet.payloadOffset, packet.payloadOffset + packet.payloadLength)
        } else {
            ByteArray(0)
        }
    }

    fun writeBufferToStream(out: ByteBuffer, data: ByteArray) {
        out.clear()
        out.put(data)
        out.flip()
    }
}
