package com.paynest.app.ui

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.paynest.app.AppVM
import com.paynest.app.Screen
import com.paynest.app.data.Tx
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

// ---------- Root ----------

@Composable
fun PayNestApp(vm: AppVM, onScan: () -> Unit, onBiometric: () -> Unit) {
    val ctx = LocalContext.current
    LaunchedEffect(vm.toast) {
        vm.toast?.let {
            Toast.makeText(ctx, it, Toast.LENGTH_LONG).show()
            vm.toast = null
        }
    }
    val noBack = listOf(Screen.Boot, Screen.Login, Screen.Lock, Screen.SetPin, Screen.Home)
    BackHandler(enabled = vm.screen !in noBack) {
        vm.go(if (vm.screen == Screen.Otp) Screen.Login else Screen.Home)
    }
    val tabs = vm.screen in listOf(Screen.Home, Screen.History, Screen.Profile)

    Scaffold(containerColor = Bg, bottomBar = { if (tabs) BottomBar(vm) }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (vm.screen) {
                Screen.Boot -> BootScreen(vm)
                Screen.Login -> LoginScreen(vm)
                Screen.Otp -> OtpScreen(vm)
                Screen.SetPin -> SetPinScreen(vm)
                Screen.Lock -> LockScreen(vm, onBiometric)
                Screen.Home -> HomeScreen(vm, onScan)
                Screen.History -> HistoryScreen(vm)
                Screen.Profile -> ProfileScreen(vm)
                Screen.Send -> SendScreen(vm, onScan)
                Screen.Topup -> TopupScreen(vm)
                Screen.MyQr -> MyQrScreen(vm)
                Screen.ChangePin -> ChangePinScreen(vm)
            }
        }
    }
}

@Composable
fun BottomBar(vm: AppVM) {
    NavigationBar(containerColor = Color.White) {
        NavigationBarItem(
            selected = vm.screen == Screen.Home, onClick = { vm.go(Screen.Home) },
            icon = { Icon(Icons.Filled.Home, null) }, label = { Text("Home") }
        )
        NavigationBarItem(
            selected = vm.screen == Screen.History, onClick = { vm.go(Screen.History) },
            icon = { Icon(Icons.Filled.History, null) }, label = { Text("History") }
        )
        NavigationBarItem(
            selected = vm.screen == Screen.Profile, onClick = { vm.go(Screen.Profile) },
            icon = { Icon(Icons.Filled.Person, null) }, label = { Text("Profile") }
        )
    }
}

// ---------- Reusable pieces ----------

@Composable
fun BigButton(text: String, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(14.dp)
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
        else Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun Keypad(enabled: Boolean, onDigit: (String) -> Unit, onDelete: () -> Unit) {
    val rows = listOf(
        listOf("1", "2", "3"), listOf("4", "5", "6"),
        listOf("7", "8", "9"), listOf("", "0", "⌫")
    )
    Column {
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                r.forEach { k ->
                    Box(
                        Modifier.size(76.dp).clip(CircleShape)
                            .clickable(enabled = enabled && k.isNotEmpty()) {
                                if (k == "⌫") onDelete() else onDigit(k)
                            },
                        contentAlignment = Alignment.Center
                    ) { Text(k, fontSize = 26.sp, fontWeight = FontWeight.Medium) }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
fun PinEntry(
    title: String,
    subtitle: String,
    busy: Boolean,
    modifier: Modifier = Modifier.fillMaxSize(),
    extra: @Composable () -> Unit = {},
    onDone: (String) -> Unit
) {
    var pin by remember { mutableStateOf("") }
    LaunchedEffect(pin) {
        if (pin.length == 4) {
            onDone(pin)
            pin = ""
        }
    }
    Column(modifier.padding(horizontal = 24.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(24.dp))
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, color = Muted, textAlign = TextAlign.Center)
        Spacer(Modifier.height(28.dp))
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(4) { i ->
                Box(
                    Modifier.size(16.dp).clip(CircleShape)
                        .background(if (i < pin.length) Green else Color(0xFFCFE3DB))
                )
            }
        }
        extra()
        Spacer(Modifier.weight(1f))
        Keypad(enabled = !busy, onDigit = { if (pin.length < 4) pin += it }, onDelete = { pin = pin.dropLast(1) })
    }
}

fun fmt(s: String): String = try {
    val p = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        .apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(s.take(19))!!
    SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(p)
} catch (e: Exception) {
    s.take(16)
}

@Composable
fun TxRow(tx: Tx, myId: String) {
    val topup = tx.kind == "topup"
    val out = !topup && tx.senderId == myId
    val title = when {
        topup -> "Money added"
        out -> "Paid to ${tx.receiverName}"
        else -> "Received from ${tx.senderName}"
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(
                fmt(tx.createdAt) + if (tx.note.isNotBlank()) " · ${tx.note}" else "",
                color = Muted, fontSize = 12.sp
            )
        }
        Text(
            (if (out) "- " else "+ ") + rs(tx.amount),
            color = if (out) Red else Green, fontWeight = FontWeight.Bold
        )
    }
}

// ---------- Auth screens ----------

@Composable
fun BootScreen(vm: AppVM) {
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Text("PayNest", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = DeepGreen)
        Spacer(Modifier.height(20.dp))
        if (vm.busy) CircularProgressIndicator()
        else TextButton({ vm.start() }) { Text("Dobara try karo") }
    }
}

