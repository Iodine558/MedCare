package com.example.medcare

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.medcare.data.AuthSessionManager
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.data.LoginResult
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val database = MedCareDatabase.getInstance(applicationContext)
        val repository = MedCareRepository(database)
        val sessionManager = AuthSessionManager(applicationContext)
        val networkMonitor = NetworkMonitor(applicationContext)
        database.writableDatabase
        enableEdgeToEdge()
        setContent {
            MedCareTheme {
                val isOnline by networkMonitor.isOnline.collectAsState()
                val lifecycleOwner = LocalLifecycleOwner.current

                DisposableEffect(networkMonitor) {
                    networkMonitor.start()
                    onDispose { networkMonitor.stop() }
                }

                var authenticatedAccount by remember {
                    mutableStateOf(sessionManager.restore())
                }
                var sessionNotice by remember { mutableStateOf<String?>(null) }

                val expireSessionIfNeeded = {
                    if (authenticatedAccount != null && sessionManager.restore() == null) {
                        authenticatedAccount = null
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
                            sessionNotice = "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
                            break
                        }
                    }
                }

                val logout: () -> Unit = {
                    sessionManager.revoke()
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
                                val accountId = repository.authenticate(
                                    identifier,
                                    password,
                                    role.code
                                )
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
                                    val account = AuthenticatedAccount(accountId, role)
                                    if (role == UserRole.PATIENT) {
                                        sessionManager.create(account)
                                        LoginResult.Success(account)
                                    } else {
                                        LoginResult.OtpRequired(account)
                                    }
                                }
                            }
                        },
                        onLoginSuccess = { account ->
                            sessionManager.create(account)
                            sessionNotice = null
                            authenticatedAccount = account
                        }
                    )
                } else {
                    // Scope composition state strictly to accountId + role to prevent cross-account leaks
                    key(activeAccount.accountId, activeAccount.role) {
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
                    }
                }
            }
        }
    }
}
