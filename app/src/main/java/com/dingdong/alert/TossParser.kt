package com.dingdong.alert

/**
 * 토스뱅크 입금 알림에서 금액과 입금자명을 꺼낸다.
 *
 * 알림 형식 (확인된 예시)
 *   제목: "20,000원 입금"
 *   본문: "분당마수걸이 → 내 토스뱅크 통장"
 *
 * 이 형식이 아닌 알림(출금, 광고, 다른 종류의 입금 등)은 null 을 돌려주고 무시한다.
 * 토스뱅크가 문구를 바꾸면 아래 정규식만 고치면 된다.
 */
object TossParser {
    data class Deposit(val amount: Long, val sender: String)

    // 제목: "20,000원 입금"
    private val TITLE = Regex("""^\s*([0-9][0-9,]*)\s*원\s*입금\s*$""")

    // 본문: "입금자명 → 내 토스뱅크 통장"  (화살표는 → -> ➔ ➝ ⇒ 허용)
    private val BODY = Regex("""^\s*(.+?)\s*(?:→|->|➔|➝|⇒)\s*내\s*토스뱅크\s*통장\s*$""")

    // 줄바꿈 없는 공백, 전각 공백 등을 일반 공백으로 바꾼다
    private val ODD_SPACES = Regex("""[  -​ 　]""")

    private fun normalize(s: String?): String = (s ?: "").replace(ODD_SPACES, " ").trim()

    fun parse(title: String?, text: String?): Deposit? {
        val t = TITLE.matchEntire(normalize(title)) ?: return null
        val b = BODY.matchEntire(normalize(text)) ?: return null
        val amount = t.groupValues[1].replace(",", "").toLongOrNull() ?: return null
        if (amount <= 0) return null
        val sender = b.groupValues[1].trim().take(20) // 서버도 20자까지만 사용
        if (sender.isEmpty()) return null
        return Deposit(amount, sender)
    }
}
