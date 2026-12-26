package com.example.medcare.ui.login

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.medcare.data.ProfileValidation
import com.example.medcare.ui.components.MedCareOfflineBanner
import com.example.medcare.ui.components.MedCarePrimaryButton

@Composable
internal fun PatientRegistrationScreen(
    isOnline: Boolean,
    onRetryConnection: () -> Unit,
    onBack: () -> Unit,
    onRegisterPatient: (String, String, String, String, (String?) -> Unit) -> Unit,
    onRegistrationSuccess: (identifier: String, password: String) -> Unit
) {
    var fullName by remember { mutableStateOf("") }
    var identifier by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordConfirmation by remember { mutableStateOf("") }
    var isPasswordVisible by remember { mutableStateOf(false) }
    var isPasswordConfirmationVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isRegistering by remember { mutableStateOf(false) }

    BackHandler(enabled = !isRegistering, onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        MedCareOfflineBanner(
            visible = !isOnline,
            onRetry = onRetryConnection,
            message = "Không có kết nối mạng. Hãy thử lại sau khi kết nối ổn định."
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack, enabled = !isRegistering) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Quay lại đăng nhập"
                )
            }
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
                Text(
                    text = "MedCare",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "TÀI KHOẢN BỆNH NHÂN",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Tạo tài khoản bệnh nhân",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "Đăng ký để quản lý hồ sơ sức khỏe và sử dụng các dịch vụ MedCare.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val nameError = ProfileValidation.nameError(fullName)
            OutlinedTextField(
                value = fullName,
                onValueChange = { fullName = it.take(100) },
                label = { Text("Họ và tên") },
                supportingText = nameError?.let { { Text(it) } },
                isError = nameError != null,
                leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                singleLine = true,
                enabled = !isRegistering,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = identifier,
                onValueChange = { identifier = it.filter(Char::isDigit).take(12) },
                label = { Text("Số CCCD/CMND") },
                supportingText = { Text("Dùng số này để đăng nhập") },
                leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                enabled = !isRegistering,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.filter(Char::isDigit).take(12) },
                label = { Text("Số điện thoại") },
                leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                singleLine = true,
                enabled = !isRegistering,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it.take(128) },
                label = { Text("Mật khẩu") },
                supportingText = { Text("Tối thiểu 8 ký tự") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                trailingIcon = {
                    IconButton(onClick = { isPasswordVisible = !isPasswordVisible }) {
                        Icon(
                            imageVector = if (isPasswordVisible) {
                                Icons.Default.VisibilityOff
                            } else {
                                Icons.Default.Visibility
                            },
                            contentDescription = if (isPasswordVisible) "Ẩn mật khẩu" else "Hiện mật khẩu"
                        )
                    }
                },
                visualTransformation = if (isPasswordVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                enabled = !isRegistering,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = passwordConfirmation,
                onValueChange = { passwordConfirmation = it.take(128) },
                label = { Text("Nhập lại mật khẩu") },
                leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                trailingIcon = {
                    IconButton(
                        onClick = {
                            isPasswordConfirmationVisible = !isPasswordConfirmationVisible
                        }
                    ) {
                        Icon(
                            imageVector = if (isPasswordConfirmationVisible) {
                                Icons.Default.VisibilityOff
                            } else {
                                Icons.Default.Visibility
                            },
                            contentDescription = if (isPasswordConfirmationVisible) {
                                "Ẩn mật khẩu nhập lại"
                            } else {
                                "Hiện mật khẩu nhập lại"
                            }
                        )
                    }
                },
                visualTransformation = if (isPasswordConfirmationVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                enabled = !isRegistering,
                modifier = Modifier.fillMaxWidth()
            )
        }

        errorMessage?.let { message ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        MedCarePrimaryButton(
            text = if (isRegistering) "Đang tạo tài khoản..." else "Tạo tài khoản",
            loading = isRegistering,
            enabled = !isRegistering,
            onClick = {
                val cleanName = fullName.trim()
                val nameValidationError = ProfileValidation.requiredNameError(cleanName)
                when {
                    nameValidationError != null ->
                        errorMessage = nameValidationError
                    identifier.length !in 9..12 ->
                        errorMessage = "Số CCCD/CMND phải gồm từ 9 đến 12 chữ số."
                    phone.length !in 9..12 ->
                        errorMessage = "Số điện thoại phải gồm từ 9 đến 12 chữ số."
                    password.length !in 8..128 ->
                        errorMessage = "Mật khẩu phải có từ 8 đến 128 ký tự."
                    password != passwordConfirmation ->
                        errorMessage = "Mật khẩu nhập lại không khớp."
                    else -> {
                        errorMessage = null
                        isRegistering = true
                        onRegisterPatient(cleanName, identifier, phone, password) { error ->
                            isRegistering = false
                            if (error == null) {
                                onRegistrationSuccess(identifier, password)
                                password = ""
                                passwordConfirmation = ""
                            } else {
                                errorMessage = error
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Đã có tài khoản?",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TextButton(onClick = onBack, enabled = !isRegistering) {
                Text("Đăng nhập")
            }
        }
    }
}
