package com.example.medcare.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.filled.RateReview
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.medcare.data.UserRole
import com.example.medcare.ui.theme.AutoResizedText
import com.example.medcare.ui.theme.LocalMedCareWindowSizeClass
import com.example.medcare.ui.theme.MedCareWindowSizeClass

interface MedCareDestination {
    val route: String
    val label: String
    val shortLabel: String
    val accessibilityLabel: String
    val icon: ImageVector
}

enum class PatientDestination(
    override val route: String,
    override val label: String,
    override val shortLabel: String,
    override val accessibilityLabel: String,
    override val icon: ImageVector
) : MedCareDestination {
    HOME("patient/home", "Trang chủ", "Trang chủ", "Tab Trang chủ bệnh nhân", Icons.Default.Home),
    LAB_RESULTS("patient/labs", "Kết quả CLS", "Kết quả", "Tab Kết quả cận lâm sàng", Icons.Default.Science),
    BOOKING("patient/booking", "Đặt khám", "Đặt khám", "Tab Đặt lịch khám", Icons.Default.CalendarToday),
    APPOINTMENTS("patient/appointments", "Lịch khám", "Lịch khám", "Tab lịch khám đã đặt", Icons.Default.DateRange),
    PROFILE("patient/profile", "Cá nhân", "Cá nhân", "Tab Hồ sơ cá nhân bệnh nhân", Icons.Default.Person)
}

enum class DoctorDestination(
    override val route: String,
    override val label: String,
    override val shortLabel: String,
    override val accessibilityLabel: String,
    override val icon: ImageVector
) : MedCareDestination {
    RECORDS("doctor/records", "Hồ sơ BN", "Hồ sơ", "Tab Hồ sơ bệnh nhân", Icons.Default.FolderShared),
    EMR("doctor/emr", "Hồ sơ bệnh án", "Bệnh án", "Màn hình hồ sơ bệnh án", Icons.Default.FolderShared),
    EXAM("doctor/exam", "Khám bệnh", "Khám", "Tab Khám bệnh", Icons.Default.LocalHospital),
    PRESCRIPTIONS("doctor/prescriptions", "Kê đơn", "Kê đơn", "Tab Kê đơn và chỉ định", Icons.AutoMirrored.Filled.ReceiptLong),
    REPORTS("doctor/reports", "Báo cáo", "Báo cáo", "Tab Báo cáo và lịch trực", Icons.Default.BarChart),
    PROFILE("doctor/profile", "Cá nhân", "Cá nhân", "Tab Hồ sơ bác sĩ", Icons.Default.Person)
}

enum class AdminDestination(
    override val route: String,
    override val label: String,
    override val shortLabel: String,
    override val accessibilityLabel: String,
    override val icon: ImageVector
) : MedCareDestination {
    ACCOUNTS("admin/accounts", "Tài khoản", "Tài khoản", "Tab Quản trị tài khoản", Icons.Default.ManageAccounts),
    REVENUE("admin/revenue", "Doanh thu", "Doanh thu", "Tab Báo cáo doanh thu", Icons.Default.BarChart),
    REVIEWS("admin/reviews", "Đánh giá", "Đánh giá", "Tab Duyệt đánh giá", Icons.Default.RateReview),
    AUDIT_LOG("admin/audit", "Audit Log", "Nhật ký", "Tab Nhật ký kiểm toán", Icons.Default.HistoryEdu),
    SECURITY("admin/security", "Bảo mật", "Bảo mật", "Tab Trung tâm bảo mật", Icons.Default.Security),
    PROFILE("admin/profile", "Cá nhân", "Cá nhân", "Tab Hồ sơ quản trị viên", Icons.Default.Person)
}

/**
 * Tracking registry for role-specific screens and data connections across KAN-23, KAN-24, and KAN-25.
 */
data class MedCareModuleSpec(
    val ticket: String,
    val role: UserRole,
    val title: String,
    val status: String
)

object MedCareModuleRegistry {
    val trackedModules = listOf(
        MedCareModuleSpec("KAN-23", UserRole.PATIENT, "Kết nối SQLite hồ sơ, lịch hẹn, đơn thuốc, CLS", "Đã kết nối"),
        MedCareModuleSpec("KAN-23", UserRole.DOCTOR, "Kết nối danh sách BN, dị ứng, đợt khám, kê đơn", "Đã kết nối"),
        MedCareModuleSpec("KAN-23", UserRole.ADMIN, "Kết nối danh sách tài khoản, khóa/mở & Audit Log", "Đã kết nối"),
        MedCareModuleSpec("KAN-24", UserRole.PATIENT, "Chi tiết đơn thuốc điện tử & tư vấn từ xa", "Theo dõi / Sẵn sàng mở rộng"),
        MedCareModuleSpec("KAN-25", UserRole.DOCTOR, "Hàng đợi khám & đồng bộ kết quả CLS theo thời gian thực", "Theo dõi / Sẵn sàng mở rộng"),
        MedCareModuleSpec("KAN-25", UserRole.ADMIN, "Ma trận phân quyền RBAC chi tiết & xuất báo cáo PDF", "Theo dõi / Sẵn sàng mở rộng")
    )
}

@Composable
fun <T : MedCareDestination> MedCareRoleScaffold(
    destinations: List<T>,
    selectedDestination: T,
    onSelectDestination: (T) -> Unit,
    isOnline: Boolean,
    onRetryConnection: () -> Unit,
    modifier: Modifier = Modifier,
    floatingOverlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable () -> Unit
) {
    val windowSizeClass = LocalMedCareWindowSizeClass.current
    val useRail = windowSizeClass == MedCareWindowSizeClass.MEDIUM ||
        windowSizeClass == MedCareWindowSizeClass.EXPANDED
    val isCompactSmall = windowSizeClass == MedCareWindowSizeClass.COMPACT_SMALL

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (!useRail) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp
                ) {
                    destinations.forEach { destination ->
                        val selected = destination == selectedDestination
                        val displayLabel = if (isCompactSmall || destinations.size >= 5) {
                            destination.shortLabel
                        } else {
                            destination.label
                        }
                        NavigationBarItem(
                            selected = selected,
                            onClick = { onSelectDestination(destination) },
                            icon = {
                                Icon(
                                    imageVector = destination.icon,
                                    contentDescription = destination.accessibilityLabel
                                )
                            },
                            label = {
                                AutoResizedText(
                                    text = displayLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            modifier = Modifier.semantics {
                                contentDescription = destination.accessibilityLabel
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .statusBarsPadding()
        ) {
            if (useRail) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    destinations.forEach { destination ->
                        NavigationRailItem(
                            selected = destination == selectedDestination,
                            onClick = { onSelectDestination(destination) },
                            icon = {
                                Icon(
                                    imageVector = destination.icon,
                                    contentDescription = destination.accessibilityLabel
                                )
                            },
                            label = {
                                Text(
                                    text = destination.shortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    MedCareOfflineBanner(
                        visible = !isOnline,
                        onRetry = onRetryConnection
                    )
                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        content()
                    }
                }
                floatingOverlay()
            }
        }
    }
}

fun UserRole.displayBadge(): String = when (this) {
    UserRole.PATIENT -> "BỆNH NHÂN"
    UserRole.DOCTOR -> "BÁC SĨ"
    UserRole.ADMIN -> "QUẢN TRỊ"
}

fun UserRole.brandIcon(): ImageVector = when (this) {
    UserRole.PATIENT -> Icons.Default.LocalHospital
    UserRole.DOCTOR -> Icons.Default.LocalHospital
    UserRole.ADMIN -> Icons.Default.AdminPanelSettings
}
