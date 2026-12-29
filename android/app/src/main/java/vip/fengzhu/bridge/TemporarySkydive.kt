package vip.fengzhu.bridge

import android.content.Context
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import org.json.JSONObject

internal fun unpackSkyImage(result: JSONObject?, frame: JSONObject, decrypt: (String, String, String) -> ByteArray) {
    if (result == null || !result.optBoolean("binaryJpeg")) return
    val blob = frame.getString("blob")
    check(blob.length <= 360032) { "The shared image is too large." }
    result.put("jpegBytes", decrypt(frame.getString("id"), frame.getString("blobNonce"), blob))
}

internal fun checkSkyOffer(offer: JSONObject) {
    check(offer.opt("skyPreview") == true) { "Update the Windows connector and generate a new temporary code." }
    check(!offer.optBoolean("stun") && !offer.getString("sdp").contains(" typ srflx")) { "Temporary sharing requires a local network." }
    check(offer.getString("pcId").isNotBlank()) { "The code does not identify a PC." }
}

// A one-shot peer belongs to the dialog. Never use the account transport,
// identity, caches or saved direct pairing, even when the handshake fails.
internal class TemporarySkydive(
    private val context: Context,
    private val crypto: CryptoStore,
    private val payload: String,
) {
    private val inbox = Channel<String>(16)
    private val reader = CoroutineScope(Dispatchers.IO)
    private val replies = ConcurrentHashMap<String, CompletableDeferred<JSONObject>>()
    private val device = UUID.randomUUID().toString()
    @Volatile private var received = false
    @Volatile private var failed = false
    private var peer: DirectPeer? = null
    private lateinit var key: ByteArray
    private lateinit var nonce: String

    fun link() = SkydiveLink(release = {
        reader.cancel()
        inbox.cancel()
        peer?.close()
        peer = null
    }) { request ->
        if (peer == null) open()
        val id = UUID.randomUUID().toString()
        val reply = CompletableDeferred<JSONObject>()
        replies[id] = reply
        val value = try {
            check(!failed) { "Temporary connection lost." }
            send("direct.skydive", request.put("nonce", nonce).put("requestId", id), id)
            reply.await()
        } finally { replies.remove(id) }
        check(value.optBoolean("ok")) { value.optString("error", "The PC stopped sharing.").take(120) }
        value.getJSONObject("result")
    }

    private suspend fun open() {
        val offer = DirectQr.decode(payload)
        checkSkyOffer(offer)
        key = CryptoStore.unb64(offer.getString("key"))
        val name = "khLink · Temporary preview"
        val connection = DirectPeer(context, { raw ->
            received = true
            if (inbox.trySend(raw).isFailure) inbox.close(IllegalStateException("Unexpected response from the PC."))
        }, {
            runCatching {
                send("direct.hello", JSONObject().put("id", offer.getString("id"))
                    .put("deviceId", device).put("name", name).put("previewOnly", true))
            }.onFailure { inbox.close(it) }
        }, { failed = true; inbox.close(IllegalStateException("Temporary connection lost. Check that both devices are on the same network.")) })
        peer = connection
        val sdp = connection.answer(offer)
        try {
            DirectSignaling.submit(offer, DirectQr.answer(offer, device, name, sdp), crypto, previewOnly = true) { failed && !received }
        } catch (timeout: java.net.SocketTimeoutException) {
            // A valid welcome can still arrive if the last UDP acknowledgement was lost.
            check(received) { "Could not connect. Check that both devices are on the same network." }
        }
        val welcome = read("direct.welcome")
        check(welcome.getString("pcId") == offer.getString("pcId") && welcome.opt("previewOnly") == true) {
            "The PC did not confirm temporary sharing. Disconnected."
        }
        nonce = welcome.getString("skyNonce").also { check(it.isNotBlank()) }
        // Voice acknowledgements can arrive before a pending JPEG.
        reader.launch {
            try {
                while (true) {
                    val result = read("direct.response")
                    replies[result.getString("requestId")]?.complete(result)
                }
            } catch (e: Exception) {
                failed = true
                replies.values.forEach { it.completeExceptionally(e) }
            }
        }
    }

    private fun send(kind: String, value: JSONObject, id: String = UUID.randomUUID().toString()) {
        val encrypted = crypto.encryptWithKey(key, kind, null, id, value)
        val raw = JSONObject().put("id", id).put("kind", kind)
            .put("nonce", encrypted.first).put("ciphertext", encrypted.second)
        check(peer?.send(raw.toString()) == true) { "Temporary connection closed." }
    }

    private suspend fun read(kind: String): JSONObject {
        val frame = JSONObject(inbox.receive())
        check(frame.getString("kind") == kind && frame.getString("targetDeviceId") == device) { "Unexpected response on the sharing channel." }
        val value = crypto.decryptWithKey(key, kind, null, frame.getString("id"), frame.getString("nonce"), frame.getString("ciphertext"))
        unpackSkyImage(value.optJSONObject("result"), frame) { id, blobNonce, blob ->
            crypto.decryptBlobWithKey(key, id, blobNonce, blob)
        }
        return value
    }
}
