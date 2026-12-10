package com.example.medcare

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import com.example.medcare.data.AuthSessionManager
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.data.LoginResult
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.UserRole
import com.example.medcare.ui.admin.AdminApp
import com.example.medcare.ui.doctor.DoctorApp
import com.example.medcare.ui.login.LoginScreen
import com.example.medcare.ui.patient.PatientApp
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.data.MedCareDatabase
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val database = MedCareDatabase.getInstance(applicationContext)
        val repository = MedCareRepository(database)
        val sessionManager = AuthSessionManager(applicationContext)
        database.writableDatabase
        enableEdgeToEdge()
        setContent {
            MedCareTheme {
                var authenticatedAccount by remember {
                    mutableStateOf(sessionManager.restore())
                }

                LaunchedEffect(authenticatedAccount?.accountId) {
                    val accountId = authenticatedAccount?.accountId ?: return@LaunchedEffect
                    while (true) {
                        delay(AuthSessionManager.SESSION_DURATION_MILLIS / 30)
                        if (sessionManager.restore() == null) {
                            authenticatedAccount = null
                            break
                        }
                    }
                }

                val logout: () -> Unit = {
                    sessionManager.revoke()
                    authenticatedAccount = null
                }

                if (authenticatedAccount == null) {
                    LoginScreen(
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
                            authenticatedAccount = account
                        }
                    )
                } else {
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
