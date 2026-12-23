package com.example.medcare.ui.login

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import android.Manifest

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.content.ContextCompat
import com.example.medcare.ui.components.dialHotline
import com.example.medcare.ui.doctor.QrCheckInScannerDialog
import com.example.medcare.data.AuthenticatedAccount
import com.example.medcare.data.LoginResult
import com.example.medcare.data.RememberedLogin
import com.example.medcare.data.UserRole
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareOfflineBanner
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.components.MedCareTonalButton
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val DEMO_OTP = "123456"
private const val MAX_OTP_ATTEMPTS = 5

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginScreen(
    isOnline: Boolean = true,
    sessionNotice: String? = null,
    onDismissSessionNotice: () -> Unit = {},
    onRetryConnection: () -> Unit = {},
    rememberedLogin: RememberedLogin? = null,
    onRememberMeChange: (Boolean) -> Unit = {},
    onLogin: (String, String, UserRole, (LoginResult) -> Unit) -> Unit = { _, _, _, complete ->
        complete(LoginResult.Failure("Đăng nhập demo chưa được kích hoạt"))
    },
    onRegisterPatient: (String, String, String, String, (String?) -> Unit) -> Unit = { _, _, _, _, complete ->
        complete("Chức năng đăng ký chưa được kích hoạt.")
    },
    onLoginSuccess: (AuthenticatedAccount, String, String, Boolean) -> Unit = { _, _, _, _ -> }
) {
    val context = LocalContext.current
    var selectedRole by rememberSaveable { mutableStateOf(rememberedLogin?.role ?: UserRole.PATIENT) }
    var idNumber by rememberSaveable { mutableStateOf(rememberedLogin?.identifier.orEmpty()) }
    var password by remember { mutableStateOf(rememberedLogin?.password.orEmpty()) }
    var passwordVisible by remember { mutableStateOf(false) }
    var rememberMe by rememberSaveable { mutableStateOf(rememberedLogin != null) }
    var showScanner by remember { mutableStateOf(false) }
    var infoMessage by remember { mutableStateOf<Pair<String, String>?>(null) }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) showScanner = true
    }
    val finishLogin: (AuthenticatedAccount) -> Unit = { account ->
        onLoginSuccess(account, idNumber.trim(), password, rememberMe)
    }
    var loginError by remember { mutableStateOf<String?>(null) }
    var isLoggingIn by remember { mutableStateOf(false) }
    var otpCode by remember { mutableStateOf("") }
    var otpAttempts by remember { mutableIntStateOf(0) }
    var pendingOtpAccount by remember { mutableStateOf<AuthenticatedAccount?>(null) }
    var showGuestPortal by remember { mutableStateOf(false) }
    var showGuestLoginAlert by remember { mutableStateOf(false) }
    var loginSuccessMessage by remember { mutableStateOf<String?>(null) }
    var showRegistration by rememberSaveable { mutableStateOf(false) }

    if (showRegistration) {
        PatientRegistrationScreen(
            isOnline = isOnline,
            onRetryConnection = onRetryConnection,
            onBack = { showRegistration = false },
            onRegisterPatient = onRegisterPatient,
            onRegistrationSuccess = { identifier, newPassword ->
                idNumber = identifier
                password = newPassword
                selectedRole = UserRole.PATIENT
                loginError = null
                loginSuccessMessage = "Đăng ký thành công. Bấm Đăng nhập để vào ứng dụng."
                showRegistration = false
            }
        )
        return
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(scrollState)
            .padding(bottom = 24.dp)
    ) {
        MedCareOfflineBanner(
            visible = !isOnline,
            onRetry = onRetryConnection,
            message = "Không có kết nối mạng. Đăng nhập nội bộ vẫn hoạt động với dữ liệu cục bộ."
        )

        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.LocalHospital,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "MedCare",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.semantics { heading() }
                        )
                        Icon(
                            imageVector = Icons.Default.Verified,
                            contentDescription = "Hệ thống đã xác thực",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Text(
                        text = "HIS / EMR PORT",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Surface(
                onClick = { context.dialHotline() },
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.extraLarge
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Phone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "1900 8866",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (sessionNotice != null) {
                MedCareAlertBanner(
                    icon = Icons.Default.Info,
                    title = "Phiên làm việc đã kết thúc",
                    message = sessionNotice,
                    containerColor = MaterialTheme.medCareColors.warningContainer,
                    contentColor = MaterialTheme.medCareColors.onWarningContainer,
                    accentColor = MaterialTheme.medCareColors.warning
                )
            }

            // Top Brand & Trust Intro
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.HealthAndSafety,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Cổng Y tế MedCare",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.semantics { heading() }
                        )
                        Text(
                            text = "Hệ thống Quản lý Bệnh viện & EMR",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(onClick = { showGuestPortal = true }) {
                    Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Khách", style = MaterialTheme.typography.labelLarge)
                }
            }

            // Visual Clinical Banner
            MedCareCard(
                containerColor = MaterialTheme.medCareColors.bannerDark
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "HỒ SƠ BỆNH ÁN ĐIỆN TỬ",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.medCareColors.bannerDarkAccent
                    )
                    Text(
                        text = "Chăm sóc sức khỏe thông minh",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.medCareColors.onBannerDark
                    )
                    Text(
                        text = "Truy cập hồ sơ bệnh án, lịch khám và kết quả xét nghiệm",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.medCareColors.onBannerDark.copy(alpha = 0.85f)
                    )
                }
            }

            // Role Segmented Tabs (FlowRow wraps gracefully on small screens / large fonts)
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    maxItemsInEachRow = 3
                ) {
                    UserRole.entries.forEach { role ->
                        val icon = when (role) {
                            UserRole.PATIENT -> Icons.Default.Person
                            UserRole.DOCTOR -> Icons.Default.LocalHospital
                            UserRole.ADMIN -> Icons.Default.AdminPanelSettings
                        }
                        RoleTab(
                            title = role.label,
                            icon = icon,
                            selected = selectedRole == role,
                            onClick = {
                                selectedRole = role
                                loginError = null
                                onDismissSessionNotice()
                            },
                            modifier = Modifier.weight(1f, fill = true)
                        )
                    }
                }
            }

            // Main Authentication Form Card
            MedCareCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // ID Number Field
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Số định danh / Mã tài khoản",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        OutlinedTextField(
                            value = idNumber,
                            onValueChange = {
                                idNumber = it
                                if (loginError != null) loginError = null
                            },
                            placeholder = {
                                Text(
                                    text = if (selectedRole == UserRole.PATIENT) "Mã tài khoản, CCCD hoặc thẻ BHYT" else "Mã tài khoản",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Badge,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            trailingIcon = {
                                IconButton(
                                    onClick = {
                                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                                            PackageManager.PERMISSION_GRANTED
                                        ) showScanner = true else cameraPermission.launch(Manifest.permission.CAMERA)
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.QrCodeScanner,
                                        contentDescription = "Quét mã QR trên CCCD hoặc thẻ KCB",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            },
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = MaterialTheme.medCareColors.surfaceSubtle,
                                focusedContainerColor = MaterialTheme.medCareColors.surfaceSubtle,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                focusedBorderColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Password Field
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Mật khẩu",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            TextButton(
                                onClick = {
                                    infoMessage = "Quên mật khẩu" to
                                        "Gọi 1900 8866 và cung cấp mã hồ sơ để được cấp lại mật khẩu. Nhân viên y tế liên hệ quản trị viên của cơ sở."
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text(
                                    text = "Quên mật khẩu?",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        OutlinedTextField(
                            value = password,
                            onValueChange = {
                                password = it
                                if (loginError != null) loginError = null
                            },
                            placeholder = {
                                Text(
                                    text = "Nhập mật khẩu",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = if (passwordVisible) "Ẩn mật khẩu" else "Hiện mật khẩu",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            },
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            singleLine = true,
                            shape = MaterialTheme.shapes.medium,
                            colors = OutlinedTextFieldDefaults.colors(
                                unfocusedContainerColor = MaterialTheme.medCareColors.surfaceSubtle,
                                focusedContainerColor = MaterialTheme.medCareColors.surfaceSubtle,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                                focusedBorderColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Remember Me
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(value = rememberMe, role = Role.Checkbox, onValueChange = {
                                rememberMe = it
                                onRememberMeChange(it)
                            })
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Checkbox(
                            checked = rememberMe,
                            onCheckedChange = null
                        )
                        Text(
                            text = "Nhớ đăng nhập trên máy này",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    loginSuccessMessage?.let { message ->
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
                        ) {
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    loginError?.let { error ->
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    liveRegion = LiveRegionMode.Assertive
                                }
                        ) {
                            Text(
                                text = error,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    // Login Button
                    MedCarePrimaryButton(
                        text = if (isLoggingIn) "Đang xác thực..." else "Đăng nhập",
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        loading = isLoggingIn,
                        onClick = {
                            if (idNumber.isBlank() || password.isBlank()) {
                                loginError = "Vui lòng nhập đầy đủ mã định danh và mật khẩu."
                                return@MedCarePrimaryButton
                            }
                            isLoggingIn = true
                            loginError = null
                            loginSuccessMessage = null
                            onDismissSessionNotice()
                            onLogin(idNumber, password, selectedRole) { result ->
                                when (result) {
                                    is LoginResult.Success -> finishLogin(result.account)
                                    is LoginResult.OtpRequired -> {
                                        pendingOtpAccount = result.account
                                        otpCode = ""
                                    }
                                    is LoginResult.Failure -> loginError = result.message
                                    is LoginResult.Locked -> {
                                        val time = SimpleDateFormat("HH:mm", Locale("vi", "VN"))
                                            .format(Date(result.lockedUntilMillis))
                                        loginError = "Tài khoản tạm khóa đến $time do nhập sai quá nhiều lần."
                                    }
                                }
                                isLoggingIn = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    MedCareTonalButton(
                        text = "Đăng ký bệnh nhân",
                        icon = Icons.Default.Person,
                        enabled = !isLoggingIn,
                        onClick = {
                            loginError = null
                            loginSuccessMessage = null
                            showRegistration = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    // Help Links
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalArrangement = Arrangement.Center
                    ) {
                        TextButton(
                            onClick = { context.dialHotline() },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(
                                text = "Hỗ trợ kỹ thuật",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(
                            onClick = {
                                infoMessage = "Tài khoản dùng thử" to
                                    "Bệnh nhân: BN-DEMO-001\nBác sĩ: BS-DEMO-001\nQuản trị: QT-DEMO-001\nMật khẩu chung: medcare123\n\nBệnh nhân mới bấm Đăng ký bệnh nhân. Tài khoản nhân viên do quản trị viên cấp."
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        ) {
                            Text(
                                text = "Tài khoản dùng thử",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                pendingOtpAccount?.let { account ->
                    AlertDialog(
                        onDismissRequest = { pendingOtpAccount = null },
                        title = {
                            Text("Xác thực hai lớp", style = MaterialTheme.typography.titleLarge)
                        },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    text = "Nhân viên y tế và quản trị bắt buộc xác thực mã OTP (mã mẫu: 123456).",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                OutlinedTextField(
                                    value = otpCode,
                                    onValueChange = { otpCode = it.filter { character -> character.isDigit() }.take(6) },
                                    label = { Text("Mã OTP (6 số)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                loginError?.let {
                                    Text(
                                        text = it,
                                        color = MaterialTheme.colorScheme.error,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                onClick = {
                                    if (otpCode == DEMO_OTP) {
                                        pendingOtpAccount = null
                                        loginError = null
                                        otpAttempts = 0
                                        finishLogin(account)
                                    } else {
                                        otpAttempts++
                                        loginError = if (otpAttempts >= MAX_OTP_ATTEMPTS) {
                                            pendingOtpAccount = null
                                            otpAttempts = 0
                                            "Bạn đã nhập sai OTP quá nhiều lần. Hãy đăng nhập lại từ đầu."
                                        } else {
                                            "Mã OTP không chính xác. Còn ${MAX_OTP_ATTEMPTS - otpAttempts} lần thử."
                                        }
                                    }
                                },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Xác nhận")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                onClick = { pendingOtpAccount = null },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Hủy")
                            }
                        }
                    )
                }
            }

            // Footer Compliance
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "© 2026 MedCare",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }

    if (showGuestPortal) {
        AlertDialog(
            onDismissRequest = { showGuestPortal = false },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("CỔNG THÔNG TIN KHÁCH THAM QUAN", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("CƠ SỞ Y TẾ & CHUYÊN KHOA", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text("• CS1: 123 Nguyễn Huệ, Q.1, TP.HCM\n• CS2: 456 Võ Văn Ngân, TP. Thủ Đức\n• Chuyên khoa: Nội Hô hấp, Tim mạch, Nhi khoa, Tai Mũi Họng", style = MaterialTheme.typography.bodySmall)

                    HorizontalDivider()

                    Text("BẢNG GIÁ DỊCH VỤ THAM KHẢO", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text("• Khám thường: 150.000đ | Khám Bác sĩ CKI: 250.000đ\n• Xét nghiệm công thức máu (CBC): 150.000đ\n• Chụp X-quang ngực thẳng: 200.000đ | Siêu âm ổ bụng: 250.000đ", style = MaterialTheme.typography.bodySmall)

                    HorizontalDivider()

                    Text("BÀI VIẾT SỨC KHỎE NỔI BẬT", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text("1. Hướng dẫn phòng ngừa cúm mùa cho gia đình\n2. Dinh dưỡng hợp lý cho người bệnh cao huyết áp", style = MaterialTheme.typography.bodySmall)

                    HorizontalDivider()

                    Text("HOTLINE TƯ VẤN & CẤP CỨU", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    Text("Tư vấn: 1900 8866. Cấp cứu: 115", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                MedCarePrimaryButton(
                    text = "Đặt lịch khám bệnh",
                    icon = Icons.Default.LocalHospital,
                    onClick = {
                        showGuestPortal = false
                        showGuestLoginAlert = true
                    }
                )
            },
            dismissButton = {
                TextButton(onClick = { showGuestPortal = false }) {
                    Text("Đóng")
                }
            }
        )
    }

    infoMessage?.let { (title, message) ->
        AlertDialog(
            onDismissRequest = { infoMessage = null },
            title = { Text(title) },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { infoMessage = null }) { Text("Đã hiểu") } }
        )
    }

    if (showScanner) {
        QrCheckInScannerDialog(
            isCheckingIn = false,
            title = "Quét mã đăng nhập",
            hint = "Đưa mã QR trên CCCD hoặc thẻ KCB MedCare vào khung hình.",
            onDismiss = { showScanner = false },
            onQrPayload = { payload ->
                showScanner = false
                if (payload.startsWith("MEDCARE-QR")) {
                    loginError = "Đây là mã check-in, không phải mã đăng nhập."
                } else {
                    // QR trên CCCD có dạng số CCCD|CMND cũ|họ tên|...
                    idNumber = payload.substringBefore('|').trim().take(64)
                    selectedRole = UserRole.PATIENT
                    loginError = null
                }
            }
        )
    }

    if (showGuestLoginAlert) {
        AlertDialog(
            onDismissRequest = { showGuestLoginAlert = false },
            title = { Text("Yêu cầu đăng nhập", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text("Vui lòng đăng nhập tài khoản Bệnh nhân để thực hiện đặt lịch khám và chọn khung giờ khám bệnh.", style = MaterialTheme.typography.bodyMedium)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showGuestLoginAlert = false
                        selectedRole = UserRole.PATIENT
                    }
                ) {
                    Text("Đăng nhập ngay", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showGuestLoginAlert = false }) {
                    Text("Để sau")
                }
            }
        )
    }
}

@Composable
fun RoleTab(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.small,
        shadowElevation = if (selected) 1.dp else 0.dp,
        modifier = modifier
            .defaultMinSize(minHeight = 44.dp)
            .semantics {
                role = Role.Tab
                this.selected = selected
                contentDescription = "Vai trò $title"
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
fun LoginScreenPreview() {
    MedCareTheme {
        LoginScreen()
    }
}
