package `fun`.hack337.photos.data

import android.util.Log
import okhttp3.*
import java.util.UUID

class SyncManager {
    private val TAG = "SyncManager"

    private val client = OkHttpClient()
    val sessionId: String = UUID.randomUUID().toString()

    fun connectToWebSocket(onUrlReceived: (String) -> Unit) {
        val url = "wss://wearos.hack337.fun/ws/$sessionId"
        Log.d(TAG, "--> Попытка подключения к: $url")

        val request = Request.Builder().url(url).build()

        client.newWebSocket(request, object : WebSocketListener() {

            override fun onOpen(webSocket: WebSocket, response: Response) {
                super.onOpen(webSocket, response)
                Log.d(TAG, "✅ WebSocket соединение установлено!")
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                super.onMessage(webSocket, text)
                Log.d(TAG, "📩 Получено сообщение: $text")

                if (text.contains("photos.google.com") || text.contains("photos.app.goo.gl")) {
                    Log.d(TAG, "🎯 Найдена ссылка на Google Photos! Передаем в UI.")
                    onUrlReceived(text)
                    webSocket.close(1000, "Got Link")
                } else {
                    Log.d(TAG, "⚠️ Сообщение не содержит ссылки на фото, игнорируем.")
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                super.onClosing(webSocket, code, reason)
                Log.d(TAG, "🔒 WebSocket закрывается сервером: $reason")
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                super.onClosed(webSocket, code, reason)
                Log.d(TAG, "🔒 WebSocket закрыт полностью.")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                super.onFailure(webSocket, t, response)
                Log.e(TAG, "❌ Ошибка WebSocket: ${t.message}", t)
                if (response != null) {
                    Log.e(TAG, "❌ Ответ сервера: ${response.message} code: ${response.code}")
                }
            }
        })
    }
}