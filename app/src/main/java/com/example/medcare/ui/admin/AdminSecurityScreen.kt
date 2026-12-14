package com.example.medcare.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.UserRole
import com.example.medcare.ui.components.MedCareAlertBanner
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.components.MedCareSectionHeader
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareTonalButton
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.components.brandIcon
import com.example.medcare.ui.components.displayBadge
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class AdminSecurityOverview(
    val activeAccounts: Int,
    val lockedAccounts: Int,
    val totalAuditEntries: Int
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminSecurityScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    isOnline: Boolean = true,
    onProfileClick: () -> Unit = {}
) {
    var enforce2FA by remember(accountId) { mutableStateOf(true) }
    var autoLock by remember(accountId) { mutableStateOf(true) }
    var ipWhitelisting by remember(accountId) { mutableStateOf(true) }
    var uiState by remember(accountId) { mutableStateOf<UiState<AdminSecurityOverview>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var securityNotice by remember(accountId) { mutableStateOf<String?>(null) }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(AdminSecurityOverview(activeAccounts = 4, lockedAccounts = 0, totalAuditEntries = 6))
            return@LaunchedEffect
        }
        uiState = UiState.Loading
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val accounts = repository.getAllAccountsForAdmin(accountId)
                val logs = repository.getAuditLogsForAdmin(accountId)
                UiState.Success(
                    AdminSecurityOverview(
                        activeAccounts = accounts.count { it.active },
                        lockedAccounts = accounts.count { !it.active },
                        totalAuditEntries = logs.size
                    )
                )
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải trạng thái an ninh",
                    message = "Đã xảy ra lỗi khi kiểm tra chính sách bảo mật từ cơ sở dữ liệu."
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
            onNotificationClick = {
                securityNotice = "Phiên làm việc sẽ tự động hết hạn và yêu cầu đăng nhập lại sau thời gian quy định."
            },
            onProfileClick = onProfileClick
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Security,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "TRUNG TÂM AN NINH & SAO LƯU",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                MedCareStatusBadge(
                    text = if (isOnline) "Trực tuyến" else "Ngoại tuyến",
                    containerColor = if (isOnline) {
                        MaterialTheme.medCareColors.successContainer
                    } else {
                        MaterialTheme.medCareColors.warningContainer
                    },
                    contentColor = if (isOnline) {
                        MaterialTheme.medCareColors.onSuccessContainer
                    } else {
                        MaterialTheme.medCareColors.onWarningContainer
                    }
                )
            }

            if (securityNotice != null) {
                MedCareAlertBanner(
                    icon = Icons.Default.Security,
                    title = "Trạng thái bảo mật",
                    message = securityNotice.orEmpty(),
                    containerColor = MaterialTheme.medCareColors.infoContainer,
                    contentColor = MaterialTheme.medCareColors.onInfoContainer,
                    accentColor = MaterialTheme.colorScheme.primary
                )
            }

            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang kiểm tra trạng thái an ninh...",
                onRetry = { reloadKey++ }
            ) { overview ->
                MedCareCard(containerColor = MaterialTheme.medCareColors.infoContainer) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "TRẠNG THÁI AN NINH TOÀN VIỆN",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.medCareColors.success
                            )
                            Text(
                                text = "HỆ THỐNG BẢO MẬT TỐI ƯU",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${overview.activeAccounts} tài khoản hoạt động • ${overview.lockedAccounts} bị khóa • ${overview.totalAuditEntries} bản ghi kiểm toán",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "Chưa xác minh",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "Điểm số",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.medCareColors.success
                                )
                            }
                        }
                    }
                }
            }

            MedCareSectionHeader(title = "Tiêu chuẩn mã hóa & Hạ tầng")

            MedCareCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Mã hóa dữ liệu y tế cục bộ & truyền tải",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Băm mật khẩu SHA-256, phiên làm việc có thời hạn và cô lập dữ liệu theo vai trò.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    MedCareStatusBadge(
                        text = "Khóa phiên tự động khi hết hạn hoặc đăng xuất",
                        containerColor = MaterialTheme.medCareColors.successContainer,
                        contentColor = MaterialTheme.medCareColors.onSuccessContainer
                    )
                }
            }

            MedCareSectionHeader(title = "Sao lưu tự động & Dự phòng")

            MedCareCard {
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "BẢN SAO LƯU GẦN NHẤT",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Chưa có dữ liệu kiểm chứng",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Trạng thái sao lưu chưa được xác nhận bởi API.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        MedCareStatusBadge(
                            text = "Sẵn sàng",
                            containerColor = MaterialTheme.medCareColors.successContainer,
                            contentColor = MaterialTheme.medCareColors.onSuccessContainer
                        )
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MedCarePrimaryButton(
                            text = "Sao lưu ngay",
                            icon = Icons.Default.CloudUpload,
                            enabled = isOnline,
                            onClick = {
                                if (repository == null) {
                                    securityNotice = "Sao lưu cần kết nối API được cấu hình và xác nhận."
                                } else {
                                    securityNotice = "Chức năng sao lưu chỉ thực hiện sau khi API xác nhận và ghi nhận."
                                }
                            },
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        MedCareTonalButton(
                            text = "Kiểm tra khôi phục",
                            onClick = {
                                securityNotice = "Khôi phục thử chỉ được phép trong môi trường thử nghiệm và cần xác nhận."
                            }
                        )
                    }
                }
            }

            MedCareSectionHeader(title = "Cấu hình chính sách bảo mật")

            MedCareCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SecurityToggleRow(
                        title = "Bắt buộc xác thực 2 bước (OTP)",
                        subtitle = "Áp dụng cho 100% tài khoản Bác sĩ và Quản trị viên",
                        checked = enforce2FA,
                        onCheckedChange = { enforce2FA = it }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SecurityToggleRow(
                        title = "Tự động khóa phiên làm việc",
                        subtitle = "Yêu cầu đăng nhập lại ngay khi phiên hết hạn",
                        checked = autoLock,
                        onCheckedChange = { autoLock = it }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SecurityToggleRow(
                        title = "Giới hạn truy cập mạng nội bộ",
                        subtitle = "Ghi nhận cảnh báo khi mất kết nối hoặc đổi môi trường",
                        checked = ipWhitelisting,
                        onCheckedChange = { ipWhitelisting = it }
                    )
                }
            }
        }
    }
}

@Composable
private fun SecurityToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics {
                contentDescription = "$title: ${if (checked) "Đang bật" else "Đang tắt"}"
            }
        )
    }
}

@Preview(showBackground = true)
@Composable
fun AdminSecurityScreenPreview() {
    MedCareTheme {
        AdminSecurityScreen()
    }
}
