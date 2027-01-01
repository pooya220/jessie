package ir.jessi.finance.sms

import org.junit.Assert.*
import org.junit.Test

class BankSmsParserTest {
    @Test fun shahrCardTransferUsesWithdrawalAmountNotBalance() {
        val sms = """
            *بانک شهر*
            انتقال وجه کارتي
            برداشت از:7000000000000
            مبلغ:12,345,677ريال
            موجودي:987,654,321 ريال
            1405/10/8 14:43:25
        """.trimIndent()
        val r = BankSmsParser.parse(sms)
        assertNotNull(r)
        assertEquals("بانک شهر", r?.bankName)
        assertEquals("OUT", r?.kind)
        assertEquals(12_345_677L, r?.amountRaw)
        assertEquals(1_234_568L, r?.amountToman)
        assertEquals(BankSmsParser.RIAL, r?.amountUnit)
    }

    @Test fun shahrCardTransferRequiresSourceAndLabeledAmount() {
        assertNull(BankSmsParser.parse("بانک شهر\nانتقال وجه کارتی\nمبلغ: 100 ریال\nموجودی: 900 ریال"))
        assertNull(BankSmsParser.parse("بانک شهر\nانتقال وجه کارتی\nبرداشت از:7000000000000\nموجودی: 900 ریال"))
        assertNull(BankSmsParser.parse("بانک شهر\nانتقال وجه کارتی\nواریز به:7000000000000\nمبلغ: 100 ریال"))
        assertNull(BankSmsParser.parse("بانک دیگر\nانتقال وجه کارتی\nبرداشت از:7000000000000\nمبلغ: 100 ریال"))
    }

    @Test fun shahrDepositTransferUsesAmountNotBalance() {
        val sms = """
            *بانک شهر*
            انتقال وجه با سپرده
            واريز به:7000000000000
            مبلغ:45,678,917ريال
            موجودي:50,123,456ريال
            1405/10/8 13:00:43
        """.trimIndent()
        val result = BankSmsParser.parse(sms)
        assertNotNull(result)
        assertEquals("بانک شهر", result?.bankName)
        assertEquals("IN", result?.kind)
        assertEquals(45_678_917L, result?.amountRaw)
        assertEquals(4_567_892L, result?.amountToman)
        assertEquals(BankSmsParser.RIAL, result?.amountUnit)
    }

    @Test fun shahrCardPurchaseUsesAmountNotBalance() {
        val sms = """
            *بانک شهر*
            خريد با کارت
            برداشت از:7000000000000
            مبلغ:12,340,000ريال
            موجودي: 8,765,432 ريال
            1405/10/11 16:05:30
        """.trimIndent()
        val result = BankSmsParser.parse(sms)
        assertNotNull(result)
        assertEquals("بانک شهر", result?.bankName)
        assertEquals("OUT", result?.kind)
        assertEquals(12_340_000L, result?.amountRaw)
        assertEquals(1_234_000L, result?.amountToman)
        assertEquals(BankSmsParser.RIAL, result?.amountUnit)
    }

    @Test fun shahrTransferAcceptsArabicDigitsAndSender() {
        val sms = "انتقال وجه با سپرده\nواریز به:۷۰۰۰۰۰۰۰۰۰۰۰۰\nمبلغ: ١٢٬٣٤٠ ريال\nموجودی: ۹۹٬۰۰۰ ریال"
        val result = BankSmsParser.parse(sms, "BANK-SHAHR")
        assertEquals("IN", result?.kind)
        assertEquals("بانک شهر", result?.bankName)
        assertEquals(1_234L, result?.amountToman)
    }

    @Test fun shahrTransferRequiresExplicitDestinationAndAmount() {
        assertNull(BankSmsParser.parse("بانک شهر\nانتقال وجه با سپرده\nمبلغ: 100 ریال\nموجودی: 900 ریال"))
        assertNull(BankSmsParser.parse("بانک شهر\nانتقال وجه با سپرده\nواریز به:7000000000000\nموجودی: 900 ریال"))
        assertNull(BankSmsParser.parse("بانک شهر\nانتقال وجه با سپرده\nواریز به:7000000000000\nبرداشت از:7000000000001\nمبلغ: 100 ریال"))
        assertNull(BankSmsParser.parse("بانک دیگر\nانتقال وجه با سپرده\nواریز به:7000000000000\nمبلغ: 100 ریال"))
    }

