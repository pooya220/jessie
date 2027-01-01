package ir.jessi.finance.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.jessi.finance.data.Account
import ir.jessi.finance.sms.*

@Composable
private fun RulesHeading(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun RulesField(value: String, onChange: (String) -> Unit, label: String, multiline: Boolean = false) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) },
        singleLine = !multiline, minLines = if (multiline) 3 else 1, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun EditRulesDialog(title: String, onDismiss: () -> Unit, onSave: () -> Unit,
                            valid: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp), content = content) },
        confirmButton = { Button(onClick = onSave, enabled = valid) { Text("ذخیره") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } })
}

@Composable
private fun SmsRulePreview(rules: SmsRules) {
    var expanded by remember { mutableStateOf(false) }
    var sender by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var tested by remember { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        Text(if (expanded) "بستن تست" else "تست تشخیص بدون ثبت")
    }
    if (expanded) {
        RulesField(sender, { sender = it; tested = false }, "فرستنده، اختیاری")
        RulesField(body, { body = it; tested = false }, "متن پیامک", true)
        OutlinedButton(onClick = { tested = true }, enabled = body.isNotBlank()) { Text("اجرای تست") }
        if (tested) {
            val result = BankSmsParser.parse(body, sender, rules)
            Text(if (result == null) "تشخیص داده نشد"
                else "${result.bankName.ifBlank { "بانک نامشخص" }} · " +
                    (if (result.kind == "IN") "واریز" else "برداشت") +
                    " · ${result.amountRaw} " + (if (result.amountUnit == "RIAL") "ریال" else if (result.amountUnit == "TOMAN") "تومان" else "واحد نامشخص"),
                color = if (result == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
fun SmsRulesSettings() {
    val context = LocalContext.current
    var rules by remember { mutableStateOf(SmsRuleStore.load(context)) }
    var bankIndex by remember { mutableStateOf<Int?>(null) }
    var bankEditor by remember { mutableStateOf<Int?>(null) }
    var patternEditor by remember { mutableStateOf<Int?>(null) }
    var wordEditor by remember { mutableStateOf<String?>(null) }
    var deleteAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun save(next: SmsRules) { rules = next; SmsRuleStore.save(context, next) }
    fun updateBank(index: Int, bank: SmsBank) {
        save(rules.copy(banks = rules.banks.toMutableList().apply { set(index, bank) }))
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("قواعد عنوان هر بانک بر اساس سطر دقیق عنوان، برچسب مبلغ و در صورت تعیین، شماره حساب بررسی می‌شوند. مبلغ مانده به‌عنوان تراکنش ثبت نمی‌شود.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val selected = bankIndex
        if (selected == null) {
            RulesHeading("بانک‌ها و عنوان پیامک")
            rules.banks.forEachIndexed { index, bank ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(bank.name, fontWeight = FontWeight.SemiBold)
                        Text("${bank.patterns.size} قاعده اختصاصی", style = MaterialTheme.typography.bodySmall)
                        Row {
                            TextButton(onClick = { bankIndex = index }) { Text("قواعد") }
                            TextButton(onClick = { bankEditor = index }) { Text("ویرایش") }
                            TextButton(onClick = {
                                deleteAction = {
                                    save(rules.copy(banks = rules.banks.filterIndexed { i, _ -> i != index }))
                                }
                            }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }
            }
            OutlinedButton(onClick = { bankEditor = -1 }, modifier = Modifier.fillMaxWidth()) { Text("افزودن بانک") }
            RulesHeading("کلیدواژه‌های عمومی")
            Text("برای پیامک‌های بدون قاعده اختصاصی استفاده می‌شوند. پیامک انتقال وجه به قاعده اختصاصی نیاز دارد.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            listOf("IN" to "واریز و درآمد", "OUT" to "برداشت و هزینه", "OTP" to "رمز و احراز هویت").forEach { (key, title) ->
                val words = when (key) { "IN" -> rules.incoming; "OUT" -> rules.outgoing; else -> rules.verification }
                OutlinedButton(onClick = { wordEditor = key }, modifier = Modifier.fillMaxWidth()) {
                    Text("$title · ${words.size}")
                }
            }
            SmsRulePreview(rules)
            OutlinedButton(onClick = { deleteAction = {
                SmsRuleStore.reset(context); rules = SmsRules(); bankIndex = null
            } }, modifier = Modifier.fillMaxWidth()) { Text("بازگردانی قواعد پیش‌فرض") }
        } else {
            val bank = rules.banks.getOrNull(selected)
            if (bank != null) {
                TextButton(onClick = { bankIndex = null }) { Text("بازگشت به بانک‌ها") }
                RulesHeading(bank.name)
                Text("نام‌ها و شناسه‌ها: ${(bank.aliases + bank.name).distinct().joinToString("، ")}",
                    style = MaterialTheme.typography.bodySmall)
                bank.patterns.forEachIndexed { index, pattern ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Text(pattern.title, fontWeight = FontWeight.SemiBold)
                            Text(if (pattern.kind == "IN") "واریز" else "برداشت")
                            Row {
                                TextButton(onClick = { patternEditor = index }) { Text("ویرایش") }
                                TextButton(onClick = { deleteAction = {
                                    updateBank(selected, bank.copy(patterns = bank.patterns.filterIndexed { i, _ -> i != index }))
                                } }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
                            }
                        }
                    }
                }
                OutlinedButton(onClick = { patternEditor = -1 }, modifier = Modifier.fillMaxWidth()) { Text("افزودن قاعده") }
            }
        }
        bankEditor?.let { index ->
            val old = rules.banks.getOrNull(index)
            var name by remember(index) { mutableStateOf(old?.name.orEmpty()) }
            var aliases by remember(index) { mutableStateOf(old?.aliases?.joinToString("\n").orEmpty()) }
            EditRulesDialog(if (old == null) "بانک جدید" else "ویرایش بانک", { bankEditor = null }, {
                val bank = SmsBank(name.trim(), aliases.lines().map(String::trim).filter(String::isNotBlank).distinct(),
                    old?.patterns.orEmpty())
                if (index < 0) save(rules.copy(banks = rules.banks + bank)) else updateBank(index, bank)
                bankEditor = null
            }, name.isNotBlank() && rules.banks.filterIndexed { i, _ -> i != index }.none { it.name.equals(name.trim(), true) }) {
                RulesField(name, { name = it }, "نام بانک")
                RulesField(aliases, { aliases = it }, "نام‌ها و فرستنده‌ها، هرکدام یک سطر", true)
            }
        }
        patternEditor?.let { index ->
            val bi = bankIndex
            val bank = bi?.let { rules.banks.getOrNull(it) }
            if (bank != null && bi != null) {
                val old = bank.patterns.getOrNull(index)
                var title by remember(index) { mutableStateOf(old?.title.orEmpty()) }
                var kind by remember(index) { mutableStateOf(old?.kind ?: "OUT") }
                var amount by remember(index) { mutableStateOf(old?.amountLabel ?: "مبلغ") }
                var account by remember(index) { mutableStateOf(old?.accountLabel.orEmpty()) }
                var excluded by remember(index) { mutableStateOf(old?.excludedLabel.orEmpty()) }
                EditRulesDialog(if (old == null) "قاعده جدید" else "ویرایش قاعده", { patternEditor = null }, {
                    val p = SmsPattern(title.trim(), kind, amount.trim(), account.trim(), excluded.trim())
                    val patterns = if (index < 0) bank.patterns + p else bank.patterns.toMutableList().apply { set(index, p) }
                    updateBank(bi, bank.copy(patterns = patterns)); patternEditor = null
                }, title.isNotBlank() && amount.isNotBlank() &&
                    bank.patterns.filterIndexed { i, _ -> i != index }.none { it.title.trim() == title.trim() }) {
                    RulesField(title, { title = it }, "عنوان دقیق پیامک")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = kind == "IN", onClick = { kind = "IN" }, label = { Text("واریز") })
                        FilterChip(selected = kind == "OUT", onClick = { kind = "OUT" }, label = { Text("برداشت") })
                    }
                    RulesField(amount, { amount = it }, "برچسب مبلغ")
                    RulesField(account, { account = it }, "برچسب حساب، اختیاری")
                    RulesField(excluded, { excluded = it }, "برچسب متناقض، اختیاری")
                    val draft = SmsPattern(title.trim(), kind, amount.trim(), account.trim(), excluded.trim())
                    val patterns = if (index < 0) bank.patterns + draft else bank.patterns.toMutableList().apply { set(index, draft) }
                    val banks = rules.banks.toMutableList().apply { set(bi, bank.copy(patterns = patterns)) }
                    if (title.isNotBlank() && amount.isNotBlank()) SmsRulePreview(rules.copy(banks = banks))
                }
            }
        }
        wordEditor?.let { key ->
            val initial = when (key) { "IN" -> rules.incoming; "OUT" -> rules.outgoing; else -> rules.verification }
            var words by remember(key) { mutableStateOf(initial.joinToString("\n")) }
            EditRulesDialog("ویرایش کلیدواژه‌ها", { wordEditor = null }, {
                val list = words.lines().map(String::trim).filter(String::isNotBlank).distinct()
                save(when (key) {
                    "IN" -> rules.copy(incoming = list)
                    "OUT" -> rules.copy(outgoing = list)
                    else -> rules.copy(verification = list)
                }); wordEditor = null
            }) {
                RulesField(words, { words = it }, "هر کلیدواژه در یک سطر", true)
                Text("حذف کلیدواژه‌های احراز هویت می‌تواند احتمال تشخیص اشتباه را افزایش دهد.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
        deleteAction?.let { action ->
            AlertDialog(onDismissRequest = { deleteAction = null }, title = { Text("تأیید تغییر") },
                text = { Text("این تغییر روی تشخیص پیامک‌های بعدی اثر می‌گذارد.") },
                confirmButton = { Button(onClick = { action(); deleteAction = null }) { Text("تأیید") } },
                dismissButton = { TextButton(onClick = { deleteAction = null }) { Text("انصراف") } })
        }
    }
}

@Composable
fun SenderAccountsSettings(accounts: List<Account>) {
    val context = LocalContext.current
    var mappings by remember { mutableStateOf(SmsRuleStore.senderAccounts(context)) }
    var editing by remember { mutableStateOf<String?>(null) }
    fun save(next: Map<String, Long>) { mappings = next; SmsRuleStore.saveSenderAccounts(context, next) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("شناسه دقیق فرستنده پیامک را به یک حساب وصل کن. هنگام بررسی پیامک، همان حساب پیشنهاد می‌شود.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (accounts.isEmpty()) Text("ابتدا یک حساب بانکی در بخش حساب‌ها بساز.")
        mappings.forEach { (sender, id) ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(sender, fontWeight = FontWeight.SemiBold)
                    Text(accounts.firstOrNull { it.id == id }?.title ?: "حساب حذف شده")
                    Row {
                        TextButton(onClick = { editing = sender }) { Text("ویرایش") }
                        TextButton(onClick = { save(mappings - sender) }) { Text("حذف", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
        OutlinedButton(onClick = { editing = "" }, enabled = accounts.isNotEmpty(),
            modifier = Modifier.fillMaxWidth()) { Text("اتصال فرستنده به حساب") }
        editing?.let { original ->
            var sender by remember(original) { mutableStateOf(original) }
            var accountId by remember(original) { mutableStateOf(mappings[original]) }
            val key = SmsRuleStore.senderKey(sender)
            EditRulesDialog("فرستنده و حساب", { editing = null }, {
                save((mappings - original) + (key to accountId!!)); editing = null
            }, key.isNotBlank() && accounts.any { it.id == accountId } && (key == original || key !in mappings)) {
                RulesField(sender, { sender = it }, "شناسه فرستنده پیامک")
                if (key in mappings && key != original) Text("این فرستنده قبلاً متصل شده است.", color = MaterialTheme.colorScheme.error)
                Text("حساب پیشنهادی")
                accounts.forEach { account ->
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        RadioButton(selected = accountId == account.id, onClick = { accountId = account.id })
                        Text(account.title)
                    }
                }
            }
        }
    }
}
