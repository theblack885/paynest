package com.paynest.app

import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.activity.compose.setContent
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.paynest.app.data.Api
import com.paynest.app.ui.PayNestApp
import com.paynest.app.ui.PayNestTheme

class MainActivity : FragmentActivity() {
    private val vm: AppVM by viewModels()

    private val scanner = registerForActivityResult(ScanContract()) { r ->
        vm.skipLock = false
        r.contents?.let { vm.onScanned(it) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Screenshot / screen recording block
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        Api.init(applicationContext)
        setContent {
            PayNestTheme {
                PayNestApp(vm, onScan = ::openScanner, onBiometric = ::askBiometric)
            }
        }
        vm.start()
    }

    override fun onStop() {
        super.onStop()
        if (!vm.skipLock) vm.lock()   // app background me gaya = PIN lock
    }

    private fun openScanner() {
        vm.skipLock = true
        scanner.launch(
            ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt("PayNest QR scan karo")
                .setBeepEnabled(false)
                .setOrientationLocked(false)
        )
    }

    private fun askBiometric() {
        val ok = BiometricManager.from(this)
            .canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        if (ok != BiometricManager.BIOMETRIC_SUCCESS) {
            Toast.makeText(this, "Fingerprint set nahi hai, PIN use karo", Toast.LENGTH_SHORT).show()
            return
        }
        val prompt = BiometricPrompt(
            this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    vm.biometricUnlock()
                }
            }
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("PayNest unlock")
                .setNegativeButtonText("PIN use karo")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .build()
        )
    }
}
