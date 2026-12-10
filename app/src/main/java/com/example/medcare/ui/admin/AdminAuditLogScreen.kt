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
import com.example.medcare.ui.components.MedCareAlertBanner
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
    var statusNotice by remember(accountId) { mutableStateOf<String?>(null) }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId < 0L) {
            uiState = UiState.Success(previewAuditLogs())
            return@LaunchedEffect
        }
        uiState = UiState.Loading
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
            onNotificationClick = {
                statusNotice = "Nhật ký kiểm toán được lưu cục bộ không thể chỉnh sửa từ giao diện người dùng."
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
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MedCareStatusBadge(
                        text = "GIÁM SÁT EMR AUDIT LOG",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    MedCareStatusBadge(
                        text = "Immutable Trail",
                        containerColor = MaterialTheme.medCareColors.successContainer,
                        contentColor = MaterialTheme.medCareColors.onSuccessContainer
                    )
                }
                Text(
                    text = "Truy vết Pháp lý & An toàn Bệnh án",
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
                            text = "Quy chuẩn HIPAA & Bộ Y Tế",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Ghi vết các thao tác thay đổi tài khoản, đặt lịch, chẩn đoán và kê đơn nhằm đảm bảo minh bạch và chống truy cập trái phép.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (statusNotice != null) {
                MedCareAlertBanner(
                    icon = Icons.Default.Verified,
                    title = "Thông tin xuất kiểm toán",
                    message = statusNotice.orEmpty(),
                    containerColor = MaterialTheme.medCareColors.infoContainer,
                    contentColor = MaterialTheme.medCareColors.onInfoContainer,
                    accentColor = MaterialTheme.colorScheme.primary
                )
            }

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
                        text = "Xuất báo cáo (KAN-25)",
                        icon = Icons.Default.FileDownload,
                        onClick = {
                            statusNotice = "Tính năng xuất PDF/CSV ký số đang được theo dõi mở rộng ở KAN-25. Hiện có ${logs.size} bản ghi hợp lệ."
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
                        (entry.actorName?.contains(query, ignoreCase = true) == true) ||
                        (entry.details?.contains(query, ignoreCase = true) == true) ||
                        (entry.entityId?.contains(query, ignoreCase = true) == true)
                    matchesCategory && matchesQuery
                }

                MedCareSectionHeader(
                    title = "Nhật ký thời gian thực (${filtered.size})"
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
                    text = entry.action,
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
                    text = entry.createdAt.replace("T", " "),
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
