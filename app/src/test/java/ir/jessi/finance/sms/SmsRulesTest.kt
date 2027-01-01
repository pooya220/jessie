package ir.jessi.finance.sms

import org.junit.Assert.*
import org.junit.Test

class SmsRulesTest {
    @Test fun customBankRuleUsesExactTitleAndAmount() {
        val rules = SmsRules(banks = listOf(SmsBank("بانک نمونه", listOf("TEST-BANK"),
            listOf(SmsPattern("انتقال داخلی", "IN", "مبلغ", "واریز به", "برداشت از")))))
        val text = "انتقال داخلی\nواریز به:7001031136130\nمبلغ:35,326,057ریال\nموجودی:357,858,901 ریال"
        val result = BankSmsParser.parse(text, "TEST-BANK", rules)
        assertEquals("IN", result?.kind)
        assertEquals(35_326_057L, result?.amountRaw)
        assertEquals(3_532_606L, result?.amountToman)
        assertEquals("بانک نمونه", result?.bankName)
        assertNull(BankSmsParser.parse(text.replace("واریز به", "برداشت از"), "TEST-BANK", rules))
        assertNull(BankSmsParser.parse(text + "\nبرداشت از:7001031136130", "TEST-BANK", rules))
        assertNull(BankSmsParser.parse(text.replace("مبلغ:", "مانده:"), "TEST-BANK", rules))
        assertNull(BankSmsParser.parse(text, "OTHER", rules))
    }

    @Test fun removedTransferRuleIsNotSilentlyRecovered() {
        val rules = SmsRules(banks = listOf(SmsBank("بانک شهر")))
        val text = "بانک شهر\nانتقال وجه کارتی\nبرداشت از:7001031136130\nمبلغ:35,326,057ریال"
        assertNull(BankSmsParser.parse(text, rules = rules))
        assertEquals("OUT", BankSmsParser.parse(text)?.kind)
    }

    @Test fun editableGenericKeywordsAndOtpExclusion() {
        val rules = SmsRules(incoming = listOf("دریافتی"), outgoing = emptyList(),
            verification = listOf("رمز آزمایشی"))
        assertEquals("IN", BankSmsParser.parse("دریافتی مبلغ 100 تومان", rules = rules)?.kind)
        assertNull(BankSmsParser.parse("واریز مبلغ 100 تومان", rules = rules))
        assertNull(BankSmsParser.parse("رمز آزمایشی دریافتی مبلغ 100 تومان", rules = rules))
    }

    @Test fun userExampleDoesNotUseBalance() {
        val r = BankSmsParser.parse("*بانک شهر*\nانتقال وجه کارتي\nبرداشت از:7001031136130\nمبلغ:35,326,057ريال\nموجودي:357,858,901 ريال\n1405/10/8 14:43:25")
        assertEquals("OUT", r?.kind)
        assertEquals(35_326_057L, r?.amountRaw)
    }
}
