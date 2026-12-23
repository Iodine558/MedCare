package com.example.medcare

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.example.medcare.data.ApiException
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.data.AuthSessionManager
import com.example.medcare.data.LoginResult
import com.example.medcare.data.MedCareApiClient
import com.example.medcare.data.MedCareDatabase
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.MedicationReminderManager
import com.example.medcare.data.NetworkMonitor
import com.example.medcare.data.UserRole
import com.example.medcare.ui.admin.AdminApp
import com.example.medcare.ui.doctor.DoctorApp
import com.example.medcare.ui.login.LoginScreen
import com.example.medcare.ui.patient.PatientApp
import com.example.medcare.ui.theme.MedCareTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


class MainActivity : ComponentActivity() {
    private val sessionManager by lazy { AuthSessionManager(applicationContext) }

    override fun onUserInteraction() {
        super.onUserInteraction()
        sessionManager.extend()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val database = MedCareDatabase.getInstance(applicationContext)

        val networkMonitor = NetworkMonitor(applicationContext)
        database.writableDatabase
        lifecycleScope.launch(Dispatchers.IO) {
            MedicationReminderManager.scheduleAll(applicationContext)
        }
        enableEdgeToEdge()
        setContent {
            MedCareTheme {
                val isOnline by networkMonitor.isOnline.collectAsState()
                val lifecycleOwner = LocalLifecycleOwner.current
                val scope = rememberCoroutineScope()

                var authenticatedAccount by remember {
                    mutableStateOf(sessionManager.restore())
                }
                var pendingAccessToken by remember { mutableStateOf<String?>(null) }
                var pendingIsDemo by remember { mutableStateOf(false) }
                var isDemoMode by remember { mutableStateOf(sessionManager.isDemoSession()) }
                var sessionNotice by remember { mutableStateOf<String?>(null) }

                val apiClient = remember(sessionManager) {
                    MedCareApiClient(
                        tokenProvider = { sessionManager.getAccessToken() },
                        onUnauthorized = {
                            runOnUiThread {
                                sessionManager.revoke()
                                pendingAccessToken = null
                                pendingIsDemo = false
                                isDemoMode = false
                                authenticatedAccount = null
                                sessionNotice = "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
                            }
                        },
                        onConnectionLost = {
                            // Mất mạng tạm thời không phải lý do đăng xuất; màn hình tự báo lỗi và cho thử lại.
                            runOnUiThread { networkMonitor.refresh() }
                        }
                    )
                }

                val repository = remember(database, apiClient) {
                    MedCareRepository(
                        database = database,
                        apiClient = apiClient,
                        isDemoModeProvider = { sessionManager.isDemoSession() }
                    )
                }

                DisposableEffect(networkMonitor) {
                    networkMonitor.start()
                    onDispose { networkMonitor.stop() }
                }

                val expireSessionIfNeeded = {
                    if (authenticatedAccount != null && sessionManager.restore() == null) {
                        authenticatedAccount = null
                        isDemoMode = false
                        sessionNotice = "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
                    }
                }

                DisposableEffect(lifecycleOwner, authenticatedAccount?.accountId) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            networkMonitor.refresh()
                            expireSessionIfNeeded()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                LaunchedEffect(authenticatedAccount?.accountId) {
                    authenticatedAccount?.accountId ?: return@LaunchedEffect
                    while (true) {
                        delay(AuthSessionManager.SESSION_DURATION_MILLIS / 30)
                        if (sessionManager.restore() == null) {
                            authenticatedAccount = null
                            isDemoMode = false
                            sessionNotice = "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
                            break
                        }
                    }
                }

                val logout: () -> Unit = {
                    val hadApiToken = !sessionManager.isDemoSession() && sessionManager.getAccessToken() != null
                    if (hadApiToken) {
                        scope.launch { apiClient.logout() }
                    }
                    sessionManager.revoke()
                    pendingAccessToken = null
                    pendingIsDemo = false
                    isDemoMode = false
                    sessionNotice = null
                    authenticatedAccount = null
                }

                val activeAccount = authenticatedAccount
                if (activeAccount == null) {
                    LoginScreen(
                        isOnline = isOnline,
                        sessionNotice = sessionNotice,
                        onDismissSessionNotice = { sessionNotice = null },
                        onRetryConnection = { networkMonitor.refresh() },
                        onLogin = { identifier, password, role, complete ->
                            val now = System.currentTimeMillis()
                            val lockUntil = sessionManager.isLocked(identifier, now)
                            if (lockUntil != null) {
                                complete(LoginResult.Locked(lockUntil))
                            } else {
                                scope.launch {
                                    val result = try {
                                        val auth = withContext(Dispatchers.IO) {
                                            repository.authenticateWithApi(identifier, password, role.code)
                                        }
                                        if (auth == null) {
                                            sessionManager.registerFailedAttempt(identifier, now)
                                            val lockedUntil = sessionManager.isLocked(identifier)
                                            if (lockedUntil != null) {
                                                LoginResult.Locked(lockedUntil)
                                            } else {
                                                LoginResult.Failure("Sai định danh, mật khẩu hoặc vai trò.")
                                            }
                                        } else {
                                            sessionManager.clearFailedAttempts(identifier)
                                            pendingAccessToken = auth.accessToken
                                            pendingIsDemo = !apiClient.isConfigured
                                            val account = AuthenticatedAccount(auth.accountId, auth.role)
                                            if (auth.requiresOtp) {
                                                LoginResult.OtpRequired(account)
                                            } else {
                                                sessionManager.create(account, auth.accessToken, isDemo = pendingIsDemo)
                                                isDemoMode = pendingIsDemo
                                                LoginResult.Success(account)
                                            }
                                        }
                                    } catch (e: ApiException.OfflineException) {
                                        LoginResult.Failure(e.message ?: "Mất kết nối tới máy chủ thử nghiệm.")
                                    } catch (_: ApiException.UnauthorizedException) {
                                        sessionManager.registerFailedAttempt(identifier, now)
                                        LoginResult.Failure("Sai định danh, mật khẩu hoặc vai trò.")
                                    } catch (e: ApiException.ServerException) {
                                        // Chỉ tính sai mật khẩu khi máy chủ từ chối thông tin, không tính lỗi máy chủ.
                                        if (e.code in 400..499 && e.code != 429) sessionManager.registerFailedAttempt(identifier, now)
                                        LoginResult.Failure(e.message ?: "Đăng nhập thất bại.")
                                    } catch (e: Exception) {
                                        LoginResult.Failure("Không thể kết nối máy chủ: ${e.message ?: "Lỗi không xác định"}")
                                    }
                                    complete(result)
                                }
                            }
                        },
                        onLoginSuccess = { account ->
                            sessionManager.create(
                                account = account,
                                accessToken = pendingAccessToken,
                                isDemo = pendingIsDemo
                            )
                            isDemoMode = pendingIsDemo
                            pendingAccessToken = null
                            pendingIsDemo = false
                            sessionNotice = null
                            authenticatedAccount = account
                        }
                    )
                } else {
                    // Khóa trạng thái compose chặt chẽ theo accountId + role để xóa sạch dữ liệu cũ khi đổi tài khoản
                    key(activeAccount.accountId, activeAccount.role) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (isDemoMode) {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Chế độ demo, dữ liệu mẫu",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier.statusBarsPadding().fillMaxWidth().padding(vertical = 3.dp)
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .then(if (isDemoMode) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier)
                            ) { when (activeAccount.role) {
                                UserRole.DOCTOR -> DoctorApp(
                                    account = activeAccount,
                                    repository = repository,
                                    isOnline = isOnline,
                                    onRetryConnection = { networkMonitor.refresh() },
                                    onLogout = logout
                                )
                                UserRole.ADMIN -> AdminApp(
                                    account = activeAccount,
                                    repository = repository,
                                    isOnline = isOnline,
                                    onRetryConnection = { networkMonitor.refresh() },
                                    onLogout = logout
                                )
                                UserRole.PATIENT -> PatientApp(
                                    account = activeAccount,
                                    repository = repository,
                                    isOnline = isOnline,
                                    onRetryConnection = { networkMonitor.refresh() },
                                    onLogout = logout
                                )
                            } }                        }
                }
            }
        }
    }
}
}