@Composable
fun LoginScreen(vm: AppVM) {
    var email by remember { mutableStateOf(vm.email) }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().background(HeaderBrush).padding(28.dp, 72.dp, 28.dp, 40.dp)) {
            Text("PayNest", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Text("Safe aur simple wallet payments", color = Color.White.copy(alpha = 0.8f))
        }
        Column(Modifier.padding(24.dp)) {
            Text("Email se login karo", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = email, onValueChange = { email = it.trim() },
                label = { Text("Email ID") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(20.dp))
            BigButton("OTP bhejo", email.contains("@") && email.contains("."), vm.busy) { vm.requestOtp(email) }
        }
    }
}

@Composable
fun OtpScreen(vm: AppVM) {
    var code by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Spacer(Modifier.height(48.dp))
        Text("OTP daalo", fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text("${vm.email} par code bheja gaya hai", color = Muted)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = code, onValueChange = { code = it.filter(Char::isDigit).take(8) },
            label = { Text("Email OTP") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(20.dp))
        BigButton("Verify karo", code.length >= 6, vm.busy) { vm.verify(code) }
        TextButton({ vm.requestOtp(vm.email) }) { Text("OTP dobara bhejo") }
        TextButton({ vm.go(Screen.Login) }) { Text("Email badlo") }
    }
}

@Composable
fun SetPinScreen(vm: AppVM) {
    var first by remember { mutableStateOf<String?>(null) }
    PinEntry(
        title = if (first == null) "Apna 4 digit PIN banao" else "PIN dobara daalo",
        subtitle = "Har payment par yahi PIN lagega. Kisi ko mat batana.",
        busy = vm.busy
    ) { p ->
        if (first == null) first = p
        else if (first == p) vm.setPin(p)
        else {
            first = null
            vm.toast = "PIN match nahi hua, dobara banao"
        }
    }
}

@Composable
fun LockScreen(vm: AppVM, onBiometric: () -> Unit) {
    PinEntry(
        title = "Welcome back" + (vm.profile?.name?.let { ", $it" } ?: ""),
        subtitle = "PayNest unlock karne ke liye PIN daalo",
        busy = vm.busy,
        extra = {
            TextButton(onBiometric) {
                Icon(Icons.Filled.Fingerprint, null)
                Spacer(Modifier.size(6.dp))
                Text("Fingerprint se unlock")
            }
        }
    ) { vm.unlock(it) }
}

// ---------- Main screens ----------

@Composable
fun ActionTile(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(54.dp).clip(CircleShape).background(Green.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = Green) }
        Spacer(Modifier.height(6.dp))
        Text(label, fontSize = 12.sp)
    }
}

