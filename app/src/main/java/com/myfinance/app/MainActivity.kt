package com.myfinance.app

import android.os.Bundle
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.*
import androidx.room.withTransaction
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: String,
    val openingPaise: Long = 0
)

@Entity(
    tableName = "transactions",
    indices = [Index("accountId"), Index("dateMillis")]
)
data class TransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val amountPaise: Long,
    val type: String, // INCOME or EXPENSE
    val category: String,
    val accountId: Long,
    val dateMillis: Long = System.currentTimeMillis(),
    val note: String = ""
)

@Entity(tableName = "budgets")
data class BudgetEntity(
    @PrimaryKey val category: String,
    val limitPaise: Long
)

@Dao
interface FinanceDao {
    @Query("SELECT * FROM accounts ORDER BY id")
    fun accounts(): Flow<List<AccountEntity>>

    @Query("SELECT * FROM transactions ORDER BY dateMillis DESC")
    fun transactions(): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM budgets ORDER BY category")
    fun budgets(): Flow<List<BudgetEntity>>

    @Insert suspend fun addAccount(account: AccountEntity): Long
    @Insert suspend fun addTransaction(transaction: TransactionEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveBudget(budget: BudgetEntity)

    @Query("SELECT COUNT(*) FROM accounts")
    suspend fun accountCount(): Int

    @Query("SELECT * FROM accounts WHERE id = :id LIMIT 1")
    suspend fun account(id: Long): AccountEntity?
}

@Database(
    entities = [AccountEntity::class, TransactionEntity::class, BudgetEntity::class],
    version = 1,
    exportSchema = false
)
abstract class FinanceDatabase : RoomDatabase() {
    abstract fun dao(): FinanceDao
}

class FinanceViewModel(private val dao: FinanceDao) : ViewModel() {
    val accounts = dao.accounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val transactions = dao.transactions().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val budgets = dao.budgets().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            if (dao.accountCount() == 0) {
                dao.addAccount(AccountEntity(name = "Cash", type = "Cash"))
                dao.addAccount(AccountEntity(name = "Main Bank", type = "Bank"))
                dao.addAccount(AccountEntity(name = "UPI", type = "UPI"))
            }
            if (dao.budgets().first().isEmpty()) {
                dao.saveBudget(BudgetEntity("Groceries", 500000))
                dao.saveBudget(BudgetEntity("Fuel", 300000))
                dao.saveBudget(BudgetEntity("Food", 200000))
                dao.saveBudget(BudgetEntity("Personal", 200000))
            }
        }
    }

    fun addTransaction(
        title: String, amountRupees: String, type: String,
        category: String, accountId: Long, note: String
    ) {
        val amount = amountRupees.toBigDecimalOrNull()
            ?.movePointRight(2)?.toLong() ?: return
        if (amount <= 0) return
        viewModelScope.launch {
            dao.addTransaction(
                TransactionEntity(
                    title = title.ifBlank { category },
                    amountPaise = amount,
                    type = type,
                    category = category,
                    accountId = accountId,
                    note = note
                )
            )
        }
    }

    fun addAccount(name: String, type: String) {
        if (name.isBlank()) return
        viewModelScope.launch { dao.addAccount(AccountEntity(name = name, type = type)) }
    }

    fun saveBudget(category: String, amount: String) {
        val paise = amount.toBigDecimalOrNull()?.movePointRight(2)?.toLong() ?: return
        if (category.isBlank() || paise <= 0) return
        viewModelScope.launch { dao.saveBudget(BudgetEntity(category.trim(), paise)) }
    }
}

class FinanceViewModelFactory(private val dao: FinanceDao) : androidx.lifecycle.ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = FinanceViewModel(dao) as T
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = Room.databaseBuilder(applicationContext, FinanceDatabase::class.java, "my_finance.db").build()
        setContent {
            var dark by remember { mutableStateOf(false) }
            val vm: FinanceViewModel = viewModel(factory = FinanceViewModelFactory(db.dao()))
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                FinanceApp(vm, dark, onThemeChange = { dark = it })
            }
        }
    }
}

