package com.example.medcare

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.medcare.data.ApiException
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.data.AuthSessionManager
import com.example.medcare.data.LoginResult
import com.example.medcare.data.MedCareApiClient
import com.example.medcare.data.MedCareDatabase
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.NetworkMonitor
import com.example.medcare.data.UserRole
import com.example.medcare.ui.admin.AdminApp
import com.example.medcare.ui.doctor.DoctorApp
import com.example.medcare.ui.login.LoginScreen
import com.example.medcare.ui.patient.PatientApp
import com.example.medcare.ui.theme.MedCareTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val database = MedCareDatabase.getInstance(applicationContext)
        val sessionManager = AuthSessionManager(applicationContext)
        val networkMonitor = NetworkMonitor(applicationContext)
        database.writableDatabase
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
                        onLogin = { identifier, password, role ->
                            val now = System.currentTimeMillis()
                            val lockUntil = sessionManager.isLocked(identifier, now)
                            if (lockUntil != null) {
                                LoginResult.Locked(lockUntil)
                            } else {
                                val isDemoCredential = identifier.trim().contains("-DEMO-", ignoreCase = true) ||
                                        identifier.trim().endsWith(".demo", ignoreCase = true)

                                if (!isDemoCredential && apiClient.isConfigured) {
                                    try {
                                        val auth = repository.authenticateWithApi(identifier, password, role.code)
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
                                            pendingIsDemo = false
                                            val account = AuthenticatedAccount(auth.accountId, auth.role)
                                            if (auth.requiresOtp) {
                                                LoginResult.OtpRequired(account)
                                            } else {
                                                sessionManager.create(account, auth.accessToken, isDemo = false)
                                                isDemoMode = false
                                                LoginResult.Success(account)
                                            }
                                        }
                                    } catch (e: ApiException.OfflineException) {
                                        LoginResult.Failure(e.message ?: "Mất kết nối tới máy chủ thử nghiệm.")
                                    } catch (e: ApiException.ServerException) {
                                        sessionManager.registerFailedAttempt(identifier, now)
                                        LoginResult.Failure(e.message ?: "Đăng nhập thất bại.")
                                    } catch (e: Exception) {
                                        LoginResult.Failure("Không thể kết nối máy chủ: ${e.message ?: "Lỗi không xác định"}")
                                    }
                                } else {
                                    // Chế độ Demo có nhãn dùng dữ liệu mẫu cục bộ
                                    val accountId = database.readableDatabase.rawQuery(
                                        """
                                        SELECT a.id FROM accounts a
                                        JOIN roles r ON r.id = a.role_id
                                        WHERE a.active = 1 AND (a.identifier = ? OR a.username = ?)
                                          AND a.password_hash = ? AND r.code = ?
                                        """.trimIndent(),
                                        arrayOf(
                                            identifier.trim(),
                                            identifier.trim(),
                                            MedCareDatabase.sha256(password),
                                            role.code
                                        )
                                    ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

                                    if (accountId == null) {
                                        sessionManager.registerFailedAttempt(identifier, now)
                                        val lockedUntil = sessionManager.isLocked(identifier)
                                        if (lockedUntil != null) {
                                            LoginResult.Locked(lockedUntil)
                                        } else {
                                            LoginResult.Failure("Sai định danh, mật khẩu hoặc vai trò.")
                                        }
                                    } else {
                                        sessionManager.clearFailedAttempts(identifier)
                                        pendingAccessToken = "demo-token-$accountId"
                                        pendingIsDemo = true
                                        val account = AuthenticatedAccount(accountId, role)
                                        if (role == UserRole.PATIENT) {
                                            sessionManager.create(account, pendingAccessToken, isDemo = true)
                                            isDemoMode = true
                                            LoginResult.Success(account)
                                        } else {
                                            LoginResult.OtpRequired(account)
                                        }
                                    }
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
                        Box(modifier = Modifier.fillMaxSize()) {
                            when (activeAccount.role) {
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
                            }

                            if (isDemoMode) {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    shape = MaterialTheme.shapes.small,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .statusBarsPadding()
                                        .padding(top = 6.dp)
                                ) {
                                    Text(
                                        text = "CHẾ ĐỘ DEMO (DỮ LIỆU MẪU)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                                    )
                                }
                            }
                    when (authenticatedAccount!!.role) {
                        UserRole.DOCTOR -> DoctorApp(onLogout = logout)
                        UserRole.ADMIN -> AdminApp(onLogout = logout)
                        UserRole.PATIENT -> {
                            val accountId = authenticatedAccount!!.accountId
                            val patient = remember(accountId) {
                                repository.getPatientByAccountId(accountId)
                            }
                            PatientApp(patient = patient, onLogout = logout)
                        }
                    }
                }
            }
        }
    }
}