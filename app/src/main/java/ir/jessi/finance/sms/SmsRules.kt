package ir.jessi.finance.sms

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class SmsPattern(
    val title: String,
    val kind: String,
    val amountLabel: String = "مبلغ",
    val accountLabel: String = "",
    val excludedLabel: String = ""
)

data class SmsBank(
    val name: String,
    val aliases: List<String> = emptyList(),
    val patterns: List<SmsPattern> = emptyList()
)

data class SmsRules(
    val banks: List<SmsBank> = listOf(
        SmsBank("بانک شهر", listOf("bank-shahr", "bankshahr", "بانک شهر"), listOf(
            SmsPattern("انتقال وجه با سپرده", "IN", "مبلغ", "واریز به", "برداشت از"),
            SmsPattern("انتقال وجه کارتی", "OUT", "مبلغ", "برداشت از", "واریز به")
        )),
        SmsBank("بانک تجارت", listOf("tejarat", "بانک تجارت")),
        SmsBank("بانک سینا", listOf("bank-sina", "sina", "بانک سینا"))
    ),
    val incoming: List<String> = listOf("واریز", "واریزی", "بستانکار", "وارد شد", "دریافت شد"),
    val outgoing: List<String> = listOf("برداشت", "برداشتی", "خرید", "پرداخت", "بدهکار", "کسر شد"),
    val verification: List<String> = listOf("رمز پویا", "رمز یکبار", "رمز یک بار", "کد تایید", "کد تأیید", "otp", "verification", "احراز هویت")
)

object SmsRuleStore {
    private const val PREFS = "jessi_sms_rules"
    private const val RULES = "rules_v1"
    private const val SENDERS = "sender_accounts_v1"
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun strings(a: JSONArray?) = if (a == null) emptyList() else
        (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) }
    fun load(context: Context): SmsRules { return try {
        val raw = prefs(context).getString(RULES, null) ?: return SmsRules()
        val obj = JSONObject(raw)
        val banks = obj.getJSONArray("banks")
        SmsRules(
            (0 until banks.length()).map { i ->
                val b = banks.getJSONObject(i)
                val p = b.getJSONArray("patterns")
                SmsBank(b.getString("name"), strings(b.optJSONArray("aliases")),
                    (0 until p.length()).map { j ->
                        val r = p.getJSONObject(j)
                        SmsPattern(r.getString("title"), r.getString("kind"), r.getString("amountLabel"),
                            r.optString("accountLabel"), r.optString("excludedLabel"))
                    })
            }, strings(obj.getJSONArray("incoming")), strings(obj.getJSONArray("outgoing")),
            strings(obj.getJSONArray("verification"))
        )
    } catch (_: Exception) { SmsRules() } }

    fun save(context: Context, rules: SmsRules) {
        val banks = JSONArray()
        rules.banks.forEach { b ->
            val patterns = JSONArray()
            b.patterns.forEach { p -> patterns.put(JSONObject().put("title", p.title)
                .put("kind", p.kind).put("amountLabel", p.amountLabel)
                .put("accountLabel", p.accountLabel).put("excludedLabel", p.excludedLabel)) }
            banks.put(JSONObject().put("name", b.name).put("aliases", JSONArray(b.aliases)).put("patterns", patterns))
        }
        val obj = JSONObject().put("banks", banks).put("incoming", JSONArray(rules.incoming))
            .put("outgoing", JSONArray(rules.outgoing)).put("verification", JSONArray(rules.verification))
        prefs(context).edit().putString(RULES, obj.toString()).apply()
    }
    fun reset(context: Context) { prefs(context).edit().remove(RULES).apply() }
    fun senderKey(sender: String) = BankSmsParser.normalizeDigits(sender).trim().uppercase()
    fun senderAccounts(context: Context): Map<String, Long> = try {
        val obj = JSONObject(prefs(context).getString(SENDERS, "{}") ?: "{}")
        obj.keys().asSequence().associateWith { obj.getLong(it) }
    } catch (_: Exception) { emptyMap() }
    fun saveSenderAccounts(context: Context, mappings: Map<String, Long>) {
        val obj = JSONObject()
        mappings.forEach { (sender, id) -> if (sender.isNotBlank()) obj.put(senderKey(sender), id) }
        prefs(context).edit().putString(SENDERS, obj.toString()).apply()
    }
}
