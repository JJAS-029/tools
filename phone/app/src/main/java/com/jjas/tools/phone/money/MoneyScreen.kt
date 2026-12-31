package com.jjas.tools.phone.money

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.jjas.tools.phone.brief.BriefText
import com.jjas.tools.phone.brief.P
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

private val ES = Locale("es", "MX")
private fun m(c: Long) = BriefText.money(c)

/** Everything the screen shows, read once per change. */
private data class MoneyState(
    val accounts: List<Account> = emptyList(), val categories: List<Category> = emptyList(), val txs: List<Tx> = emptyList(),
    val bal: Map<String, Long> = emptyMap(), val loaded: Boolean = false,
)

@Composable
fun MoneyScreen() {
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    var st by remember { mutableStateOf(MoneyState()) }
    LaunchedEffect(version) {
        st = withContext(Dispatchers.IO) {
            val db = MoneyDb.get(ctx)
            val acc = db.accounts(); val txs = db.txs()
            MoneyState(acc, db.categories(), txs, balances(acc, txs), true)
        }
    }
    var tab by remember { mutableIntStateOf(0) }
    var adding by remember { mutableStateOf(false) }
    var editCat by remember { mutableStateOf<Category?>(null) }
    var newCat by remember { mutableStateOf(false) }
    var editAcc by remember { mutableStateOf<Account?>(null) }
    var newAcc by remember { mutableStateOf(false) }
    val catById = remember(st) { st.categories.associateBy { it.id } }
    val accById = remember(st) { st.accounts.associateBy { it.id } }
    val today = LocalDate.now()
    val month = today.toString().take(7)
    val monthTx = remember(st) { st.txs.filter { it.date.startsWith(month) } }

    Box(Modifier.fillMaxSize().background(P.bg)) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Column {
                    Text(today.month.getDisplayName(TextStyle.FULL, ES).replaceFirstChar { it.uppercase() }, color = P.dim, fontSize = 13.sp)
                    Text("Dinero", color = P.text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                }
            }
            if (st.loaded && st.txs.isEmpty() && st.accounts.isEmpty()) item { ImportCard { version++ } }
            item {
                val total = st.accounts.filter { it.inTotal && !it.archived }.sumOf { st.bal[it.id] ?: 0 }
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                    .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF2F2A45), Color(0xFF1F1D29)))).padding(16.dp)) {
                    Column {
                        Text("Total en tus cuentas", color = P.dim, fontSize = 12.sp)
                        Text(m(total), color = P.text, fontSize = 36.sp, fontWeight = FontWeight.Bold)
                        Row(Modifier.padding(top = 8.dp)) {
                            Column(Modifier.weight(1f)) {
                                Text("Ingresos del mes", color = P.dim, fontSize = 12.sp)
                                Text("+" + m(monthTx.filter { it.type == "in" }.sumOf { it.amount }), color = P.green, fontWeight = FontWeight.Bold)
                            }
                            Column(Modifier.weight(1f)) {
                                Text("Gastos del mes", color = P.dim, fontSize = 12.sp)
                                Text("−" + m(monthTx.filter { it.type == "out" }.sumOf { it.amount }), color = P.red, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Movimientos", "Cuentas", "Categorías").forEachIndexed { i, s -> Pill(s, tab == i) { tab = i } }
                }
            }
            when (tab) {
                0 -> {
                    val byDay = st.txs.take(400).groupBy { it.date }
                    byDay.forEach { (day, list) ->
                        item(key = "d$day") {
                            val net = list.sumOf { if (it.type == "in") it.amount else if (it.type == "out") -it.amount else 0 }
                            Text(dayTitle(day) + " · " + (if (net >= 0) "+" else "−") + m(Math.abs(net)), color = P.dim, fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
                        }
                        item(key = "l$day") {
                            Card { Column { list.forEach { TxRow(it, catById, accById) } } }
                        }
                    }
                    if (st.txs.size > 400) item { Text("Mostrando los últimos 400 movimientos de ${st.txs.size}.", color = P.dim, fontSize = 12.sp) }
                }
                1 -> {
                    val groups = listOf(
                        "Débito y efectivo" to st.accounts.filter { !it.archived && it.kind != "credit" },
                        "Crédito" to st.accounts.filter { !it.archived && it.kind == "credit" },
                        "Archivadas" to st.accounts.filter { it.archived },
                    ).filter { it.second.isNotEmpty() }
                    groups.forEach { (title, list) ->
                        item { Text(title, color = P.dim, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp)) }
                        item {
                            Card {
                                Column {
                                    list.forEach { a ->
                                        val b = st.bal[a.id] ?: 0
                                        Row(Modifier.fillMaxWidth().clickable { editAcc = a }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Emoji(a.icon, Color(a.color.toInt()).copy(alpha = .35f))
                                            Spacer(Modifier.width(12.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(a.name, color = P.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                                if (!a.inTotal) Text("no cuenta en el total", color = P.dim, fontSize = 11.5.sp)
                                            }
                                            Text((if (b < 0) "−" else "") + m(Math.abs(b)), color = if (b < 0) P.red else P.text, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text("＋ Nueva cuenta", color = P.violet, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(P.card).clickable { newAcc = true }.padding(horizontal = 18.dp, vertical = 12.dp))
                    }
                }
                else -> {
                    listOf("out" to "Gastos", "in" to "Ingresos").forEach { (type, title) ->
                        item { Text(title, color = P.dim, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp)) }
                        item {
                            Card {
                                Column {
                                    st.categories.filter { it.type == type && !it.archived }.forEach { k ->
                                        val spent = monthTx.filter { it.category == k.id }.sumOf { it.amount }
                                        Column(Modifier.fillMaxWidth().clickable { editCat = k }.padding(vertical = 8.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Emoji(k.icon, Color(k.color.toInt()).copy(alpha = .35f))
                                                Spacer(Modifier.width(12.dp))
                                                Text(k.name, color = P.text, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                                                Text(m(spent) + if (k.limit > 0) " / " + m(k.limit) else "", color = P.dim, fontSize = 13.sp)
                                            }
                                            if (k.limit > 0) Bar(spent.toFloat() / k.limit, if (spent > k.limit) P.pink else Color(k.color.toInt()), Modifier.padding(top = 6.dp, start = 52.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        Text("＋ Nueva categoría", color = P.violet, fontWeight = FontWeight.Bold, fontSize = 15.sp,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(P.card).clickable { newCat = true }.padding(horizontal = 18.dp, vertical = 12.dp))
                    }
                    val archived = st.categories.filter { it.archived }
                    if (archived.isNotEmpty()) item {
                        Text("Archivadas: " + archived.joinToString(", ") { it.name }, color = P.dim, fontSize = 12.sp)
                    }
                }
            }
        }
        // + new movement
        Box(Modifier.align(Alignment.BottomEnd).padding(18.dp).size(62.dp).clip(RoundedCornerShape(20.dp)).background(P.violet)
            .clickable { if (st.accounts.none { !it.archived }) { tab = 1; newAcc = true } else adding = true }, contentAlignment = Alignment.Center) {
            Text("+", color = Color(0xFF381E72), fontSize = 30.sp)
        }
    }

    if (adding) AddTxDialog(st, onDone = { adding = false; version++ })
    if (newAcc || editAcc != null) AccountDialog(editAcc, editAcc?.let { st.bal[it.id] }, st.accounts.size,
        onDone = { newAcc = false; editAcc = null; MoneyDb.refresh(ctx); version++ })
    if (newCat || editCat != null) CategoryDialog(editCat, st.categories.size, onDone = { newCat = false; editCat = null; version++ })
}

private fun dayTitle(d: String): String {
    val date = runCatching { LocalDate.parse(d) }.getOrNull() ?: return d
    val today = LocalDate.now()
    return when (date) {
        today -> "Hoy"
        today.minusDays(1) -> "Ayer"
        else -> date.dayOfWeek.getDisplayName(TextStyle.FULL, ES).replaceFirstChar { it.uppercase() } + " ${date.dayOfMonth} " +
            date.month.getDisplayName(TextStyle.SHORT, ES) + if (date.year != today.year) " ${date.year}" else ""
    }
}

@Composable
private fun TxRow(t: Tx, cats: Map<String, Category>, accs: Map<String, Account>) {
    val k = t.category?.let { cats[it] }
    val title = when (t.type) { "move" -> "Transferencia"; else -> k?.name ?: "Sin categoría" }
    val sub = when (t.type) {
        "move" -> "${accs[t.account]?.name ?: "?"} → ${accs[t.toAccount]?.name ?: "?"}"
        else -> listOf(t.note, accs[t.account]?.name.orEmpty()).filter { it.isNotBlank() }.joinToString(" · ")
    }
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Emoji(if (t.type == "move") "🔁" else k?.icon ?: "💰", (k?.color?.let { Color(it.toInt()) } ?: P.dim).copy(alpha = .3f))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = P.text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (sub.isNotEmpty()) Text(sub, color = P.dim, fontSize = 11.5.sp, maxLines = 1)
        }
        Text(when (t.type) { "out" -> "−"; "in" -> "+"; else -> "" } + m(t.amount),
            color = when (t.type) { "out" -> P.red; "in" -> P.green; else -> P.dim }, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(P.card).padding(horizontal = 15.dp, vertical = 7.dp)) { content() }
}

@Composable
private fun Emoji(e: String, bg: Color) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(bg), contentAlignment = Alignment.Center) { Text(e, fontSize = 19.sp) }
}

@Composable
private fun Pill(text: String, on: Boolean, click: () -> Unit) {
    Text(text, color = if (on) Color(0xFF381E72) else P.dim, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) P.violet else Color(0xFF2B2930)).clickable(onClick = click)
            .padding(horizontal = 13.dp, vertical = 8.dp))
}

@Composable
private fun Bar(frac: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(9.dp)).background(color.copy(alpha = .18f))) {
        Box(Modifier.fillMaxWidth(frac.coerceIn(0.02f, 1f)).height(7.dp).clip(RoundedCornerShape(9.dp)).background(color))
    }
}

/** First time: bring the «Gestor de gastos» history. */
@Composable
fun ImportCard(done: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val sum by MoneyDb.summary.collectAsState()
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) { busy = true; scope.launch { MoneyDb.importBackup(ctx, uri); busy = false; done() } }
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(P.agendaBg).padding(16.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Trae tu historial", color = P.agendaFg, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Elige el respaldo de Gestor de gastos (.mmbackup). Se lee aquí en el cel y no sale de él. Si importas otra vez, se reemplaza lo importado; lo que agregaste aquí se queda.",
                color = P.agendaFg, fontSize = 13.sp)
            Text(if (busy) "Importando…" else "Elegir respaldo", color = Color(0xFF4A1D00), fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(P.peach).clickable(enabled = !busy) { pick.launch(arrayOf("*/*")) }
                    .padding(horizontal = 18.dp, vertical = 10.dp))
            if (sum.message.isNotEmpty()) Text(sum.message, color = P.agendaFg, fontSize = 13.sp)
        }
    }
}

private val EMOJIS = listOf("🍔", "☕", "🛒", "🍎", "🚇", "🚕", "🚲", "🚗", "🏠", "💡", "📱", "🌐", "👕", "👟", "🎬", "🎵", "🎮", "🏋️",
    "❤️", "💊", "🎓", "🐾", "🎁", "✈️", "🔧", "📦", "🧽", "💼", "📈", "🏦", "💳", "💵", "↩️", "⋯")
private val COLORS = listOf(0xFFFFB68AL, 0xFFD0BCFFL, 0xFF9ECAFFL, 0xFFA8DAB5L, 0xFFFFB1C8L, 0xFFFFD58AL, 0xFF80DEEAL, 0xFFCAC4D0L)

/** New or edit category: name, spending/income, icon, color, monthly limit, archive. */
@Composable
private fun CategoryDialog(k: Category?, count: Int, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(k?.name ?: "") }
    var type by remember { mutableStateOf(k?.type ?: "out") }
    var icon by remember { mutableStateOf(k?.icon ?: "🛒") }
    var color by remember { mutableStateOf(k?.color ?: COLORS[0]) }
    var limit by remember { mutableStateOf(k?.limit?.takeIf { it > 0 }?.let { (it / 100).toString() } ?: "") }
    var archived by remember { mutableStateOf(k?.archived ?: false) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (k == null) "Nueva categoría" else "Editar categoría") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(24) }, label = { Text("Nombre") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill("Gasto", type == "out") { type = "out" }; Pill("Ingreso", type == "in") { type = "in" }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    EMOJIS.forEach { e ->
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (e == icon) Color(color.toInt()) else Color(0x22FFFFFF))
                            .clickable { icon = e }, contentAlignment = Alignment.Center) { Text(e, fontSize = 18.sp) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    COLORS.forEach { c ->
                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(c.toInt())).clickable { color = c }) {
                            if (c == color) Text("✓", color = Color.Black, modifier = Modifier.align(Alignment.Center))
                        }
                    }
                }
                if (type == "out") OutlinedTextField(limit, { limit = it.filter(Char::isDigit).take(7) }, label = { Text("Límite al mes (pesos, opcional)") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                if (k != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Archivada (ya no sale al agregar)", Modifier.weight(1f)); Switch(archived, { archived = it })
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                MoneyDb.get(ctx).saveCategory(Category(k?.id ?: UUID.randomUUID().toString(), name.trim(), type, icon, color,
                    if (type == "out") (limit.toLongOrNull() ?: 0) * 100 else 0, k?.position ?: count, archived))
                onDone()
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancelar") } },
    )
}

private val ACC_EMOJIS = listOf("💵", "👛", "💳", "🏦", "💜", "🟢", "🔷", "📲", "🐷", "📈", "🔒", "🪙")
private val KINDS = listOf("debit" to "Débito", "cash" to "Efectivo", "credit" to "Crédito")

/** New or edit account: name, kind, icon, color, current balance, counts in the total, archived. */
@Composable
private fun AccountDialog(a: Account?, balance: Long?, count: Int, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(a?.name ?: "") }
    var kind by remember { mutableStateOf(a?.kind ?: "debit") }
    var icon by remember { mutableStateOf(a?.icon ?: "💳") }
    var color by remember { mutableStateOf(a?.color ?: COLORS[1]) }
    val cur = balance ?: 0
    var neg by remember { mutableStateOf(cur < 0) }
    var bal by remember { mutableStateOf(if (a == null) "" else "%d.%02d".format(Math.abs(cur) / 100, Math.abs(cur) % 100)) }
    var inTotal by remember { mutableStateOf(a?.inTotal ?: true) }
    var archived by remember { mutableStateOf(a?.archived ?: false) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (a == null) "Nueva cuenta" else "Editar cuenta") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(24) }, label = { Text("Nombre (Nu, Cartera…)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { KINDS.forEach { (k, s) -> Pill(s, kind == k) { kind = k; if (k == "credit") neg = true } } }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    ACC_EMOJIS.forEach { e ->
                        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (e == icon) Color(color.toInt()) else Color(0x22FFFFFF))
                            .clickable { icon = e }, contentAlignment = Alignment.Center) { Text(e, fontSize = 18.sp) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    COLORS.forEach { c ->
                        Box(Modifier.size(28.dp).clip(CircleShape).background(Color(c.toInt())).clickable { color = c }) {
                            if (c == color) Text("✓", color = Color.Black, modifier = Modifier.align(Alignment.Center))
                        }
                    }
                }
                OutlinedTextField(bal, { bal = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12) },
                    label = { Text(if (kind == "credit") "Lo que debes hoy" else "Saldo de hoy") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                if (kind != "credit") Row(verticalAlignment = Alignment.CenterVertically) { Text("Está en negativo", Modifier.weight(1f)); Switch(neg, { neg = it }) }
                Row(verticalAlignment = Alignment.CenterVertically) { Text("Cuenta en el total", Modifier.weight(1f)); Switch(inTotal, { inTotal = it }) }
                if (a != null) Row(verticalAlignment = Alignment.CenterVertically) { Text("Archivada", Modifier.weight(1f)); Switch(archived, { archived = it }) }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                val want = (evalCents(bal) ?: 0).let { if (neg || kind == "credit") -it else it }
                // Balance = opening + movements: move the opening so today's balance is what you wrote
                val opening = (a?.opening ?: 0) + (want - cur)
                MoneyDb.get(ctx).saveAccount(Account(a?.id ?: UUID.randomUUID().toString(), name.trim(), icon, color, kind, opening,
                    inTotal, archived, a?.position ?: count))
                onDone()
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancelar") } },
    )
}

/** New movement: type, amount with its own keypad (adds and subtracts), account, category, day, note. */
@Composable
private fun AddTxDialog(st: MoneyState, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var type by remember { mutableStateOf("out") }
    var expr by remember { mutableStateOf("") }
    val accounts = st.accounts.filter { !it.archived }
    // The account used most lately goes first
    val recentAcc = remember(st) { st.txs.take(60).groupingBy { it.account }.eachCount() }
    val accSorted = accounts.sortedByDescending { recentAcc[it.id] ?: 0 }
    var acc by remember { mutableStateOf(accSorted.firstOrNull()?.id) }
    var to by remember { mutableStateOf<String?>(null) }
    var cat by remember { mutableStateOf<String?>(null) }
    var dayBack by remember { mutableIntStateOf(0) }
    var note by remember { mutableStateOf("") }
    val amount = evalCents(expr)
    val recentCat = remember(st) { st.txs.take(200).mapNotNull { it.category }.groupingBy { it }.eachCount() }
    val cats = st.categories.filter { it.type == type && !it.archived }.sortedByDescending { recentCat[it.id] ?: 0 }

    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(P.bg).statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill("Gasto", type == "out") { type = "out"; cat = null }
                Pill("Ingreso", type == "in") { type = "in"; cat = null }
                Pill("Transferencia", type == "move") { type = "move"; cat = null }
                Spacer(Modifier.weight(1f))
                Text("✕", color = P.dim, fontSize = 22.sp, modifier = Modifier.clickable(onClick = onDone).padding(6.dp))
            }
            Text(if (expr.isEmpty()) "$0" else "$" + expr, color = when (type) { "out" -> P.red; "in" -> P.green; else -> P.text },
                fontSize = 46.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            if (expr.any { it == '+' || it == '-' } && amount != null) Text("= " + m(amount), color = P.dim, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Hoy", "Ayer", "Antier").forEachIndexed { i, s -> Pill(s, dayBack == i) { dayBack = i } }
            }
            Text(if (type == "move") "De la cuenta" else "Cuenta", color = P.dim, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                accSorted.take(10).forEach { a -> Pill(a.icon + " " + a.name, acc == a.id) { acc = a.id } }
            }
            if (type == "move") {
                Text("A la cuenta", color = P.dim, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    accSorted.filter { it.id != acc }.take(10).forEach { a -> Pill(a.icon + " " + a.name, to == a.id) { to = a.id } }
                }
            } else {
                Text("Categoría", color = P.dim, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    cats.take(12).forEach { k ->
                        Column(Modifier.width(70.dp).clickable { cat = k.id }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(if (cat == k.id) Color(k.color.toInt()) else Color(0xFF2B2930)),
                                contentAlignment = Alignment.Center) { Text(k.icon, fontSize = 20.sp) }
                            Text(k.name, color = P.dim, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
            OutlinedTextField(note, { note = it.take(60) }, label = { Text("Nota (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            val keys = listOf("1", "2", "3", "⌫", "4", "5", "6", "+", "7", "8", "9", "-", ".", "0")
            keys.chunked(4).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { k ->
                        Box(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(18.dp))
                            .background(if (k in listOf("⌫", "+", "-")) Color(0xFF4A4458) else Color(0xFF2B2930))
                            .clickable { expr = if (k == "⌫") expr.dropLast(1) else (expr + k).take(24) }, contentAlignment = Alignment.Center) {
                            Text(k, color = P.text, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (row.size == 2) {
                        val ok = amount != null && amount > 0 && acc != null && (type != "move" || to != null)
                        Box(Modifier.weight(2f).height(52.dp).clip(RoundedCornerShape(18.dp)).background(if (ok) P.violet else Color(0xFF2B2930))
                            .clickable(enabled = ok) {
                                val now = LocalTime.now()
                                MoneyDb.get(ctx).add(Tx(UUID.randomUUID().toString(), type, amount!!, acc!!, toAccount = if (type == "move") to else null,
                                    category = if (type == "move") null else cat, date = LocalDate.now().minusDays(dayBack.toLong()).toString(),
                                    time = if (dayBack == 0) "%02d:%02d".format(now.hour, now.minute) else null, note = note.trim(), source = "manual"))
                                MoneyDb.refresh(ctx)
                                onDone()
                            }, contentAlignment = Alignment.Center) {
                            Text("Guardar", color = if (ok) Color(0xFF381E72) else P.dim, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

/** «120+35.50-10» → cents; null if it doesn't make sense. Pure. */
fun evalCents(expr: String): Long? {
    if (expr.isBlank()) return null
    var total = 0L; var sign = 1; var cur = StringBuilder()
    fun flush(): Boolean {
        if (cur.isEmpty()) return true
        val s = cur.toString()
        if (s.count { it == '.' } > 1) return false
        val parts = s.split('.')
        val pesos = parts[0].ifEmpty { "0" }.toLongOrNull() ?: return false
        val cents = parts.getOrNull(1)?.take(2)?.padEnd(2, '0')?.toLongOrNull() ?: 0
        total += sign * (pesos * 100 + cents); cur = StringBuilder(); return true
    }
    for (ch in expr) when (ch) {
        '+', '-' -> { if (!flush()) return null; sign = if (ch == '+') 1 else -1 }
        else -> cur.append(ch)
    }
    if (!flush()) return null
    return total
}
