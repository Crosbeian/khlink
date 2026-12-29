package vip.fengzhu.bridge

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import org.json.JSONObject

// These replies are ephemeral. They never enter the conversation queue, disk cache or retry path.
internal class AccountSkydive {
    private class Pending(val pc: String, val phone: String, val session: String, val traffic: AtomicLong) {
        val reply = CompletableDeferred<JSONObject>()
    }
    private val pending = ConcurrentHashMap<String, Pending>()

    fun link(pc: String, phone: String, current: () -> Boolean, send: (JSONObject) -> Unit): SkydiveLink {
        val session = UUID.randomUUID().toString()
        var started = false
        val traffic = AtomicLong()
        fun envelope(id: String, packet: JSONObject) = JSONObject()
            .put("action", "skydive.preview").put("requestId", id)
            .put("args", packet.put("sessionId", session).put("phoneId", phone)
                .put("pcId", pc).put("sentAt", System.currentTimeMillis()))
        return SkydiveLink(relayed = traffic, cancelOpening = {
            if (started && current()) send(envelope("sky-" + UUID.randomUUID(), JSONObject().put("op", "cancel")))
        }) { packet ->
            val id = "sky-" + UUID.randomUUID()
            val read = Pending(pc, phone, session, traffic)
            pending[id] = read
            try {
                check(current()) { "The PC connection changed. Request sharing again." }
                val request = envelope(id, packet)
                send(request)
                traffic.addAndGet(skyRelayBytes(request.toString().toByteArray().size))
                started = true
                val value = read.reply.await()
                check(current()) { "The PC connection changed. Request sharing again." }
                value
            } finally { pending.remove(id, read) }
        }
    }

    fun receive(frame: JSONObject, payload: JSONObject, decrypt: (String, String, String) -> ByteArray): Boolean {
        val id = payload.optString("requestId")
        if (!id.startsWith("sky-")) return false
        val read = pending[id] ?: return true
        if (frame.optString("sourceDeviceId") != read.pc || frame.optString("targetDeviceId") != read.phone) return true
        read.traffic.addAndGet(2L * (frame.optString("ciphertext").length + frame.optString("blob").length + 330))
        if (payload.optString("sessionId") != read.session) {
            // Old connectors return a normal unknown-command error without the session id.
            if (!payload.has("sessionId") && !payload.optBoolean("ok"))
                read.reply.completeExceptionally(IllegalStateException("Update the khLink connector on the PC, then try again."))
            return true
        }
        runCatching {
            check(payload.optBoolean("ok")) { payload.optString("error").take(120).ifBlank { "The PC ended sharing." } }
            payload.getJSONObject("result").also { unpackSkyImage(it, frame, decrypt) }
        }.onSuccess { read.reply.complete(it) }.onFailure { read.reply.completeExceptionally(it) }
        return true
    }

    fun disconnect(error: Throwable) {
        pending.values.forEach { it.reply.completeExceptionally(error) }
    }
}
