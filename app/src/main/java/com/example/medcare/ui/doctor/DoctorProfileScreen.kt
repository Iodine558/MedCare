package com.example.medcare.ui.doctor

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
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.WorkspacePremium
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.Doctor
import com.example.medcare.data.MedCareRepository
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

@Composable
fun DoctorProfileScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    onProfileClick: () -> Unit = {},
    onLogout: () -> Unit = {}
) {
    var uiState by remember(accountId) { mutableStateOf<UiState<Doctor>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var showLogoutDialog by remember(accountId) { mutableStateOf(false) }
    var infoDialog by remember(accountId) { mutableStateOf<Pair<String, String>?>(null) }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(Doctor(1L, 3L, "LIC-DEMO-001", "BS. Lê Thu Hà", "Nội tổng quát"))
            return@LaunchedEffect
        }
        uiState = UiState.Loading
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val doc = repository.getDoctorByAccountId(accountId)
                if (doc == null) {
                    UiState.Empty(
                        title = "Chưa có hồ sơ bác sĩ",
                        message = "Không tìm thấy thông tin hành nghề gắn với tài khoản này."
                    )
                } else {
                    UiState.Success(doc)
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải hồ sơ bác sĩ",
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
            .padding(bottom = 24.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "BÁC SĨ",
            hasAlertNotifications = true,
            notificationContentDescription = "Thông báo ca trực",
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
                    text = "Hồ sơ bác sĩ",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = "Quản lý thông tin cá nhân và lịch công tác",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải hồ sơ bác sĩ...",
                onRetry = { reloadKey++ }
            ) { doctor ->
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
                                    text = doctor.fullName,
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Text(
                                    text = "${doctor.specialty ?: "Đa khoa"} • Mã CCHN: ${doctor.licenseCode}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        MedCareTonalButton(
                            text = "Thông tin hành nghề",
                            icon = Icons.Default.Edit,
                            onClick = {
                                infoDialog = "Thông tin bác sĩ" to "Họ tên: ${doctor.fullName}\nChuyên khoa: ${doctor.specialty ?: "Đa khoa"}\nMã CCHN: ${doctor.licenseCode}"
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                MedCareSectionHeader(title = "Chứng chỉ & Công tác")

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
                                text = "CHỨNG CHỈ HÀNH NGHỀ BÁC SĨ",
                                color = MaterialTheme.colorScheme.onPrimary,
                                style = MaterialTheme.typography.labelSmall
                            )
                            Icon(
                                imageVector = Icons.Default.Badge,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }

                        Column {
                            Text(
                                text = doctor.fullName,
                                color = MaterialTheme.colorScheme.onPrimary,
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                text = "CCHN: ${doctor.licenseCode} • ${doctor.specialty ?: "Nội tổng quát"}",
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }

                        MedCareTonalButton(
                            text = "Xem mã QR thông tin bác sĩ",
                            icon = Icons.Default.QrCode,
                            containerColor = MaterialTheme.colorScheme.onPrimary,
                            contentColor = MaterialTheme.colorScheme.primary,
                            onClick = {
                                infoDialog = "QR Bác sĩ" to "Mã định danh: ${doctor.licenseCode}\nBác sĩ: ${doctor.fullName}"
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                MedCareCard {
                    Column {
                        MedCareMenuRow(
                            icon = Icons.Default.Event,
                            title = "Lịch trực & Ca làm việc",
                            subtitle = "Quản lý lịch phân công bệnh viện"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.Default.WorkspacePremium,
                            title = "Bằng cấp & Chứng chỉ",
                            subtitle = "Chứng chỉ chuyên môn y khoa"
                        )
                    }
                }

                MedCareSectionHeader(title = "Cài đặt & Quyền riêng tư")
                MedCareCard {
                    Column {
                        MedCareMenuRow(
                            icon = Icons.Default.Draw,
                            title = "Chữ ký số & Đơn thuốc điện tử",
                            subtitle = "Cấu hình ký số đơn thuốc"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.Default.NotificationsActive,
                            title = "Thông báo ca trực & Báo động"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.Default.Lock,
                            title = "Mật khẩu & Bảo mật",
                            subtitle = "Xác thực OTP bắt buộc cho nhân viên"
                        )
                    }
                }

                MedCareSectionHeader(title = "Hỗ trợ kỹ thuật")
                MedCareCard {
                    Column {
                        MedCareMenuRow(
                            icon = Icons.AutoMirrored.Filled.Help,
                            title = "Hướng dẫn quy trình khám bệnh"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.Default.SupportAgent,
                            title = "Hỗ trợ CNTT Bệnh viện (IT Support)"
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MedCareDangerButton(
                        text = "Đăng xuất",
                        onClick = { showLogoutDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "MedCare • Hệ thống Quản lý Y tế Bệnh viện",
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
        roleDescription = "tài khoản Bác sĩ",
        onDismiss = { showLogoutDialog = false },
        onConfirmLogout = {
            showLogoutDialog = false
            onLogout()
        }
    )

    infoDialog?.let { (title, body) ->
        AlertDialog(
            onDismissRequest = { infoDialog = null },
            title = { Text(title) },
            text = { Text(body) },
            confirmButton = {
                TextButton(
                    onClick = { infoDialog = null },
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
fun DoctorProfileScreenPreview() {
    MedCareTheme {
        DoctorProfileScreen()
    }
}
