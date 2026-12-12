package com.example.medcare.ui.patient

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FamilyRestroom
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.Charge
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.Patient
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareDangerButton
import com.example.medcare.ui.components.MedCareLogoutDialog
import com.example.medcare.ui.components.MedCareMenuRow
import com.example.medcare.ui.components.MedCareSectionHeader
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareTonalButton
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PatientProfileData(
    val patient: Patient,
    val charges: List<Charge>
)

@Composable
fun PatientProfileScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    patientName: String,
    medicalRecordCode: String,
    onProfileClick: () -> Unit = {},
    onLogout: () -> Unit = {},
    onHelpClick: (() -> Unit)? = null
) {
    var showInternalHelp by remember(accountId) { mutableStateOf(false) }
    val handleHelpClick = onHelpClick ?: { showInternalHelp = true }

    if (showInternalHelp) {
        PatientHelpScreen(onBack = { showInternalHelp = false })
        return
    }

    var uiState by remember(accountId) { mutableStateOf<UiState<PatientProfileData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var showLogoutDialog by remember(accountId) { mutableStateOf(false) }
    var infoDialogTitle by remember(accountId) { mutableStateOf<String?>(null) }
    var infoDialogBody by remember(accountId) { mutableStateOf<String?>(null) }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(
                PatientProfileData(
                    patient = Patient(1L, 1L, "MR-DEMO-001", "Nguyễn Minh An", "1995-04-18", "Nữ", "0900000001", "123 Hư cấu, Quận 1"),
                    charges = emptyList()
                )
            )
            return@LaunchedEffect
        }
        uiState = UiState.Loading
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val patient = repository.getPatientByAccountId(accountId)
                if (patient == null) {
                    UiState.Empty(
                        title = "Chưa có hồ sơ cá nhân",
                        message = "Không tìm thấy thông tin bệnh nhân cho tài khoản hiện tại."
                    )
                } else {
                    val charges = repository.getChargesForPatient(patient.id, accountId)
                    UiState.Success(PatientProfileData(patient, charges))
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải hồ sơ cá nhân",
                    message = "Vui lòng thử lại sau."
                )
            }
        }
    }

    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scrollState)
            .padding(bottom = 84.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "CÁ NHÂN • BỆNH NHÂN",
            onProfileClick = onProfileClick
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column {
                Text(
                    text = "Cá nhân",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = "Quản lý tài khoản và thông tin sức khỏe",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text("Cá nhân", fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF131B2E))
                Text("Quản lý tài khoản và thông tin sức khỏe", fontSize = 13.sp, color = Color(0xFF3F4850))
            }

            // Patient Profile Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFE2E2EC)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(32.dp), tint = Color(0xFF006194))
                        }
                        Column {
                            Text(patientName, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF131B2E))
                            Text("Mã BN: $medicalRecordCode", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Color(0xFF006194))
                        }
                    }

                    Button(
                        onClick = { },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEAEDFF)),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, tint = Color(0xFF006194), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Chỉnh sửa thông tin cá nhân", color = Color(0xFF006194), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                }
            }

            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải hồ sơ cá nhân...",
                onRetry = { reloadKey++ }
            ) { data ->
                val patient = data.patient

                MedCareCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = CircleShape,
                                modifier = Modifier.size(56.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(30.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = patient.fullName,
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Mã HS: ${patient.medicalRecordCode} • ${patient.phone ?: "Chưa có SĐT"}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                if (!patient.address.isNullOrBlank()) {
                                    Text(
                                        text = patient.address,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text("THẺ KHÁM CHỮA BỆNH", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Icon(Icons.Default.CreditCard, contentDescription = null, tint = Color.White)
                        }

                        Column {
                            Text(patientName, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                            Text(medicalRecordCode, color = Color(0xFFCCE5FF), fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }

                        MedCareTonalButton(
                            text = "Thông tin hành chính",
                            icon = Icons.Default.Edit,
                            onClick = {
                                infoDialogTitle = "Thông tin cá nhân"
                                infoDialogBody = "Họ tên: ${patient.fullName}\nMã hồ sơ: ${patient.medicalRecordCode}\nNgày sinh: ${patient.dateOfBirth ?: "-"}\nGiới tính: ${patient.gender ?: "-"}\nSĐT: ${patient.phone ?: "-"}\nĐịa chỉ: ${patient.address ?: "-"}"
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Digital Card
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MedCareSectionHeader(title = "Hồ sơ & thẻ y tế")

                    MedCareCard(containerColor = MaterialTheme.colorScheme.primary) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "THẺ KHÁM CHỮA BỆNH",
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Icon(
                                    imageVector = Icons.Default.CreditCard,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }

                            Column {
                                Text(
                                    text = patient.fullName,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = patient.medicalRecordCode,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }

                            MedCareTonalButton(
                                text = "Xem mã QR thẻ KCB",
                                icon = Icons.Default.QrCode,
                                containerColor = MaterialTheme.colorScheme.onPrimary,
                                contentColor = MaterialTheme.colorScheme.primary,
                                onClick = {
                                    infoDialogTitle = "Mã QR Thẻ Khám Chữa Bệnh"
                                    infoDialogBody = "Mã định danh QR: ${patient.medicalRecordCode}\nBệnh nhân: ${patient.fullName}\nDùng mã này tại Kiosk tiếp đón bệnh viện."
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    MedCareCard {
                        Column {
                            MedCareMenuRow(
                                icon = Icons.Default.Receipt,
                                title = "Viện phí & Hóa đơn",
                                subtitle = "${data.charges.size} hóa đơn đã ghi nhận",
                                onClick = {
                                    infoDialogTitle = "Viện phí & Hóa đơn"
                                    infoDialogBody = if (data.charges.isEmpty()) {
                                        "Chưa có hóa đơn viện phí nào."
                                    } else {
                                        data.charges.joinToString("\n") {
                                            "• ${it.code}: ${it.description} — ${it.amountMinor}đ (${it.status})"
                                        }
                                    }
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.HealthAndSafety,
                                title = "Bảo hiểm y tế",
                                subtitle = "Quản lý thông tin bảo hiểm (KAN-24)",
                                onClick = {
                                    infoDialogTitle = "Bảo hiểm y tế"
                                    infoDialogBody = "Thông tin BHYT chi tiết sẽ được đồng bộ trong mô-đun KAN-24."
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.FamilyRestroom,
                                title = "Hồ sơ người thân",
                                subtitle = "Thêm và quản lý người thân (KAN-24)",
                                onClick = {
                                    infoDialogTitle = "Hồ sơ người thân"
                                    infoDialogBody = "Tính năng liên kết hồ sơ người thân đang được theo dõi tại KAN-24."
                                }
                            )
                        }
                    }
                }

                // Account Settings
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MedCareSectionHeader(title = "Cài đặt tài khoản")
                    MedCareCard {
                        Column {
                            MedCareMenuRow(
                                icon = Icons.Default.NotificationsActive,
                                title = "Thông báo & nhắc nhở",
                                onClick = {
                                    infoDialogTitle = "Thông báo & nhắc nhở"
                                    infoDialogBody = "Nhắc lịch tái khám và uống thuốc đang được bật."
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.Lock,
                                title = "Mật khẩu & bảo mật",
                                subtitle = "Phiên đăng nhập tự hết hạn sau 30 phút",
                                onClick = {
                                    infoDialogTitle = "Bảo mật tài khoản"
                                    infoDialogBody = "Hệ thống tự động khóa khi nhập sai quá 5 lần và hết phiên sau 30 phút."
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.Language,
                                title = "Ngôn ngữ",
                                badgeText = "Tiếng Việt",
                                onClick = {}
                            )
                        }
                    }
                }

                // Help & Info
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MedCareSectionHeader(title = "Hỗ trợ & thông tin")
                    MedCareCard {
                        Column {
                            MedCareMenuRow(
                                icon = Icons.AutoMirrored.Filled.Help,
                                title = "Hướng dẫn sử dụng & Trợ giúp",
                                subtitle = "Quy trình khám, tra cứu CLS & lộ trình KAN-24/25",
                                onClick = handleHelpClick
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.SupportAgent,
                                title = "Liên hệ hỗ trợ",
                                subtitle = "Tổng đài 1900 8866",
                                onClick = {
                                    infoDialogTitle = "Liên hệ hỗ trợ"
                                    infoDialogBody = "Tổng đài hỗ trợ bệnh nhân MedCare: 1900 8866 (24/7)."
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            MedCareMenuRow(
                                icon = Icons.Default.PrivacyTip,
                                title = "Điều khoản & quyền riêng tư",
                                onClick = {
                                    infoDialogTitle = "Quyền riêng tư"
                                    infoDialogBody = "Dữ liệu bệnh án được phân quyền nghiêm ngặt theo vai trò và chỉ hiển thị cho chủ sở hữu hợp lệ."
                                }
                            )
                        }
                    }
                }

                // Sign out
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MedCareDangerButton(
                        text = "Đăng xuất",
                        onClick = { showLogoutDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "MedCare • Chăm sóc sức khỏe của bạn",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    MedCareLogoutDialog(
        visible = showLogoutDialog,
        roleDescription = "ứng dụng MedCare",
        onDismiss = { showLogoutDialog = false },
        onConfirmLogout = {
            showLogoutDialog = false
            onLogout()
        }
    )

    if (infoDialogTitle != null && infoDialogBody != null) {
        AlertDialog(
            onDismissRequest = {
                infoDialogTitle = null
                infoDialogBody = null
            },
            title = { Text(infoDialogTitle!!) },
            text = { Text(infoDialogBody!!) },
            confirmButton = {
                TextButton(
                    onClick = {
                        infoDialogTitle = null
                        infoDialogBody = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Đóng")
                }
            }
        )
    }
}

@Preview(showBackground = true)
@Composable
fun PatientProfileScreenPreview() {
    MedCareTheme {
        PatientProfileScreen(
            patientName = "Nguyễn Minh An",
            medicalRecordCode = "MR-DEMO-001"
        )
    }
}
