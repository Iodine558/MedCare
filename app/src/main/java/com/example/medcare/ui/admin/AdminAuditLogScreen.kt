package com.example.medcare.ui.admin

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.AuditLogEntry
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.UserRole
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.example.medcare.data.AuditLogCsv
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.ui.components.ActionNotice
import com.example.medcare.ui.components.MedCareNotice
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.launch
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareEmptyState
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCareSearchField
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdminAuditLogScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    onProfileClick: () -> Unit = {}
) {
    var searchQuery by remember(accountId) { mutableStateOf("") }
    var selectedCategory by remember(accountId) { mutableIntStateOf(0) } // 0: Tất cả, 1: Tài khoản/Bảo mật, 2: Lâm sàng
    var uiState by remember(accountId) { mutableStateOf<UiState<List<AuditLogEntry>>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var statusNotice by remember(accountId) { mutableStateOf<ActionNotice?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val logs = (uiState as? UiState.Success)?.data
        if (uri != null && logs != null) {
            scope.launch {
                val saved = withContext(Dispatchers.IO) {
                    try {
                        val stream = context.contentResolver.openOutputStream(uri, "wt")
                        stream?.use { it.write(AuditLogCsv.build(logs).toByteArray(Charsets.UTF_8)) }
                        stream != null
                    } catch (error: IOException) {
                        Log.e("AdminAuditLog", "Could not export audit log", error)
                        false
                    }
                }
                statusNotice = if (saved) ActionNotice("Đã lưu ${logs.size} bản ghi ra tệp CSV.")
                else ActionNotice("Không ghi được tệp. Hãy chọn thư mục khác.", true)
            }
        }
    }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(previewAuditLogs())
            return@LaunchedEffect
        }
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val logs = repository.getAuditLogsForAdmin(accountId)
                if (logs.isEmpty()) {
                    UiState.Empty(
                        title = "Chưa có nhật ký kiểm toán",
                        message = "Các thao tác đặt khám, kê đơn, khóa/mở tài khoản sẽ được ghi nhận tự động tại đây."
                    )
                } else {
                    UiState.Success(logs)
                }
            }.getOrElse {
                UiState.Error(
                    title = "Không thể tải Audit Log",
                    message = "Đã xảy ra lỗi khi đọc nhật ký từ cơ sở dữ liệu."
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
            notificationContentDescription = "Tải lại nhật ký",
            onNotificationClick = {
                reloadKey++
                statusNotice = ActionNotice("Đã tải lại nhật ký.")
            },
            onProfileClick = onProfileClick
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Nhật ký hệ thống",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() }
                )
            }

            Surface(
                color = MaterialTheme.medCareColors.surfaceSubtle,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Verified,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Không sửa, không xóa từ ứng dụng",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Ghi lại thay đổi tài khoản, đặt lịch, chẩn đoán, kê đơn và sao lưu cùng người thực hiện.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            MedCareNotice(notice = statusNotice, onDismiss = { statusNotice = null })
            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải nhật ký kiểm toán...",
                onRetry = { reloadKey++ }
            ) { logs ->
                val securityCount = logs.count {
                    it.entityType.equals("ACCOUNT", ignoreCase = true) ||
                        it.action.contains("LOCK", ignoreCase = true)
                }
                val clinicalCount = logs.size - securityCount

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    AuditMetricTile(
                        label = "Tổng bản ghi",
                        value = logs.size.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    AuditMetricTile(
                        label = "Lâm sàng",
                        value = clinicalCount.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    AuditMetricTile(
                        label = "Bảo mật / TK",
                        value = securityCount.toString(),
                        isHighlight = securityCount > 0,
                        modifier = Modifier.weight(1f)
                    )
                }

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MedCareTonalButton(
                        text = "Làm mới nhật ký",
                        icon = Icons.Default.Refresh,
                        onClick = { reloadKey++ }
                    )
                    MedCareTonalButton(
                        text = "Xuất CSV",
                        icon = Icons.Default.FileDownload,
                        onClick = {
                            exportCsv.launch("medcare-nhat-ky-${LocalDate.now()}.csv")
                        }
                    )
                }

                MedCareSearchField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "Tìm theo hành động, người thực hiện, chi tiết..."
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MedCareFilterChip(
                        title = "Tất cả",
                        count = logs.size,
                        selected = selectedCategory == 0,
                        onClick = { selectedCategory = 0 }
                    )
                    MedCareFilterChip(
                        title = "Tài khoản & Bảo mật",
                        count = securityCount,
                        selected = selectedCategory == 1,
                        onClick = { selectedCategory = 1 }
                    )
                    MedCareFilterChip(
                        title = "Lâm sàng",
                        count = clinicalCount,
                        selected = selectedCategory == 2,
                        onClick = { selectedCategory = 2 }
                    )
                }

                val filtered = logs.filter { entry ->
                    val isSecurity = entry.entityType.equals("ACCOUNT", ignoreCase = true) ||
                        entry.action.contains("LOCK", ignoreCase = true)
                    val matchesCategory = when (selectedCategory) {
                        1 -> isSecurity
                        2 -> !isSecurity
                        else -> true
                    }
                    val query = searchQuery.trim()
                    val matchesQuery = query.isEmpty() ||
                        entry.action.contains(query, ignoreCase = true) ||
                        AuditLogCsv.label(entry.action).contains(query, ignoreCase = true) ||
                        (entry.actorName?.contains(query, ignoreCase = true) == true) ||
                        (entry.details?.contains(query, ignoreCase = true) == true) ||
                        (entry.entityId?.contains(query, ignoreCase = true) == true)
                    matchesCategory && matchesQuery
                }

                MedCareSectionHeader(
                    title = "Bản ghi (${filtered.size})"
                )

                if (filtered.isEmpty()) {
                    MedCareEmptyState(
                        title = "Không có bản ghi phù hợp",
                        message = "Hãy thử xóa từ khóa tìm kiếm hoặc chọn bộ lọc khác.",
                        actionLabel = "Xóa bộ lọc",
                        onAction = {
                            searchQuery = ""
                            selectedCategory = 0
                        }
                    )
                } else {
                    filtered.forEach { entry ->
                        AuditLogEntryCard(entry = entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditMetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    isHighlight: Boolean = false
) {
    MedCareCard(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .semantics(mergeDescendants = true) {
                    contentDescription = "$label: $value"
                },
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = if (isHighlight) MaterialTheme.medCareColors.warning else MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun AuditLogEntryCard(entry: AuditLogEntry) {
    val isCritical = entry.action.contains("LOCK", ignoreCase = true) &&
        !entry.action.contains("UNLOCK", ignoreCase = true)

    MedCareCard(
        border = if (isCritical) BorderStroke(1.dp, MaterialTheme.colorScheme.error) else null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MedCareStatusBadge(
                    text = AuditLogCsv.label(entry.action),
                    containerColor = if (isCritical) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                    contentColor = if (isCritical) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    }
                )
                Text(
                    text = ClinicSchedule.formatDateTime(entry.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = entry.actorName ?: "Hệ thống MedCare",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Text(
                text = entry.details ?: "Thao tác trên ${entry.entityType}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Đối tượng: ${entry.entityType}${entry.entityId?.let { " #$it" } ?: ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Log #${entry.id}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun previewAuditLogs() = listOf(
    AuditLogEntry(
        id = 1L,
        accountId = 3L,
        actorName = "BS. Lê Thu Hà",
        action = "CREATE_PRESCRIPTION",
        entityType = "PRESCRIPTION",
        entityId = "RX-1024",
        details = "Kê đơn Cetirizine 10mg cho BN #1",
        createdAt = "2026-04-12T09:15:00"
    ),
    AuditLogEntry(
        id = 2L,
        accountId = 4L,
        actorName = "Quản trị viên hệ thống",
        action = "LOCK_ACCOUNT",
        entityType = "ACCOUNT",
        entityId = "2",
        details = "Khóa tạm thời tài khoản #2 để rà soát bảo mật",
        createdAt = "2026-04-12T08:40:00"
    )
)

@Preview(showBackground = true)
@Composable
fun AdminAuditLogScreenPreview() {
    MedCareTheme {
        AdminAuditLogScreen()
    }
}