private enum class Tab(val label: String) {
    HOME("Home"), ACTIVITY("Activity"), BUDGET("Budget"), ACCOUNTS("Accounts"), MORE("More")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinanceApp(vm: FinanceViewModel, dark: Boolean, onThemeChange: (Boolean) -> Unit) {
    var tab by remember { mutableStateOf(Tab.HOME) }
    var showAdd by remember { mutableStateOf(false) }
    val accounts by vm.accounts.collectAsState()
    val txs by vm.transactions.collectAsState()
    val budgets by vm.budgets.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("MY FINANCE", fontWeight = FontWeight.Bold)
                        Text("Your personal money manager", style = MaterialTheme.typography.labelSmall)
                    }
                },
                actions = {
                    IconButton(onClick = { showAdd = true }) {
                        Icon(Icons.Default.Add, contentDescription = "Add transaction")
                    }
                }
            )
        },
        floatingActionButton = {
            if (tab == Tab.HOME || tab == Tab.ACTIVITY) {
                ExtendedFloatingActionButton(
                    onClick = { showAdd = true },
                    icon = { Icon(Icons.Default.Add, null) },
                    text = { Text("Add transaction") }
                )
            }
        },
        bottomBar = {
            NavigationBar {
                listOf(Tab.HOME, Tab.ACTIVITY, Tab.BUDGET, Tab.ACCOUNTS, Tab.MORE).forEach { item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item },
                        icon = {
                            Icon(
                                when (item) {
                                    Tab.HOME -> Icons.Default.Home
                                    Tab.ACTIVITY -> Icons.Default.ReceiptLong
                                    Tab.BUDGET -> Icons.Default.PieChart
                                    Tab.ACCOUNTS -> Icons.Default.AccountBalanceWallet
                                    Tab.MORE -> Icons.Default.MoreHoriz
                                }, contentDescription = item.label
                            )
                        },
                        label = { Text(item.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (tab) {
                Tab.HOME -> DashboardScreen(txs, accounts)
                Tab.ACTIVITY -> ActivityScreen(txs)
                Tab.BUDGET -> BudgetScreen(txs, budgets, onSave = vm::saveBudget)
                Tab.ACCOUNTS -> AccountsScreen(accounts, txs, onAdd = vm::addAccount)
                Tab.MORE -> MoreScreen(dark, onThemeChange)
            }
        }
    }

    if (showAdd) {
        AddTransactionDialog(
            accounts = accounts,
            onDismiss = { showAdd = false },
            onSave = { title, amount, type, category, accountId, note ->
                vm.addTransaction(title, amount, type, category, accountId, note)
                showAdd = false
            }
        )
    }
}

private fun money(paise: Long): String {
    val rupees = paise / 100.0
    return NumberFormat.getCurrencyInstance(Locale("en", "IN")).format(rupees)
}

@Composable
fun DashboardScreen(txs: List<TransactionEntity>, accounts: List<AccountEntity>) {
    val now = java.util.Calendar.getInstance()
    val monthTx = txs.filter {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = it.dateMillis }
        c.get(java.util.Calendar.MONTH) == now.get(java.util.Calendar.MONTH) &&
            c.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR)
    }
    val income = monthTx.filter { it.type == "INCOME" }.sumOf { it.amountPaise }
    val expense = monthTx.filter { it.type == "EXPENSE" }.sumOf { it.amountPaise }
    val balance = accounts.sumOf { it.openingPaise } +
        txs.sumOf { if (it.type == "INCOME") it.amountPaise else -it.amountPaise }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Your financial overview", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("This month", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("TOTAL ACCOUNT BALANCE", style = MaterialTheme.typography.labelMedium)
                    Text(money(balance), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                    Text("Calculated from manually recorded transactions", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SummaryCard("Income", income, Icons.Default.TrendingUp, Modifier.weight(1f), true)
                SummaryCard("Expenses", expense, Icons.Default.TrendingDown, Modifier.weight(1f), false)
            }
        }
        item {
            Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Monthly cash flow", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text(money(income - expense), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text("Income received minus expenses recorded", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { Text("Recent transactions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
        if (txs.isEmpty()) {
            item { EmptyState("No transactions yet", "Tap Add transaction to record your first income or expense.") }
        } else {
            items(txs.take(6), key = { it.id }) { TransactionRow(it) }
        }
    }
}