    @Test fun debitInRials() {
        val result = BankSmsParser.parse("برداشت مبلغ ۱٬۲۵۰٬۰۰۰ ریال از حساب")
        assertEquals(125000L, result?.amountToman)
        assertEquals("OUT", result?.kind)
        assertEquals(BankSmsParser.RIAL, result?.amountUnit)
    }

    @Test fun creditInToman() {
        assertEquals(650000L, BankSmsParser.parse("واریز مبلغ ۶۵۰,۰۰۰ تومان")?.amountToman)
    }

    @Test fun tejaratWithBalanceAndDateUsesDebitNotBalance() {
        val sms = """
            *بانک تجارت*
            حساب: 0136000000000
            برداشت: 10,514,500 ریال
            از طريق: شتاب
            مانده: 27,410,752 ریال
            1405/08/16
            20:40
        """.trimIndent()
        val r = BankSmsParser.parse(sms)
        assertNotNull(r)
        assertEquals("OUT", r?.kind)
        assertEquals(10_514_500L, r?.amountRaw)
        assertEquals(1_051_450L, r?.amountToman)
        assertEquals("بانک تجارت", r?.bankName)
    }

    @Test fun signedNumberWithBidiMarksAndNoUnitRequiresReview() {
        val sms = "\u202A300359900000\u202C\n900,000-\n1405/7/11-2:14\nمانده:8,988,388"
        val r = BankSmsParser.parse(sms, "300359900000")
        assertNotNull(r)
        assertEquals("OUT", r?.kind)
        assertEquals(900_000L, r?.amountRaw)
        assertEquals(0L, r?.amountToman)
        assertEquals(BankSmsParser.UNKNOWN, r?.amountUnit)
    }

    @Test fun structuredSignedCreditRequiresUnitAndUsesAmountNotBalance() {
        val r = BankSmsParser.parse("\u202A300359900000\u202C\n342,556,778+\n1405/9/3-18:57\nمانده:344,453,466")
        assertEquals("IN", r?.kind)
        assertEquals(342_556_778L, r?.amountRaw)
        assertEquals(BankSmsParser.UNKNOWN, r?.amountUnit)
        assertEquals(34_255_678L, BankSmsParser.rialToToman(342_556_778L))
        assertNull(BankSmsParser.parse("342,556,778+"))
    }

    @Test fun newerSinaMessageUsesDebitNotRemainingBalance() {
        val body = """
            بانک سينا
            برداشت از ‪412-700-4365673-1‬
            مبلغ  1,000,000 ريال
            مانده 2,819,181 ريال
            زمان : 1405/8/18 ; 13:20:08
        """.trimIndent()
        val result = BankSmsParser.parse(body, "BANK-SINA")
        assertNotNull(result)
        assertEquals(100_000L, result?.amountToman)
        assertEquals("OUT", result?.kind)
        assertEquals(BankSmsParser.RIAL, result?.amountUnit)
        assertEquals("بانک سینا", result?.bankName)
    }

    @Test fun sinaWithArabicYehParsesDebit() {
        val sms = """
            بانک سينا
            برداشت از 412-700-0000000-1
            مبلغ  8,990,000 ريال
            مانده 3,819,181 ريال
            زمان : 1405/8/17 ; 11:03:44
        """.trimIndent()
        val r = BankSmsParser.parse(sms)
        assertNotNull(r)
        assertEquals(899_000L, r?.amountToman)
        assertEquals(8_990_000L, r?.amountRaw)
        assertEquals(BankSmsParser.RIAL, r?.amountUnit)
        assertEquals("بانک سینا", r?.bankName)
        assertEquals("OUT", r?.kind)
    }

    @Test fun otpIgnoredEvenIfFinancialWordsPresent() {
        assertNull(BankSmsParser.parse("کد تایيد 4567، برداشت مبلغ 500 تومان"))
    }

    @Test fun ambiguousTransferIgnored() {
        assertNull(BankSmsParser.parse("انتقال مبلغ 200000 تومان"))
    }

    @Test fun unknownUnitWithoutBankStructureIsNotImported() {
        assertNull(BankSmsParser.parse("برداشت 200000"))
        assertNull(BankSmsParser.parse("مانده: 900000\n1405/07/11"))
        assertNull(BankSmsParser.parse("900,000-"))
    }

    @Test fun normalizeBidiAndArabicNumbers() {
        assertEquals("بانک سینا 123", BankSmsParser.normalizeDigits("\u202Aبانك سينا ١٢٣\u202C"))
    }

    @Test fun saldoOnlyDoesNotCreateFakeDebit() {
        assertNull(BankSmsParser.parse("برداشت از حساب\nمانده 20,000 ریال"))
    }
}
