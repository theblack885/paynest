package com.paynest.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.paynest.app.data.Api
import com.paynest.app.data.Profile
import com.paynest.app.data.Tx
import kotlinx.coroutines.launch
import org.json.JSONObject

enum class Screen { Boot, Login, Otp, SetPin, Lock, Home, History, Profile, Send, Topup, MyQr, ChangePin }

class AppVM : ViewModel() {
    var screen by mutableStateOf(Screen.Boot)
    var profile by mutableStateOf<Profile?>(null)
    var txs by mutableStateOf<List<Tx>>(emptyList())
    var busy by mutableStateOf(false)
    var toast by mutableStateOf<String?>(null)
    var email by mutableStateOf("")
    var prefillWallet by mutableStateOf("")
    var skipLock = false

    private fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        val wasLoggedIn = Api.loggedIn
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                if (wasLoggedIn && !Api.loggedIn) screen = Screen.Login
                toast = e.message ?: "Kuch gadbad hui"
            } finally {
                busy = false
            }
        }
    }

    private suspend fun refresh() {
        profile = Api.profile()
        txs = Api.transactions()
    }

    fun go(s: Screen) {
        screen = s
        if (s == Screen.Home || s == Screen.History) {
            viewModelScope.launch { try { refresh() } catch (_: Exception) {} }
        }
    }

    fun start() {
        if (screen != Screen.Boot) return
        if (!Api.loggedIn) {
            screen = Screen.Login
            return
        }
        work {
            refresh()
            screen = if (profile!!.hasPin) Screen.Lock else Screen.SetPin
        }
    }

    fun requestOtp(mail: String) = work {
        Api.sendOtp(mail)
        email = mail
        screen = Screen.Otp
        toast = "OTP bhej diya gaya"
    }

    fun verify(code: String) = work {
        Api.verifyOtp(email, code)
        refresh()
        screen = if (profile!!.hasPin) Screen.Lock else Screen.SetPin
    }

    fun setPin(pin: String) = work {
        Api.rpc("set_pin", JSONObject().put("p_new", pin))
        refresh()
        screen = Screen.Home
    }

    fun unlock(pin: String) = work {
        Api.rpc("verify_pin", JSONObject().put("p_pin", pin))
        refresh()
        screen = Screen.Home
    }

    fun biometricUnlock() {
        screen = Screen.Home
        viewModelScope.launch { try { refresh() } catch (_: Exception) {} }
    }

    fun lock() {
        if (screen !in listOf(Screen.Boot, Screen.Login, Screen.Otp, Screen.SetPin, Screen.Lock)) {
            screen = Screen.Lock
        }
    }

    fun lookup(wallet: String, onOk: (String) -> Unit) = work {
        val j = Api.rpc("lookup_wallet", JSONObject().put("p_wallet", wallet))
        onOk(j.getString("name"))
    }

    fun send(wallet: String, amount: Double, note: String, pin: String, onOk: () -> Unit) = work {
        Api.rpc(
            "send_money",
            JSONObject().put("p_to_wallet", wallet).put("p_amount", amount)
                .put("p_note", note).put("p_pin", pin)
        )
        refresh()
        onOk()
    }

    fun topup(amount: Double) = work {
        Api.rpc("topup_test", JSONObject().put("p_amount", amount))
        refresh()
        toast = "Paisa add ho gaya"
        screen = Screen.Home
    }

    fun updateName(name: String) = work {
        Api.rpc("update_name", JSONObject().put("p_name", name))
        refresh()
    }

    fun changePin(old: String, new: String, onFail: () -> Unit) = work {
        try {
            Api.rpc("set_pin", JSONObject().put("p_new", new).put("p_old", old))
        } catch (e: Exception) {
            onFail()
            throw e
        }
        refresh()
        toast = "PIN badal gaya"
        screen = Screen.Profile
    }

    fun onScanned(content: String) {
        val id = Regex("id=(\\d{10})").find(content)?.groupValues?.get(1)
            ?: content.filter { it.isDigit() }.takeIf { it.length == 10 }
        if (id == null) {
            toast = "Yeh PayNest QR nahi hai"
        } else {
            prefillWallet = id
            screen = Screen.Send
        }
    }

    fun logout() {
        Api.logout()
        profile = null
        txs = emptyList()
        screen = Screen.Login
    }
}
