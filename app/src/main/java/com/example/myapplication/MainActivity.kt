@file:OptIn(ExperimentalMaterial3Api::class)
package com.example.myapplication

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.myapplication.ui.theme.MyApplicationTheme
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

data class OtpAccount(
    val name: String,
    val issuer: String,
    val secret: String
)

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                val context = LocalContext.current
                val sharedPrefs = remember { context.getSharedPreferences("otp_prefs", Context.MODE_PRIVATE) }
                val useBiometricSetting = remember { mutableStateOf(sharedPrefs.getBoolean("use_biometric", false)) }
                var isUnlocked by remember { mutableStateOf(!useBiometricSetting.value) }
                
                LaunchedEffect(Unit) {
                    if (useBiometricSetting.value) {
                        if (!checkBiometricAvailability(context)) {
                            Toast.makeText(context, "Biyometrik kilit mevcut değil veya ayarlanmamış!", Toast.LENGTH_LONG).show()
                            isUnlocked = true
                        } else {
                            authenticateUser { isUnlocked = true }
                        }
                    }
                }

                if (isUnlocked) {
                    AuthenticatorApp(
                        onBiometricSettingChanged = { newValue -> 
                            useBiometricSetting.value = newValue
                        }
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(64.dp))
                            Spacer(modifier = Modifier.height(16.dp))
                            Button(onClick = { 
                                if (checkBiometricAvailability(context)) {
                                    authenticateUser { isUnlocked = true }
                                } else {
                                    Toast.makeText(context, "Biyometrik kilit mevcut değil!", Toast.LENGTH_SHORT).show()
                                    isUnlocked = true
                                }
                            }) {
                                Text("Kilidi Aç")
                            }
                        }
                    }
                }
            }
        }
    }

    private fun checkBiometricAvailability(context: Context): Boolean {
        val biometricManager = BiometricManager.from(context)
        return biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
    }

    private fun authenticateUser(onSuccess: () -> Unit) {
        val executor = ContextCompat.getMainExecutor(this)
        val biometricPrompt = BiometricPrompt(this, executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onSuccess()
                }
            })

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Biyometrik Doğrulama")
            .setSubtitle("2FA Kodlarını görmek için kimliğinizi doğrulayın")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()

        biometricPrompt.authenticate(promptInfo)
    }
}

@Composable
fun AuthenticatorApp(onBiometricSettingChanged: (Boolean) -> Unit) {
    val context = LocalContext.current
    val sharedPrefs = remember { context.getSharedPreferences("otp_prefs", Context.MODE_PRIVATE) }
    var accounts by remember { mutableStateOf(loadAccounts(sharedPrefs)) }
    var showScanner by remember { mutableStateOf(false) }
    var showManualEntry by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var timeLeft by remember { mutableIntStateOf(calculateTimeLeft()) }

    LaunchedEffect(Unit) {
        while (true) {
            timeLeft = calculateTimeLeft()
            delay(1000)
        }
    }

    val filteredAccounts = accounts.filter { 
        it.name.contains(searchQuery, ignoreCase = true) || it.issuer.contains(searchQuery, ignoreCase = true) 
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("KG2FA", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "Ayarlar")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    placeholder = { Text("Hesap ara...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    shape = MaterialTheme.shapes.medium
                )
            }
        },
        floatingActionButton = {
            var expanded by remember { mutableStateOf(false) }
            Column(horizontalAlignment = Alignment.End) {
                if (expanded) {
                    SmallFloatingActionButton(
                        onClick = { showManualEntry = true; expanded = false },
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) { Icon(Icons.Default.Edit, contentDescription = "Manuel") }
                    
                    SmallFloatingActionButton(
                        onClick = { showScanner = true; expanded = false },
                        modifier = Modifier.padding(bottom = 8.dp)
                    ) { Icon(Icons.Default.QrCodeScanner, contentDescription = "QR") }
                }
                FloatingActionButton(onClick = { expanded = !expanded }) {
                    Icon(if (expanded) Icons.Default.Close else Icons.Default.Add, contentDescription = null)
                }
            }
        }
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding)) {
            LinearProgressIndicator(
                progress = { timeLeft / 30f },
                modifier = Modifier.fillMaxWidth(),
                color = if (timeLeft < 5) Color.Red else MaterialTheme.colorScheme.primary
            )
            
            if (filteredAccounts.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(if (searchQuery.isEmpty()) "Henüz hesap eklenmedi." else "Hesap bulunamadı.", style = MaterialTheme.typography.bodyLarge)
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(filteredAccounts) { account ->
                        AccountItem(account, onRemove = {
                            accounts = accounts.filter { it != account }
                            saveAccounts(sharedPrefs, accounts)
                        })
                    }
                }
            }
        }

        if (showScanner) {
            QRScannerDialog(
                onDismiss = { showScanner = false },
                onCodeScanned = { uriString ->
                    val newAccount = parseOtpUri(uriString)
                    if (newAccount != null) {
                        accounts = accounts + newAccount
                        saveAccounts(sharedPrefs, accounts)
                        showScanner = false
                    } else {
                        Toast.makeText(context, "Geçersiz QR Kod!", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }

        if (showManualEntry) {
            ManualEntryDialog(
                onDismiss = { showManualEntry = false },
                onAccountAdded = { newAccount ->
                    accounts = accounts + newAccount
                    saveAccounts(sharedPrefs, accounts)
                    showManualEntry = false
                }
            )
        }

        if (showSettings) {
            SettingsDialog(
                onDismiss = { showSettings = false },
                onBiometricToggle = { enabled ->
                    sharedPrefs.edit().putBoolean("use_biometric", enabled).apply()
                    onBiometricSettingChanged(enabled)
                }
            )
        }
    }
}

@Composable
fun SettingsDialog(onDismiss: () -> Unit, onBiometricToggle: (Boolean) -> Unit) {
    val context = LocalContext.current
    val sharedPrefs = remember { context.getSharedPreferences("otp_prefs", Context.MODE_PRIVATE) }
    var useBiometric by remember { mutableStateOf(sharedPrefs.getBoolean("use_biometric", false)) }
    
    val biometricManager = BiometricManager.from(context)
    val canAuthenticate = biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ayarlar") },
        text = {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Biyometrik Kilit")
                    Switch(
                        checked = useBiometric,
                        enabled = canAuthenticate,
                        onCheckedChange = {
                            useBiometric = it
                            onBiometricToggle(it)
                        }
                    )
                }
                if (!canAuthenticate) {
                    Text(
                        "Cihazınızda biyometrik özellik bulunamadı veya ayarlanmamış.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Red
                    )
                } else {
                    Text(
                        "Uygulama her açıldığında parmak izi veya yüz tanıma istenir.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                
                Divider(modifier = Modifier.padding(vertical = 16.dp))
                
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/kerimgames"))
                            context.startActivity(intent)
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Code, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text("Geliştirici GitHub", style = MaterialTheme.typography.bodyLarge)
                        Text("github.com/kerimgames", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Kapat") }
        }
    )
}

@Composable
fun ManualEntryDialog(onDismiss: () -> Unit, onAccountAdded: (OtpAccount) -> Unit) {
    var name by remember { mutableStateOf("") }
    var issuer by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manuel Hesap Ekle") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = issuer, onValueChange = { issuer = it }, label = { Text("Servis (örn: Google)") })
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Hesap Adı") })
                OutlinedTextField(value = secret, onValueChange = { secret = it }, label = { Text("Gizli Anahtar (Base32)") })
            }
        },
        confirmButton = {
            Button(onClick = { if (secret.isNotBlank()) onAccountAdded(OtpAccount(name, issuer, secret.uppercase())) }) {
                Text("Ekle")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("İptal") }
        }
    )
}

