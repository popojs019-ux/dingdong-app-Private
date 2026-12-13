package com.dingdong.alert

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class TossParserTest {
    private val body = "분당마수걸이 → 내 토스뱅크 통장"

    @Test
    fun 확인된_샘플을_해석한다() {
        val d = TossParser.parse("20,000원 입금", body)
        assertNotNull(d)
        assertEquals(20000L, d!!.amount)
        assertEquals("분당마수걸이", d.sender)
    }

    @Test
    fun 큰_금액과_공백이_있는_이름() {
        val d = TossParser.parse("1,234,567원 입금", "홍 길동 → 내 토스뱅크 통장")
        assertEquals(1234567L, d!!.amount)
        assertEquals("홍 길동", d.sender)
    }

    @Test
    fun 특수_공백도_처리한다() {
        val d = TossParser.parse("5,000원 입금", "별빛팬 → 내 토스뱅크 통장")
        assertEquals(5000L, d!!.amount)
        assertEquals("별빛팬", d.sender)
    }

    @Test
    fun 출금과_다른_알림은_무시한다() {
        assertNull(TossParser.parse("20,000원 출금", body))
        assertNull(TossParser.parse("토스뱅크", "20,000원 입금"))
        assertNull(TossParser.parse("20,000원 입금", "내 토스뱅크 통장 → 국민은행"))
        assertNull(TossParser.parse("0원 입금", body))
        assertNull(TossParser.parse(null, null))
    }

    @Test
    fun 긴_이름은_20자로_자른다() {
        val d = TossParser.parse("1,000원 입금", "가".repeat(30) + " → 내 토스뱅크 통장")
        assertEquals(20, d!!.sender.length)
    }

    @Test
    fun 카카오뱅크_입금을_해석한다() {
        val d = TossParser.parse("입금 80,000원", "박상현 → 입출금통장(9997)")
        assertNotNull(d)
        assertEquals(80000L, d!!.amount)
        assertEquals("박상현", d.sender)
    }

    @Test
    fun 카카오뱅크_출금과_다른_알림은_무시한다() {
        assertNull(TossParser.parse("출금 80,000원", "입출금통장(9997) → 박상현"))
        assertNull(TossParser.parse("입금 80,000원", "박상현"))
        assertNull(TossParser.parse("입금 0원", "박상현 → 입출금통장(9997)"))
    }

    @Test
    fun 카카오뱅크_잔액이_붙은_알림도_해석한다() {
        val one = TossParser.parse("입금 30,000원", "박상현 → 개인사업자통장(1692) 잔액 66,114원")
        assertEquals(30000L, one!!.amount)
        assertEquals("박상현", one.sender)
        val two = TossParser.parse("입금 30,000원", "박상현 → 개인사업자통장(1692)\n잔액 66,114원")
        assertEquals("박상현", two!!.sender)
    }

    @Test
    fun 케이뱅크_입금을_해석한다() {
        val d = TossParser.parse("입금 1원", "여은경 | MY입출금통장(6573)")
        assertEquals(1L, d!!.amount)
        assertEquals("여은경", d.sender)
        val big = TossParser.parse("입금 12,000원", "홍 길동 | MY입출금통장(6573) 잔액 5,000원")
        assertEquals(12000L, big!!.amount)
        assertEquals("홍 길동", big.sender)
    }
}
