package com.dingdong.alert

import android.app.Notification
import android.content.ComponentName
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.security.MessageDigest

/**
 * 폰에 뜨는 알림을 읽어서 토스뱅크 입금 알림이면 서버로 보낸다.
 * 설정 > 알림 접근 권한을 켜야 동작한다.
 *
 * 서버로는 입금자명과 금액만 보낸다. 알림 원문은 저장하지도 전송하지도 않는다.
 */
class DepositListener : NotificationListenerService() {

    // 같은 알림이 갱신되어 여러 번 들어오는 경우를 거른다 (서명 -> 처리 시각)
    private val seen = LinkedHashMap<String, Long>()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val prefs = Prefs(this)

        val filter = prefs.packageFilter
        // 쉼표로 여러 앱을 적을 수 있다 (예: 토스, 카카오뱅크). 비어 있으면 모든 앱.
        if (filter.isNotEmpty() && filter.split(',').map { it.trim() }.none { it == sbn.packageName }) return

        val n = sbn.notification ?: return
        val extras = n.extras ?: return

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val texts = listOfNotNull(
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString(),
        )

        var found: TossParser.Deposit? = null
        for (t in texts) {
            found = TossParser.parse(title, t)
            if (found != null) break
        }
        val deposit = found ?: return // 입금 알림이 아니면 아무것도 기록하지 않고 무시

        // 알림에 표시된 시각(when)은 갱신돼도 그대로라서 같은 입금을 구분하는 기준으로 쓴다.
        val whenMs = if (n.`when` > 0) n.`when` else sbn.postTime
        val signature = "${deposit.sender}|${deposit.amount}|$whenMs"

        synchronized(seen) {
            val now = System.currentTimeMillis()
            seen.entries.removeIf { now - it.value > 60 * 60 * 1000L }
            if (seen.containsKey(signature)) return
            seen[signature] = now
        }

        val pending = PendingDeposit(
            id = sha1(signature),
            amount = deposit.amount,
            sender = deposit.sender,
            receivedAt = whenMs,
        )
        Sender.submit(applicationContext, pending)
    }

    // 시스템이 연결을 끊으면 다시 연결을 요청한다
    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            NotificationListenerService.requestRebind(ComponentName(this, DepositListener::class.java))
        }
    }

    private fun sha1(s: String): String =
        MessageDigest.getInstance("SHA-1")
            .digest(s.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(32)
}
