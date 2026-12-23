package com.example.medcare.ui.admin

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
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.HeadsetMic
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VpnKey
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
import com.example.medcare.data.AccountSummary
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.UserRole
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareDangerButton
import com.example.medcare.ui.components.MedCareLogoutDialog
import com.example.medcare.ui.components.MedCareMenuRow
import androidx.compose.ui.platform.LocalContext
import com.example.medcare.ui.components.dialHotline
import com.example.medcare.ui.components.MedCareSectionHeader
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareTonalButton
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.components.brandIcon
import com.example.medcare.ui.components.displayBadge
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AdminProfileScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    onProfileClick: () -> Unit = {},
    onNavigateToAccounts: () -> Unit = {},
    onNavigateToAuditLog: () -> Unit = {},
    onNavigateToSecurity: () -> Unit = {},
    onLogout: () -> Unit = {}
) {
    var uiState by remember(accountId) { mutableStateOf<UiState<AccountSummary>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var showLogoutDialog by remember(accountId) { mutableStateOf(false) }
    val context = LocalContext.current
    var dialogTitle by remember(accountId) { mutableStateOf<String?>(null) }
    var dialogMessage by remember(accountId) { mutableStateOf<String?>(null) }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(
                AccountSummary(
                    accountId = -1L,
                    username = "admin",
                    identifier = "QT-DEMO-001",
                    roleCode = "ADMIN",
                    roleName = "Quản trị viên",
                    displayName = "Quản trị viên hệ thống",
                    active = true
                )
            )
            return@LaunchedEffect
        }
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val summary = repository.getAccountSummary(accountId)
                if (summary == null) {
                    UiState.Empty(
                        title = "Chưa có hồ sơ quản trị",
                        message = "Không tìm thấy thông tin tài khoản quản trị cho phiên hiện tại."
                    )
                } else {
                    UiState.Success(summary)
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải hồ sơ quản trị",
                    message = "Đã xảy ra lỗi khi đọc thông tin tài khoản từ cơ sở dữ liệu."
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "Quản Trị / Super Admin",
            brandIcon = UserRole.ADMIN.brandIcon(),
            roleBadge = UserRole.ADMIN.displayBadge(),
            roleBadgeContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
            roleBadgeContentColor = MaterialTheme.colorScheme.onTertiaryContainer,
            showNotificationDot = false,
            notificationContentDescription = "Mở nhật ký hệ thống",
            onNotificationClick = onNavigateToAuditLog,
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
                    text = "Hồ sơ Quản trị viên",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = "Quản lý tài khoản Super Admin và cấu hình hệ thống",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải hồ sơ quản trị...",
                onRetry = { reloadKey++ }
            ) { summary ->
                MedCareCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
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
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = summary.displayName,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${summary.roleName} • Mã: ${summary.identifier} (@${summary.username})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                MedCareSectionHeader(title = "Thẩm quyền hệ thống")

                MedCareCard(containerColor = MaterialTheme.colorScheme.primary) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "THẺ THẨM QUYỀN MEDCARE",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                        Column {
                            Text(
                                text = summary.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Text(
                                text = "Quyền hạn: Quản trị tài khoản, Audit Log & Bảo mật",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                            )
                        }
                    }
                }

                MedCareCard {
                    Column {
                        MedCareMenuRow(
                            icon = Icons.Default.ManageAccounts,
                            title = "Phân quyền & Tài khoản (RBAC)",
                            subtitle = "Quản lý vai trò Bệnh nhân, Bác sĩ, Quản trị",
                            onClick = onNavigateToAccounts
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.Default.HistoryEdu,
                            title = "Nhật ký hệ thống & Audit Trail",
                            subtitle = "Kiểm tra thao tác truy cập và thay đổi dữ liệu",
                            onClick = onNavigateToAuditLog
                        )
                    }
                }

                MedCareSectionHeader(title = "Bảo mật & Hạ tầng")

                MedCareCard {
                    Column {
                        MedCareMenuRow(
                            icon = Icons.Default.VpnKey,
                            title = "Chính sách xác thực & Phiên làm việc",
                            subtitle = "Quản lý OTP 2FA và tự động khóa phiên",
                            onClick = onNavigateToSecurity
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.Default.Dns,
                            title = "Sao lưu dữ liệu",
                            subtitle = "Tạo và kiểm tra bản sao lưu",
                            onClick = onNavigateToSecurity
                        )                    }
                }

                MedCareSectionHeader(title = "Hỗ trợ kỹ thuật")

                MedCareCard {
                    Column {
                        MedCareMenuRow(
                            icon = Icons.Default.Description,
                            title = "Quy định vận hành & An toàn thông tin",
                            onClick = {
                                dialogTitle = "Quy định An toàn thông tin"
                                dialogMessage = "Mọi thay đổi trạng thái tài khoản được ghi nhận tự động vào Audit Log và không được chỉnh sửa trực tiếp."
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.Default.HeadsetMic,
                            title = "Gọi hỗ trợ kỹ thuật",
                            subtitle = "1900 8866",
                            onClick = { context.dialHotline() }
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
                        text = "MedCare • Control Center Quản trị",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }

    MedCareLogoutDialog(
        visible = showLogoutDialog,
        roleDescription = "tài khoản Quản trị viên",
        onDismiss = { showLogoutDialog = false },
        onConfirmLogout = {
            showLogoutDialog = false
            onLogout()
        }
    )

    if (dialogTitle != null && dialogMessage != null) {
        AlertDialog(
            onDismissRequest = {
                dialogTitle = null
                dialogMessage = null
            },
            title = {
                Text(
                    text = dialogTitle.orEmpty(),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = dialogMessage.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        dialogTitle = null
                        dialogMessage = null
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
fun AdminProfileScreenPreview() {
    MedCareTheme {
        AdminProfileScreen()
    }
}
