package com.example.medcare.ui.admin

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.*
import com.example.medcare.ui.components.*
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import com.example.medcare.ui.theme.medCareColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AdminSecurityOverview(
    val activeAccounts: Int,
    val lockedAccounts: Int,
    val totalAuditEntries: Int,
    val backup: BackupStatus?
)

@Composable
fun AdminSecurityScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    isOnline: Boolean = true,
    onNotificationClick: () -> Unit = {},
    onProfileClick: () -> Unit = {}
) {
    var uiState by remember(accountId) { mutableStateOf<UiState<AdminSecurityOverview>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var notice by remember(accountId) { mutableStateOf<ActionNotice?>(null) }
    var isBusy by remember(accountId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(AdminSecurityOverview(4, 0, 6, null))
            return@LaunchedEffect
        }
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val accounts = repository.getAllAccountsForAdmin(accountId)
                UiState.Success(
                    AdminSecurityOverview(
                        activeAccounts = accounts.count { it.active },
                        lockedAccounts = accounts.count { !it.active },
                        totalAuditEntries = repository.getAuditLogsForAdmin(accountId).size,
                        backup = repository.getBackupStatusForAdmin(accountId)
                    )
                )
            }.getOrElse {
                UiState.Error(title = "Không thể tải trạng thái bảo mật", message = "Vui lòng thử lại.")
            }
        }
    }

    fun runBackupAction(action: MedCareRepository.() -> BackupRestoreResult?) {
        val store = repository ?: return
        if (isBusy) return
        isBusy = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    store.action()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Log.e("AdminSecurity", "Backup action failed", error)
                    null
                }
            }
            isBusy = false
            notice = if (result == null) ActionNotice("Không thực hiện được. Vui lòng thử lại.", true)
            else ActionNotice(result.message, isError = !result.success)
            reloadKey++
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
            onNotificationClick = onNotificationClick,
            onProfileClick = onProfileClick
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Bảo mật & sao lưu",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.semantics { heading() }
            )
            MedCareNotice(notice = notice, onDismiss = { notice = null })
            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang kiểm tra...",
                onRetry = { reloadKey++ }
            ) { overview ->
                MedCareCard(containerColor = MaterialTheme.medCareColors.infoContainer) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "${overview.activeAccounts} tài khoản đang hoạt động",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.medCareColors.onInfoContainer
                        )
                        Text(
                            "${overview.lockedAccounts} tài khoản bị khóa, ${overview.totalAuditEntries} bản ghi nhật ký",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.medCareColors.onInfoContainer
                        )
                    }
                }

                MedCareSectionHeader(title = "Sao lưu")
                MedCareCard {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val last = overview.backup?.lastBackupAt
                        Text(
                            if (last == null) "Chưa có bản sao lưu" else "Lần gần nhất ${ClinicSchedule.formatDateTime(last)}",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            if (repository?.isRemoteApiEnabled == true) "Bản sao lưu nằm trên máy chủ MedCare."
                            else "Giữ 3 bản gần nhất trong bộ nhớ riêng của ứng dụng. Gỡ ứng dụng sẽ mất các bản này.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        MedCarePrimaryButton(
                            text = "Sao lưu ngay",
                            icon = Icons.Default.CloudUpload,
                            loading = isBusy,
                            enabled = !isBusy && (isOnline || repository?.isRemoteApiEnabled != true),
                            onClick = { runBackupAction { runBackupForAdmin(accountId, confirmed = true) } },
                            modifier = Modifier.fillMaxWidth()
                        )
                        MedCareTonalButton(
                            text = "Kiểm tra bản sao lưu",
                            icon = Icons.Default.FactCheck,
                            enabled = !isBusy && last != null,
                            onClick = { runBackupAction { testRestoreForAdmin(accountId, confirmed = true) } },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            MedCareSectionHeader(title = "Chính sách đang áp dụng")
            MedCareCard {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PolicyRow("Xác thực OTP", "Bắt buộc với bác sĩ và quản trị viên")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PolicyRow("Phiên đăng nhập", "Giữ trên máy đến khi người dùng đăng xuất")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PolicyRow("Chặn dò mật khẩu", "Khóa 5 phút sau 5 lần nhập sai")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PolicyRow("Bảo vệ mật khẩu", "Chỉ lưu bản băm có muối riêng cho từng tài khoản")
                }
            }
        }
    }
}

@Composable
private fun PolicyRow(title: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        MedCareStatusBadge(
            text = "Luôn bật",
            containerColor = MaterialTheme.medCareColors.successContainer,
            contentColor = MaterialTheme.medCareColors.onSuccessContainer
        )
    }
}

@Preview(showBackground = true)
@Composable
fun AdminSecurityScreenPreview() {
    MedCareTheme { AdminSecurityScreen() }
}
