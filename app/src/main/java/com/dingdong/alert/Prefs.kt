package com.dingdong.alert

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** 서버로 보낼 입금 한 건 */
data class PendingDeposit(
    val id: String,        // 중복 전송 방지용 고유값 (서버가 같은 id 는 한 번만 받음)
    val amount: Long,
    val sender: String,
    val receivedAt: Long,  // 알림에 표시된 입금 시각(ms)
)

/** 설정, 전송 대기열, 최근 기록을 저장한다. */
class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("dingdong", Context.MODE_PRIVATE)

    var serverUrl: String
        get() = sp.getString("serverUrl", "") ?: ""
        set(v) { sp.edit().putString("serverUrl", v.trim().trimEnd('/')).apply() }

    var apiKey: String
        get() = sp.getString("apiKey", "") ?: ""
        set(v) { sp.edit().putString("apiKey", v.trim()).apply() }

    /** 비어 있으면 어느 앱에서 온 알림이든 내용(제목·본문 형식)으로만 판별한다. */
    var packageFilter: String
        get() = sp.getString("packageFilter", "") ?: ""
        set(v) { sp.edit().putString("packageFilter", v.trim()).apply() }

    val isConfigured: Boolean
        get() = serverUrl.isNotEmpty() && apiKey.isNotEmpty()

    // ---------- 전송 대기열 (서버에 못 보낸 입금) ----------

    fun getQueue(): List<PendingDeposit> = synchronized(LOCK) { readQueue() }

    fun enqueue(d: PendingDeposit) = synchronized(LOCK) {
        val q = readQueue().toMutableList()
        if (q.none { it.id == d.id }) {
            q.add(d)
            while (q.size > MAX_QUEUE) q.removeAt(0)
            writeQueue(q)
        }
    }

    fun removeFromQueue(id: String) = synchronized(LOCK) {
        writeQueue(readQueue().filter { it.id != id })
    }

    private fun readQueue(): List<PendingDeposit> {
        val raw = sp.getString("queue", "[]") ?: "[]"
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                PendingDeposit(o.getString("id"), o.getLong("amount"), o.getString("sender"), o.optLong("at"))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun writeQueue(list: List<PendingDeposit>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("amount", it.amount).put("sender", it.sender).put("at", it.receivedAt))
        }
        sp.edit().putString("queue", arr.toString()).apply()
    }

    // ---------- 최근 기록 (화면 표시용, 최대 30줄) ----------

    fun addLog(line: String) = synchronized(LOCK) {
        val list = getLogs().toMutableList()
        list.add(0, line)
        while (list.size > MAX_LOG) list.removeAt(list.size - 1)
        sp.edit().putString("log", list.joinToString("\n")).apply()
    }

    fun getLogs(): List<String> =
        (sp.getString("log", "") ?: "").split("\n").filter { it.isNotBlank() }

    companion object {
        private val LOCK = Any()
        private const val MAX_QUEUE = 200
        private const val MAX_LOG = 30
    }
}
