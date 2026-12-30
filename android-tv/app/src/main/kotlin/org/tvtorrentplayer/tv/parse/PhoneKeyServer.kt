package org.tvtorrentplayer.tv.parse

import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.security.SecureRandom

class PhoneKeyServer(
    val pin: String = newPin(),
    private val pageTitle: String = "API key",
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val lifetimeMs: Long = LIFETIME_MS,
    private val onSaved: (String) -> Unit = {},
) {
    @Volatile
    var acceptedKey: String? = null
        private set

    private val openedAt = nowMs()
    private var server: ServerSocket? = null

    @Volatile
    private var closed = false

    fun remainingMs(): Long = (lifetimeMs - (nowMs() - openedAt)).coerceAtLeast(0)

    fun expired(): Boolean = remainingMs() == 0L

    fun pageUrl(host: String, port: Int): String = "http://$host:$port/?pin=$pin"

    fun open(host: String): Int {
        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(host, 0))
        server = socket
        val thread = Thread({ serve(socket) }, "phone-key")
        thread.isDaemon = true
        thread.start()
        return socket.localPort
    }

    fun close() {
        closed = true
        try {
            server?.close()
        } catch (_: IOException) {
        }
    }

    internal fun reply(method: String, target: String, body: String): PhoneKeyReply {
        if (closed || expired() || acceptedKey != null) {
            return PhoneKeyReply(410, html(pageTitle, "This page is closed.", form = false))
        }
        if (method == "GET") {
            if (queryPin(target) != pin) {
                return PhoneKeyReply(403, html(pageTitle, "The code does not match.", form = false))
            }
            return PhoneKeyReply(200, formHtml(pin, pageTitle))
        }
        if (method != "POST") {
            return PhoneKeyReply(405, html(pageTitle, "This page is closed.", form = false))
        }
        val form = decodeForm(body)
        if (form["pin"] != pin) {
            return PhoneKeyReply(403, html(pageTitle, "The code does not match.", form = false))
        }
        val key = form["key"]?.trim().orEmpty()
        if (!acceptableKey(key)) {
            return PhoneKeyReply(400, formHtml(pin, pageTitle, "Paste the whole key."))
        }
        acceptedKey = key
        return PhoneKeyReply(200, html(pageTitle, "Saved on the television. You can close this tab.", form = false))
    }

    private fun serve(socket: ServerSocket) {
        socket.soTimeout = 400
        while (!closed && acceptedKey == null && !expired()) {
            val client = try {
                socket.accept()
            } catch (_: SocketTimeoutException) {
                continue
            } catch (_: IOException) {
                break
            }
            try {
                client.soTimeout = 3000
                val request = readRequest(client) ?: continue
                val answer = reply(request.method, request.target, request.body)
                writeResponse(client, answer)
                if (answer.status == 200 && request.method == "POST") {
                    val key = acceptedKey
                    if (key != null) onSaved(key)
                    break
                }
            } catch (_: IOException) {
            } finally {
                try {
                    client.close()
                } catch (_: IOException) {
                }
            }
        }
        close()
    }

    private fun readRequest(socket: Socket): PhoneKeyRequest? {
        val input = socket.getInputStream()
        val header = StringBuilder()
        while (!header.contains("\r\n\r\n")) {
            val next = input.read()
            if (next < 0) return null
            header.append(next.toChar())
            if (header.length > 8_192) return null
        }
        val head = header.toString().substringBefore("\r\n\r\n")
        val lines = head.split("\r\n")
        val requestLine = lines.firstOrNull()?.split(' ') ?: return null
        if (requestLine.size < 2) return null
        val length = lines
            .firstOrNull { line -> line.startsWith("Content-Length:", ignoreCase = true) }
            ?.substringAfter(':')
            ?.trim()
            ?.toIntOrNull()
            ?: 0
        if (length !in 0..8_192) return null
        val body = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(body, offset, length - offset)
            if (read < 0) break
            offset += read
        }
        return PhoneKeyRequest(requestLine[0], requestLine[1], body.copyOf(offset).toString(Charsets.UTF_8))
    }

    private fun writeResponse(socket: Socket, reply: PhoneKeyReply) {
        val payload = reply.body.toByteArray(Charsets.UTF_8)
        val head = buildString {
            append("HTTP/1.1 ${reply.status} ${statusText(reply.status)}\r\n")
            append("Content-Type: text/html; charset=utf-8\r\n")
            append("Content-Length: ${payload.size}\r\n")
            append("Connection: close\r\n")
            append("Cache-Control: no-store\r\n\r\n")
        }
        val out = socket.getOutputStream()
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(payload)
        out.flush()
    }

    companion object {
        const val LIFETIME_MS = 120_000L

        fun newPin(): String = "%06d".format(SecureRandom().nextInt(1_000_000))

        fun acceptableKey(key: String): Boolean {
            if (key.length !in 20..256) return false
            return key.none { it.isWhitespace() || it == '<' || it == '>' || it == '"' }
        }

        fun queryPin(target: String): String? {
            val query = target.substringAfter('?', missingDelimiterValue = "")
            return query.split('&')
                .firstOrNull { it.startsWith("pin=") }
                ?.substringAfter('=')
                ?.let { urlDecode(it) }
                ?.takeIf { it.isNotEmpty() }
        }

        fun decodeForm(body: String): Map<String, String> {
            if (body.length > 8_192) return emptyMap()
            val out = LinkedHashMap<String, String>()
            for (part in body.split('&')) {
                if (part.isEmpty()) continue
                val name = urlDecode(part.substringBefore('='))
                val value = urlDecode(part.substringAfter('=', ""))
                if (name.isNotEmpty()) out[name] = value
            }
            return out
        }

        private fun urlDecode(text: String): String {
            val bytes = ArrayList<Byte>()
            var index = 0
            while (index < text.length) {
                val ch = text[index]
                when {
                    ch == '+' -> {
                        bytes.add(' '.code.toByte())
                        index++
                    }
                    ch == '%' && index + 2 < text.length -> {
                        val value = text.substring(index + 1, index + 3).toIntOrNull(16) ?: return ""
                        bytes.add(value.toByte())
                        index += 3
                    }
                    ch == '%' -> return ""
                    else -> {
                        ch.toString().toByteArray(Charsets.UTF_8).forEach { bytes.add(it) }
                        index++
                    }
                }
            }
            return bytes.toByteArray().toString(Charsets.UTF_8)
        }

        private fun formHtml(pin: String, pageTitle: String, message: String = "Paste the key. It is saved on the television and this page closes."): String {
            val field = """<input type="hidden" name="pin" value="$pin">"""
            return html(pageTitle, message, form = true, extra = field)
        }

        private fun html(pageTitle: String, message: String, form: Boolean, extra: String = ""): String {
            val fields = if (form) {
                """
                $extra
                <input name="key" autocomplete="off" autocapitalize="off" spellcheck="false" placeholder="API key">
                <button type="submit">Save on the TV</button>
                """.trimIndent()
            } else {
                ""
            }
            val formTag = if (form) """<form method="post" action="/">$fields</form>""" else ""
            return """
                <!DOCTYPE html>
                <html><head>
                <meta charset="utf-8">
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <title>${escapeHtml(pageTitle)}</title>
                <style>
                body{font-family:sans-serif;background:#111;color:#eee;margin:24px}
                input,button{font-size:18px;width:100%;box-sizing:border-box;margin-top:12px;padding:12px}
                button{background:#e6b325;color:#111;border:0}
                </style></head><body>
                <h1>${escapeHtml(pageTitle)}</h1>
                <p>$message</p>
                $formTag
                </body></html>
            """.trimIndent()
        }

        private fun escapeHtml(text: String): String =
            text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

        private fun statusText(status: Int): String = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            403 -> "Forbidden"
            405 -> "Method Not Allowed"
            410 -> "Gone"
            else -> "OK"
        }
    }
}

internal data class PhoneKeyRequest(val method: String, val target: String, val body: String)

data class PhoneKeyReply(val status: Int, val body: String)