@Composable
fun HomeScreen(vm: AppVM, onScan: () -> Unit) {
    val p = vm.profile ?: return
    var hide by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(Modifier.fillMaxWidth().background(HeaderBrush).padding(20.dp, 28.dp, 20.dp, 28.dp)) {
                Text("Hello, ${p.name}", color = Color.White.copy(alpha = 0.85f))
                Spacer(Modifier.height(14.dp))
                Text("Wallet balance", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                Text(
                    if (hide) "₹ ••••••" else rs(p.balance),
                    color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { hide = !hide }
                )
                Text("Tap karke chhupao / dikhao", color = Color.White.copy(alpha = 0.6f), fontSize = 11.sp)
            }
        }
        item {
            Card(
                Modifier.fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(4.dp)
            ) {
                Row(Modifier.fillMaxWidth().padding(vertical = 18.dp), Arrangement.SpaceEvenly) {
                    ActionTile(Icons.Filled.QrCodeScanner, "Scan & Pay", onScan)
                    ActionTile(Icons.Filled.Send, "Send") { vm.go(Screen.Send) }
                    ActionTile(Icons.Filled.Add, "Add money") { vm.go(Screen.Topup) }
                    ActionTile(Icons.Filled.QrCode, "My QR") { vm.go(Screen.MyQr) }
                }
            }
        }
        item { Text("Recent", Modifier.padding(16.dp, 4.dp), fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        if (vm.txs.isEmpty()) {
            item { Text("Abhi koi transaction nahi hai", Modifier.padding(16.dp), color = Muted) }
        }
        items(vm.txs.take(6)) { TxRow(it, p.id) }
        item {
            if (vm.txs.size > 6) TextButton({ vm.go(Screen.History) }, Modifier.padding(8.dp)) { Text("Sab dekho") }
        }
    }
}

@Composable
fun HistoryScreen(vm: AppVM) {
    val p = vm.profile ?: return
    Column(Modifier.fillMaxSize()) {
        Text("Transaction history", Modifier.padding(16.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
        if (vm.txs.isEmpty()) Text("Abhi koi transaction nahi hai", Modifier.padding(16.dp), color = Muted)
        LazyColumn { items(vm.txs) { TxRow(it, p.id) } }
    }
}

@Composable
fun ProfileScreen(vm: AppVM) {
    val p = vm.profile ?: return
    var edit by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(p.name) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(
            Modifier.fillMaxWidth().background(HeaderBrush).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(72.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                Text(p.name.take(1).uppercase(), fontSize = 30.sp, fontWeight = FontWeight.Bold, color = DeepGreen)
            }
            Spacer(Modifier.height(10.dp))
            Text(p.name, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text(p.email, color = Color.White.copy(alpha = 0.8f))
        }
        Column(Modifier.padding(16.dp)) {
            InfoRow("Wallet ID", p.walletId)
            InfoRow("Email", p.email)
            Spacer(Modifier.height(12.dp))
            OutlinedButton({ edit = true }, Modifier.fillMaxWidth()) { Text("Naam badlo") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton({ vm.go(Screen.ChangePin) }, Modifier.fillMaxWidth()) { Text("PIN badlo") }
            Spacer(Modifier.height(8.dp))
            Button(
                { vm.logout() }, Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = Red)
            ) { Text("Logout") }
        }
    }
    if (edit) {
        AlertDialog(
            onDismissRequest = { edit = false },
            confirmButton = { TextButton({ vm.updateName(name); edit = false }) { Text("Save") } },
            dismissButton = { TextButton({ edit = false }) { Text("Cancel") } },
            title = { Text("Naam badlo") },
            text = { OutlinedTextField(name, { name = it.take(30) }, singleLine = true) }
        )
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Column(Modifier.padding(vertical = 8.dp)) {
        Text(label, color = Muted, fontSize = 12.sp)
        Text(value, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun ChangePinScreen(vm: AppVM) {
    var old by remember { mutableStateOf<String?>(null) }
    var new by remember { mutableStateOf<String?>(null) }
    when {
        old == null -> PinEntry("Purana PIN daalo", "Pehle purana PIN confirm karo", vm.busy) { old = it }
        new == null -> PinEntry("Naya PIN daalo", "4 digit ka naya PIN", vm.busy) { new = it }
        else -> PinEntry("Naya PIN dobara daalo", "Confirm karo", vm.busy) { p ->
            if (p == new) vm.changePin(old!!, p) { old = null; new = null }
            else {
                new = null
                vm.toast = "PIN match nahi hua"
            }
        }
    }
}

// ---------- Send money ----------

@Composable
fun SendScreen(vm: AppVM, onScan: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    var wallet by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var toName by remember { mutableStateOf("") }

    LaunchedEffect(vm.prefillWallet) {
        if (vm.prefillWallet.isNotBlank()) {
            wallet = vm.prefillWallet
            vm.prefillWallet = ""
        }
    }
    val amt = amount.toDoubleOrNull() ?: 0.0

    when (step) {
        0 -> Column(Modifier.fillMaxSize().padding(20.dp)) {
            Text("Paisa bhejo", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                wallet, { wallet = it.filter(Char::isDigit).take(10) },
                label = { Text("Receiver Wallet ID (10 digit)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                trailingIcon = {
                    TextButton(onScan) { Icon(Icons.Filled.QrCodeScanner, null, tint = Green) }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                amount, { amount = it.filter { c -> c.isDigit() || c == '.' }.take(9) },
                label = { Text("Amount (₹)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                note, { note = it.take(60) }, label = { Text("Note (optional)") },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text("Balance: " + rs(vm.profile?.balance ?: 0.0), color = Muted, fontSize = 13.sp)
            Spacer(Modifier.height(20.dp))
            BigButton("Aage badho", wallet.length == 10 && amt > 0, vm.busy) {
                if (amt > (vm.profile?.balance ?: 0.0)) vm.toast = "Balance kam hai"
                else vm.lookup(wallet) { n -> toName = n; step = 1 }
            }
        }

        1 -> Column(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxWidth().background(HeaderBrush).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Paying to", color = Color.White.copy(alpha = 0.8f))
                Text(toName, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Text(rs(amt), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            }
            PinEntry(
                title = "PIN daalo", subtitle = "Payment confirm karne ke liye",
                busy = vm.busy, modifier = Modifier.weight(1f).fillMaxWidth()
            ) { pin -> vm.send(wallet, amt, note, pin) { step = 2 } }
        }

        else -> Column(
            Modifier.fillMaxSize().padding(24.dp),
            Arrangement.Center, Alignment.CenterHorizontally
        ) {
            Box(Modifier.size(90.dp).clip(CircleShape).background(Green), contentAlignment = Alignment.Center) {
                Text("✓", color = Color.White, fontSize = 48.sp)
            }
            Spacer(Modifier.height(20.dp))
            Text("Payment successful", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Text("${rs(amt)} → $toName", color = Muted)
            Spacer(Modifier.height(28.dp))
            BigButton("Done") { vm.go(Screen.Home) }
        }
    }
}

// ---------- Top-up (TEST MODE) ----------

@Composable
fun TopupScreen(vm: AppVM) {
    var amount by remember { mutableStateOf("") }
    val amt = amount.toDoubleOrNull() ?: 0.0
    Column(Modifier.fillMaxSize().padding(20.dp)) {
        Text("Paisa add karo", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF4D6))) {
            Text(
                "TEST MODE: yeh asli paisa nahi hai. Real payment gateway baad me judega.",
                Modifier.padding(12.dp), fontSize = 13.sp
            )
        }
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            amount, { amount = it.filter(Char::isDigit).take(5) },
            label = { Text("Amount (₹)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("100", "500", "1000", "2000").forEach { v ->
                OutlinedButton({ amount = v }) { Text("₹$v") }
            }
        }
        Spacer(Modifier.height(24.dp))
        BigButton("Add money", amt > 0, vm.busy) { vm.topup(amt) }
    }
}

// ---------- My QR ----------

fun qrBitmap(text: String, size: Int = 500): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
    for (x in 0 until size) for (y in 0 until size) {
        bmp.setPixel(x, y, if (m[x, y]) Color(0xFF0B1F1A).toArgb() else Color.White.toArgb())
    }
    return bmp
}

@Composable
fun MyQrScreen(vm: AppVM) {
    val p = vm.profile ?: return
    val bmp = remember(p.walletId) { qrBitmap("paynest://pay?id=${p.walletId}") }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        Arrangement.Center, Alignment.CenterHorizontally
    ) {
        Text(p.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text("Wallet ID: ${p.walletId}", color = Muted)
        Spacer(Modifier.height(20.dp))
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White),
            elevation = CardDefaults.cardElevation(4.dp)
        ) {
            Image(bmp.asImageBitmap(), "QR", Modifier.padding(16.dp).size(260.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text("Is QR ko scan karwa ke paisa lo", color = Muted)
    }
}