@Composable
fun SummaryCard(title: String, amount: Long, icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier, positive: Boolean) {
    Card(modifier = modifier, shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, tint = if (positive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(money(amount), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun ActivityScreen(txs: List<TransactionEntity>) {
    var filter by remember { mutableStateOf("All") }
    val filtered = when (filter) {
        "Income" -> txs.filter { it.type == "INCOME" }
        "Expenses" -> txs.filter { it.type == "EXPENSE" }
        else -> txs
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Transactions", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("All", "Income", "Expenses").forEach {
                FilterChip(selected = filter == it, onClick = { filter = it }, label = { Text(it) })
            }
        }
        Spacer(Modifier.height(8.dp))
        if (filtered.isEmpty()) EmptyState("Nothing to show", "Your transactions will appear here.")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(filtered, key = { it.id }) { TransactionRow(it) }
        }
    }
}

@Composable
fun TransactionRow(tx: TransactionEntity) {
    val positive = tx.type == "INCOME"
    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                Icon(if (positive) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward, null, Modifier.padding(10.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(tx.title, fontWeight = FontWeight.SemiBold)
                Text("${tx.category} · ${java.text.SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(java.util.Date(tx.dateMillis))}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                (if (positive) "+" else "−") + money(tx.amountPaise),
                color = if (positive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun AccountsScreen(accounts: List<AccountEntity>, txs: List<TransactionEntity>, onAdd: (String, String) -> Unit) {
    var add by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("My accounts", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { add = true }) { Icon(Icons.Default.Add, "Add account") }
        }
        Text("Cash, bank accounts and payment labels", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(accounts, key = { it.id }) { account ->
                val balance = account.openingPaise + txs.filter { it.accountId == account.id }
                    .sumOf { if (it.type == "INCOME") it.amountPaise else -it.amountPaise }
                Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            when (account.type) {
                                "Cash" -> Icons.Default.Payments
                                "UPI" -> Icons.Default.QrCode
                                else -> Icons.Default.AccountBalance
                            }, null, Modifier.size(30.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(account.name, fontWeight = FontWeight.SemiBold)
                            Text(account.type, style = MaterialTheme.typography.bodySmall)
                        }
                        Text(money(balance), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
    if (add) AddAccountDialog({ add = false }) { name, type -> onAdd(name, type); add = false }
}

@Composable
fun BudgetScreen(txs: List<TransactionEntity>, budgets: List<BudgetEntity>, onSave: (String, String) -> Unit) {
    var show by remember { mutableStateOf(false) }
    val now = java.util.Calendar.getInstance()
    val current = txs.filter {
        val c = java.util.Calendar.getInstance().apply { timeInMillis = it.dateMillis }
        it.type == "EXPENSE" && c.get(java.util.Calendar.MONTH) == now.get(java.util.Calendar.MONTH) &&
            c.get(java.util.Calendar.YEAR) == now.get(java.util.Calendar.YEAR)
    }
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Monthly budgets", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = { show = true }) { Icon(Icons.Default.Add, "Add budget") }
        }
        Text("Track spending against your category limits", color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        if (budgets.isEmpty()) EmptyState("No budgets", "Add a category budget to get started.")
        else LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(budgets, key = { it.category }) { budget ->
                val spent = current.filter { it.category.equals(budget.category, true) }.sumOf { it.amountPaise }
                val progress = (spent.toFloat() / budget.limitPaise.toFloat()).coerceIn(0f, 1f)
                Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row {
                            Text(budget.category, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            Text("${money(spent)} / ${money(budget.limitPaise)}", style = MaterialTheme.typography.bodySmall)
                        }
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Text(if (spent > budget.limitPaise) "Budget exceeded by ${money(spent - budget.limitPaise)}" else "${money(budget.limitPaise - spent)} remaining", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    if (show) AddBudgetDialog({ show = false }) { cat, amount -> onSave(cat, amount); show = false }
}

@Composable
fun MoreScreen(dark: Boolean, onThemeChange: (Boolean) -> Unit) {
    var theme by remember(dark) { mutableStateOf(if (dark) "Dark" else "Light") }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("More", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Card(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(16.dp)) {
                Text("Appearance", fontWeight = FontWeight.SemiBold)
                Text("Choose your preferred app theme", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !dark, onClick = { onThemeChange(false) }, label = { Text("Light") }, leadingIcon = { Icon(Icons.Default.LightMode, null) })
                    FilterChip(selected = dark, onClick = { onThemeChange(true) }, label = { Text("Dark") }, leadingIcon = { Icon(Icons.Default.DarkMode, null) })
                }
            }
        }
        MoreRow(Icons.Default.CreditCard, "EMI & loans", "Planned module")
        MoreRow(Icons.Default.Receipt, "Recurring bills", "Planned module")
        MoreRow(Icons.Default.Savings, "Savings goals", "Planned module")
        MoreRow(Icons.Default.AutoAwesome, "Finance AI", "Planned module")
        MoreRow(Icons.Default.FileDownload, "Export & backup", "Planned module")
        MoreRow(Icons.Default.Security, "Privacy & security", "Planned module")
        Text("My Finance · MVP 0.1.0", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun MoreRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String) {
    Card(shape = RoundedCornerShape(14.dp)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(title, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun EmptyState(title: String, subtitle: String) {
    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Inbox, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddTransactionDialog(
    accounts: List<AccountEntity>,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Long, String) -> Unit
) {
    var type by remember { mutableStateOf("EXPENSE") }
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Groceries") }
    var note by remember { mutableStateOf("") }
    var accountId by remember(accounts) { mutableLongStateOf(accounts.firstOrNull()?.id ?: 0L) }
    val categories = if (type == "INCOME") listOf("Salary", "Freelance", "Business", "Other income") else
        listOf("EMI", "Fuel", "Groceries", "Food", "Home", "Electricity", "Water", "Personal", "Relationship", "Travel", "Unexpected", "Other")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add transaction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = type == "EXPENSE", onClick = { type = "EXPENSE"; category = "Groceries" }, label = { Text("Expense") })
                    FilterChip(selected = type == "INCOME", onClick = { type = "INCOME"; category = "Salary" }, label = { Text("Income") })
                }
                OutlinedTextField(title, { title = it }, label = { Text("Title (optional)") }, singleLine = true)
                OutlinedTextField(amount, { amount = it }, label = { Text("Amount (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                Text("Category", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    categories.take(4).forEach { c ->
                        FilterChip(selected = category == c, onClick = { category = c }, label = { Text(c) })
                    }
                }
                var expanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
                    OutlinedTextField(
                        value = accounts.firstOrNull { it.id == accountId }?.name ?: "Select account",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Account") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier.menuAnchor().fillMaxWidth()
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        accounts.forEach { a ->
                            DropdownMenuItem(text = { Text("${a.name} (${a.type})") }, onClick = { accountId = a.id; expanded = false })
                        }
                    }
                }
                OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(
                enabled = amount.toBigDecimalOrNull() != null && (amount.toBigDecimalOrNull()?.signum() ?: 0) > 0 && accounts.isNotEmpty(),
                onClick = { onSave(title, amount, type, category, accountId, note) }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AddAccountDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var type by remember { mutableStateOf("Bank") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add account") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Account name") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Bank", "Cash", "UPI").forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t) })
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onSave(name, type) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun AddBudgetDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var category by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set monthly budget") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(category, { category = it }, label = { Text("Category") }, singleLine = true)
                OutlinedTextField(amount, { amount = it }, label = { Text("Limit (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
            }
        },
        confirmButton = { TextButton(enabled = category.isNotBlank() && amount.toBigDecimalOrNull() != null, onClick = { onSave(category, amount) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