@Composable
fun AccountItem(account: OtpAccount, onRemove: () -> Unit) {
    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val code = remember(account.secret, System.currentTimeMillis() / 30000) {
        try {
            TotpGenerator.generateTotp(account.secret)
        } catch (e: Exception) {
            "HATA"
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth().padding(8.dp).clickable {
            clipboardManager.setText(AnnotatedString(code))
            Toast.makeText(context, "Kod kopyalandı", Toast.LENGTH_SHORT).show()
        },
        elevation = CardDefaults.cardElevation(4.dp)
    ) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(account.issuer, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                Text(account.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = code.chunked(3).joinToString(" "),
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )
            }
            IconButton(onClick = onRemove) {
                Icon(Icons.Default.Delete, contentDescription = "Sil", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
fun QRScannerDialog(onDismiss: () -> Unit, onCodeScanned: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    
    var hasCameraPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCameraPermission = it }

    LaunchedEffect(Unit) { if (!hasCameraPermission) launcher.launch(Manifest.permission.CAMERA) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        title = { Text("QR Kod Okut") },
        text = {
            if (hasCameraPermission) {
                Box(modifier = Modifier.size(300.dp)) {
                    AndroidView(
                        factory = { ctx ->
                            val previewView = PreviewView(ctx)
                            val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                            cameraProviderFuture.addListener({
                                val cameraProvider = cameraProviderFuture.get()
                                val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
                                val imageAnalyzer = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                    .also {
                                        it.setAnalyzer(cameraExecutor) { imageProxy ->
                                            val mediaImage = imageProxy.image
                                            if (mediaImage != null) {
                                                val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                                                BarcodeScanning.getClient().process(image)
                                                    .addOnSuccessListener { barcodes ->
                                                        barcodes.firstOrNull()?.rawValue?.let { if (it.startsWith("otpauth://")) onCodeScanned(it) }
                                                    }
                                                    .addOnCompleteListener { imageProxy.close() }
                                            }
                                        }
                                    }
                                try {
                                    cameraProvider.unbindAll()
                                    cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageAnalyzer)
                                } catch (e: Exception) {}
                            }, ContextCompat.getMainExecutor(ctx))
                            previewView
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else { Text("Kamera izni gerekiyor.") }
        }
    )
}

fun calculateTimeLeft(): Int = (30 - (System.currentTimeMillis() / 1000 % 30)).toInt()

fun parseOtpUri(uriString: String): OtpAccount? {
    return try {
        val uri = Uri.parse(uriString)
        val secret = uri.getQueryParameter("secret") ?: return null
        val issuer = uri.getQueryParameter("issuer") ?: "Bilinmiyor"
        val name = uri.path?.removePrefix("/") ?: "Hesap"
        OtpAccount(name, issuer, secret)
    } catch (e: Exception) { null }
}

fun saveAccounts(prefs: android.content.SharedPreferences, accounts: List<OtpAccount>) {
    val data = accounts.joinToString(";") { "${it.name}|${it.issuer}|${it.secret}" }
    prefs.edit().putString("accounts", data).apply()
}

fun loadAccounts(prefs: android.content.SharedPreferences): List<OtpAccount> {
    val data = prefs.getString("accounts", "") ?: ""
    if (data.isEmpty()) return emptyList()
    return data.split(";").mapNotNull {
        val parts = it.split("|")
        if (parts.size == 3) OtpAccount(parts[0], parts[1], parts[2]) else null
    }
}
