package com.yang.multiaccountswitcher.web

import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class LocalTestServer {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val executor = Executors.newCachedThreadPool()

    val port: Int
        get() = checkNotNull(serverSocket?.localPort) { "Server not started" }

    val baseUrl: String
        get() = "http://127.0.0.1:$port"

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        serverSocket = socket
        executor.execute {
            while (running.get()) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                executor.execute {
                    try {
                        handleClient(client)
                    } catch (_: Exception) {
                        // Client closed socket early (e.g. favicon cancellation or WebView destroy)
                    }
                }
            }
        }
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        executor.shutdownNow()
    }

    private fun handleClient(client: Socket) {
        client.use { socket ->
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val target = parts[1]

            var cookieHeader = ""
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
                if (line.startsWith("Cookie:", ignoreCase = true)) {
                    cookieHeader = line.substringAfter(':').trim()
                }
            }

            val path = target.substringBefore('?')
            val query = target.substringAfter('?', "")
            val params = parseQuery(query)

            val responseHeaders = mutableListOf<String>()
            val body: String

            when (path) {
                "/set" -> {
                    val value = params["val"].orEmpty()
                    responseHeaders += "Set-Cookie: account_httponly=$value; HttpOnly; Path=/"
                    responseHeaders += "Set-Cookie: account_js=$value; Path=/"
                    body = htmlPage(serverCookie = value, actionNote = "set:$value")
                }

                "/check" -> {
                    body = htmlPage(serverCookie = cookieHeader, actionNote = "check")
                }

                else -> {
                    body = htmlPage(serverCookie = cookieHeader, actionNote = "other:$path")
                }
            }

            val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
            val output = socket.getOutputStream()
            val headerText = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: text/html; charset=utf-8\r\n")
                append("Cache-Control: no-store\r\n")
                append("Connection: close\r\n")
                responseHeaders.forEach { append("$it\r\n") }
                append("Content-Length: ${bodyBytes.size}\r\n")
                append("\r\n")
            }
            output.write(headerText.toByteArray(StandardCharsets.UTF_8))
            output.write(bodyBytes)
            output.flush()
        }
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split("&").mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) return@mapNotNull null
            val key = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8.name())
            val value = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8.name())
            key to value
        }.toMap()
    }

    private fun escapeHtml(raw: String): String =
        raw.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

    private fun htmlPage(serverCookie: String, actionNote: String): String = """
        <!doctype html>
        <html>
        <head><meta charset="utf-8"><title>${escapeHtml(actionNote)}</title></head>
        <body>
          <div id="server-cookie">${escapeHtml(serverCookie)}</div>
          <script>
            window.getServerCookie = function() {
              return document.getElementById('server-cookie').textContent;
            };
            window.getJsCookie = function() {
              return document.cookie;
            };
            window.setLocal = function(v) {
              localStorage.setItem('account_marker', v);
              return localStorage.getItem('account_marker');
            };
            window.getLocal = function() {
              return localStorage.getItem('account_marker') || '';
            };
            window.idbResult = '';
            window.setIdb = function(v) {
              window.idbResult = 'PENDING';
              var req = indexedDB.open('switcher_test_db', 1);
              req.onupgradeneeded = function(e) {
                var db = e.target.result;
                if (!db.objectStoreNames.contains('markers')) {
                  db.createObjectStore('markers');
                }
              };
              req.onsuccess = function(e) {
                var db = e.target.result;
                var tx = db.transaction('markers', 'readwrite');
                tx.objectStore('markers').put(v, 'account_marker');
                tx.oncomplete = function() {
                  db.close();
                  window.idbResult = 'SAVED:' + v;
                };
              };
              req.onerror = function() { window.idbResult = 'ERROR'; };
            };
            window.getIdb = function() {
              window.idbResult = 'PENDING';
              var req = indexedDB.open('switcher_test_db', 1);
              req.onupgradeneeded = function(e) {
                var db = e.target.result;
                if (!db.objectStoreNames.contains('markers')) {
                  db.createObjectStore('markers');
                }
              };
              req.onsuccess = function(e) {
                var db = e.target.result;
                var tx = db.transaction('markers', 'readonly');
                var getReq = tx.objectStore('markers').get('account_marker');
                getReq.onsuccess = function() {
                  window.idbResult = getReq.result ? String(getReq.result) : '';
                  db.close();
                };
                getReq.onerror = function() { window.idbResult = 'ERROR'; db.close(); };
              };
              req.onerror = function() { window.idbResult = 'ERROR'; };
            };
          </script>
        </body>
        </html>
    """.trimIndent()
}
