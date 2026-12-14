package app.wakala

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

// ---------- data from the server ----------

@Serializable
data class Capabilities(
    val sms: Boolean = false,
    val whatsapp: Boolean = false,
    val mpesaCollect: Boolean = false,
    val mpesaSend: Boolean = false,
    val emailSend: Boolean = false,
    val emailRead: Boolean = false,
)

@Serializable
data class Status(val owner: String, val model: String, val capabilities: Capabilities)

@Serializable
data class Agent(
    val id: String,
    val name: String,
    val instructions: String = "",
    @SerialName("created_at") val createdAt: String = "",
    val busy: Boolean = false,
    @SerialName("pending_actions") val pendingActions: Int = 0,
)

@Serializable
data class ChatItem(
    val id: Long,
    val kind: String, // user | assistant | action | notice
    val text: String,
    @SerialName("action_id") val actionId: String? = null,
    @SerialName("action_status") val actionStatus: String? = null,
    @SerialName("action_result") val actionResult: String? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class PendingAction(val id: String, val summary: String, val tool: String)

@Serializable
data class ChatState(
    val items: List<ChatItem>,
    val busy: Boolean,
    @SerialName("pending_actions") val pendingActions: List<PendingAction>,
)

@Serializable
data class InboxItem(
    val id: Long,
    val channel: String,
    @SerialName("from_addr") val from: String? = null,
    @SerialName("to_addr") val to: String? = null,
    val subject: String? = null,
    val body: String,
    @SerialName("created_at") val createdAt: String,
    @SerialName("is_read") val isRead: Int = 0,
)

@Serializable
data class Email(val uid: Long, val from: String, val subject: String, val date: String, val preview: String)

@Serializable
data class Payment(
    val id: String,
    val kind: String,
    val phone: String,
    val amount: Long,
    val reason: String? = null,
    val status: String,
    @SerialName("result_desc") val resultDesc: String? = null,
    val receipt: String? = null,
    @SerialName("created_at") val createdAt: String,
)

@Serializable private data class NewAgent(val name: String, val instructions: String)
@Serializable private data class UserMessage(val text: String)
@Serializable private data class Decision(val approve: Boolean, val note: String? = null)
@Serializable private data class ErrorBody(val error: String = "")

class ApiException(message: String) : Exception(message)

// ---------- settings ----------

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("wakala", Context.MODE_PRIVATE)
    var serverUrl: String
        get() = sp.getString("server_url", "") ?: ""
        set(v) = sp.edit().putString("server_url", v.trim().trimEnd('/')).apply()
    var token: String
        get() = sp.getString("token", "") ?: ""
        set(v) = sp.edit().putString("token", v.trim()).apply()
    val isSetUp get() = serverUrl.isNotBlank() && token.isNotBlank()
}

// ---------- client ----------

class Api(private val prefs: Prefs) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json".toMediaType()

    private suspend fun call(method: String, path: String, body: String? = null): String =
        withContext(Dispatchers.IO) {
            if (!prefs.isSetUp) throw ApiException("Set the server address and app token in Settings first.")
            val req = Request.Builder()
                .url(prefs.serverUrl + "/api" + path)
                .header("Authorization", "Bearer ${prefs.token}")
                .method(method, body?.toRequestBody(jsonType) ?: if (method == "GET") null else "{}".toRequestBody(jsonType))
                .build()
            val res = try {
                http.newCall(req).execute()
            } catch (e: Exception) {
                throw ApiException("Can't reach the server: ${e.message ?: e.javaClass.simpleName}")
            }
            res.use {
                val text = it.body?.string() ?: ""
                if (!it.isSuccessful) {
                    val msg = runCatching { json.decodeFromString<ErrorBody>(text).error }.getOrNull()
                    throw ApiException(if (!msg.isNullOrBlank()) msg else "Server error ${it.code}")
                }
                text
            }
        }

    suspend fun status(): Status = json.decodeFromString(call("GET", "/status"))
    suspend fun agents(): List<Agent> = json.decodeFromString(call("GET", "/agents"))
    suspend fun createAgent(name: String, instructions: String): Agent =
        json.decodeFromString(call("POST", "/agents", json.encodeToString(NewAgent.serializer(), NewAgent(name, instructions))))
    suspend fun updateAgent(id: String, name: String, instructions: String) {
        call("PATCH", "/agents/$id", json.encodeToString(NewAgent.serializer(), NewAgent(name, instructions)))
    }
    suspend fun deleteAgent(id: String) { call("DELETE", "/agents/$id") }
    suspend fun resetAgent(id: String) { call("POST", "/agents/$id/reset") }
    suspend fun chat(id: String): ChatState = json.decodeFromString(call("GET", "/agents/$id/chat"))
    suspend fun send(id: String, text: String) {
        call("POST", "/agents/$id/messages", json.encodeToString(UserMessage.serializer(), UserMessage(text)))
    }
    suspend fun decide(actionId: String, approve: Boolean, note: String? = null) {
        call("POST", "/actions/$actionId", json.encodeToString(Decision.serializer(), Decision(approve, note)))
    }
    suspend fun inbox(): List<InboxItem> = json.decodeFromString(call("GET", "/inbox"))
    suspend fun emails(): List<Email> = json.decodeFromString(call("GET", "/emails"))
    suspend fun payments(): List<Payment> = json.decodeFromString(call("GET", "/payments"))
}
