package com.dingdong.alert

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

sealed class SendResult {
    object Ok : SendResult()
    data class Fail(val reason: String, val retry: Boolean) : SendResult()
}

/**
 * 입금을 서버(/api/deposit)로 보낸다.
 * 먼저 바로 보내 보고, 실패하면 대기열에 저장했다가 인터넷이 될 때 다시 보낸다(WorkManager).
 */
object Sender {
    private val executor = Executors.newSingleThreadExecutor()

    fun submit(context: Context, d: PendingDeposit) {
        val app = context.applicationContext
        executor.execute {
            val prefs = Prefs(app)
            when (val r = post(prefs, d)) {
                is SendResult.Ok -> prefs.addLog(logLine(d, "전송 완료"))
                is SendResult.Fail -> {
                    if (r.retry) {
                        prefs.enqueue(d)
                        scheduleFlush(app)
                        prefs.addLog(logLine(d, "전송 대기 · ${r.reason}"))
                    } else {
                        prefs.addLog(logLine(d, "전송 실패 · ${r.reason}"))
                    }
                }
            }
        }
    }

    fun scheduleFlush(context: Context) {
        val req = OneTimeWorkRequestBuilder<FlushWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork("flush-deposits", ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }

    /** 서버로 한 건 전송. 서버는 같은 id 를 두 번 받으면 무시하므로 재전송해도 안전하다. */
    fun post(prefs: Prefs, d: PendingDeposit): SendResult {
        if (!prefs.isConfigured) return SendResult.Fail("서버 주소·관리 키가 비어 있어요", true)
        return try {
            val conn = URL(prefs.serverUrl + "/api/deposit").openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("x-key", prefs.apiKey)
            val body = JSONObject()
                .put("sender", d.sender)
                .put("amount", d.amount)
                .put("id", d.id)
                .put("ts", d.receivedAt) // 알림에 표시된 입금 시각 (늦게 재전송돼도 기록은 실제 시각으로 남음)
                .toString()
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            conn.disconnect()
            when {
                code in 200..299 -> SendResult.Ok
                code == 401 -> SendResult.Fail("관리 키가 올바르지 않아요", true)
                code in 400..499 -> SendResult.Fail("서버가 거절했어요($code)", false)
                else -> SendResult.Fail("서버 오류($code)", true)
            }
        } catch (e: Exception) {
            SendResult.Fail("연결 실패(${e.javaClass.simpleName})", true)
        }
    }

    /** 설정 화면의 '연결 테스트' */
    fun ping(prefs: Prefs): String {
        if (!prefs.isConfigured) return "서버 주소와 관리 키를 먼저 입력하세요"
        return try {
            val conn = URL(prefs.serverUrl + "/api/ping").openConnection() as HttpURLConnection
            conn.requestMethod = "GET"
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("x-key", prefs.apiKey)
            val code = conn.responseCode
            conn.disconnect()
            when (code) {
                200 -> "연결 성공"
                401 -> "관리 키가 올바르지 않아요"
                404 -> "서버는 찾았지만 /api/ping 이 없어요. 서버를 최신 버전으로 바꿔주세요"
                else -> "서버 응답 오류($code)"
            }
        } catch (e: Exception) {
            "연결하지 못했어요(${e.javaClass.simpleName}). 주소와 같은 네트워크인지 확인하세요"
        }
    }

    fun logLine(d: PendingDeposit, status: String): String {
        val time = SimpleDateFormat("MM/dd HH:mm", Locale.KOREA).format(Date(d.receivedAt))
        val amt = NumberFormat.getNumberInstance(Locale.KOREA).format(d.amount)
        return "$time · ${amt}원 · ${d.sender} · $status"
    }
}

/** 대기열에 쌓인 입금을 다시 보낸다. 실패하면 점점 간격을 늘려 재시도한다. */
class FlushWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        var needRetry = false
        for (d in prefs.getQueue()) {
            when (val r = Sender.post(prefs, d)) {
                is SendResult.Ok -> {
                    prefs.removeFromQueue(d.id)
                    prefs.addLog(Sender.logLine(d, "전송 완료(재시도)"))
                }
                is SendResult.Fail -> {
                    if (r.retry) {
                        needRetry = true
                    } else {
                        prefs.removeFromQueue(d.id)
                        prefs.addLog(Sender.logLine(d, "전송 실패 · ${r.reason}"))
                    }
                }
            }
        }
        return if (needRetry) Result.retry() else Result.success()
    }
}
