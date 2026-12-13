package com.dingdong.alert

/**
 * 토스뱅크 입금 알림에서 금액과 입금자명을 꺼낸다.
 *
 * 알림 형식 (확인된 예시)
 *   제목: "20,000원 입금"
 *   본문: "분당마수걸이 → 내 토스뱅크 통장"
 *
 * 카카오뱅크·케이뱅크 입금 알림도 같이 읽는다 (확인된 예시)
 *   제목: "입금 80,000원"
 *   본문: "박상현 → 입출금통장(9997)"
 *
 * 케이뱅크 (확인된 예시)
 *   제목: "입금 1원"
 *   본문: "여은경 | MY입출금통장(6573)"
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

    // 카카오뱅크 — 제목: "입금 80,000원" / 본문: "입금자명 → 입출금통장(9997)"
    private val KAKAO_TITLE = Regex("""^\s*입금\s*([0-9][0-9,]*)\s*원\s*$""")
    // 케이뱅크는 화살표 대신 "여은경 | MY입출금통장(6573)" 처럼 | 로 구분한다
    private val KAKAO_BODY = Regex("""^\s*(.+?)\s*(?:→|->|➔|➝|⇒|\|)\s*\S.*$""")

    // 줄바꿈 없는 공백, 전각 공백 등을 일반 공백으로 바꾼다
    private val ODD_SPACES = Regex("""[  -​ 　]""")

    private fun normalize(s: String?): String = (s ?: "").replace(ODD_SPACES, " ").trim()

    fun parse(title: String?, text: String?): Deposit? {
        val nt = normalize(title)
        val nb = normalize(text)

        // 토스뱅크
        val t = TITLE.matchEntire(nt)
        val b = BODY.matchEntire(nb)
        if (t != null && b != null) return make(t.groupValues[1], b.groupValues[1])

        // 카카오뱅크
        // 본문 뒤에 '잔액 66,114원' 같은 줄이 붙거나 줄바꿈이 있어도 되도록 줄마다 살펴본다
        val kt = KAKAO_TITLE.matchEntire(nt)
        if (kt != null) {
            for (line in nb.lines()) {
                val kb = KAKAO_BODY.matchEntire(line.trim()) ?: continue
                val d = make(kt.groupValues[1], kb.groupValues[1])
                if (d != null) return d
            }
        }

        return null
    }

    private fun make(amountText: String, senderText: String): Deposit? {
        val amount = amountText.replace(",", "").toLongOrNull() ?: return null
        if (amount <= 0) return null
        val sender = senderText.trim().take(20) // 서버도 20자까지만 사용
        if (sender.isEmpty()) return null
        return Deposit(amount, sender)
    }
}
