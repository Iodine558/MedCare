package com.example.medcare.ui.doctor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    notificationCount: Int = 0,
    onProfileClick: () -> Unit = {},
    onNotificationClick: (() -> Unit)? = null,
    onLogout: () -> Unit = {}
) {
    var uiState by remember(accountId) { mutableStateOf<UiState<Doctor>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var showLogoutDialog by remember(accountId) { mutableStateOf(false) }
    var showQrDialog by remember(accountId) { mutableStateOf(false) }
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
            notificationCount = notificationCount,
            notificationContentDescription = "Thông báo",
            onNotificationClick = { onNotificationClick?.invoke() },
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
                                infoDialog = "Thông tin hành nghề Bác sĩ" to "Họ tên: ${doctor.fullName}\nChuyên khoa: ${doctor.specialty ?: "Đa khoa"}\nMã CCHN: ${doctor.licenseCode}\nBệnh viện: Bệnh viện Đa khoa MedCare (Cơ sở 1)\nTrạng thái tài khoản: Đã xác thực (Hoạt động)"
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
                            onClick = { showQrDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                MedCareCard {
                    Column {
                        MedCareMenuRow(
                            icon = Icons.Default.Event,
                            title = "Lịch trực & Ca làm việc",
                            subtitle = "Quản lý ca trực tại bệnh viện",
                            onClick = {
                                infoDialog = "Lịch trực & Ca làm việc" to "• Ca Sáng: 07:30 - 11:30 (Phòng khám 204)\n• Ca Chiều: 13:00 - 17:00 (Phòng khám 204)\n• Trực cấp cứu: Thứ Sáu tuần 2 & 4 hàng tháng\n• Tổng số ca trực tháng này: 16 ca"
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.Default.WorkspacePremium,
                            title = "Bằng cấp & Chứng chỉ chuyên môn",
                            subtitle = "Bằng CKI, CCHN và chứng chỉ đào tạo",
                            onClick = {
                                infoDialog = "Bằng cấp & Chứng chỉ chuyên môn" to "1. Bằng Bác sĩ Chuyên khoa I (Nội khoa) - Đại học Y Dược TP.HCM\n2. Chứng chỉ Hành nghề Y số LIC-DEMO-001 do Sở Y tế cấp\n3. Chứng chỉ An toàn Tiêm chủng & Quản lý EMR Bệnh viện\n4. Chứng chỉ Đào tạo Y học gia đình & Khám bệnh từ xa"
                            }
                        )
                    }
                }

                MedCareSectionHeader(title = "Cài đặt & Quyền riêng tư")
                MedCareCard {
                    Column {
                        MedCareMenuRow(
                            icon = Icons.Default.Draw,
                            title = "Chữ ký số & Đơn thuốc điện tử",
                            subtitle = "Cấu hình ký số đơn thuốc chuẩn BYT",
                            onClick = {
                                infoDialog = "Chữ ký số & Đơn thuốc điện tử" to "Trạng thái Chữ ký số: Đã kích hoạt (Token ID: MED-SIG-2026)\nTự động đính kèm chữ ký số vào Đơn thuốc điện tử theo Thông tư 26/2025/TT-BYT."
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.Default.NotificationsActive,
                            title = "Thông báo ca trực & Báo động",
                            subtitle = "Nhận cảnh báo cấp cứu và bệnh nhân mới",
                            onClick = {
                                infoDialog = "Thông báo & Báo động" to "• Bật thông báo lịch hẹn bệnh nhân mới đặt: Đang bật\n• Bật báo động bệnh nhân cấp cứu: Đang bật\n• Âm báo ưu tiên: Chuông Y tế MedCare"
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.Default.Lock,
                            title = "Mật khẩu & Bảo mật",
                            subtitle = "Mật khẩu có Salt & Xác thực OTP hai lớp",
                            onClick = {
                                infoDialog = "Cài đặt Bảo mật" to "Chuẩn mã hóa: SHA-256 + Per-account Salt\nXác thực 2 lớp OTP: Bắt buộc cho Bác sĩ & Quản trị\nLần đổi mật khẩu gần nhất: 10/12/2026."
                            }
                        )
                    }
                }

                MedCareSectionHeader(title = "Hỗ trợ kỹ thuật")
                MedCareCard {
                    Column {
                        MedCareMenuRow(
                            icon = Icons.AutoMirrored.Filled.Help,
                            title = "Hướng dẫn quy trình khám bệnh",
                            subtitle = "Tài liệu quy trình 1 bước EMR",
                            onClick = {
                                infoDialog = "Quy trình Khám bệnh EMR" to "1. Chọn Bệnh nhân từ Hàng đợi ➔ Gọi vào khám (ĐANG_KHAM)\n2. Kiểm tra Tiền sử & Cảnh báo Dị ứng đỏ\n3. Cập nhật Sinh hiệu & Chẩn đoán đợt khám\n4. Kê đơn thuốc từ Danh mục ➔ Hoàn thành khám (HOAN_THANH)"
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.Default.SupportAgent,
                            title = "Hỗ trợ CNTT Bệnh viện (IT Support)",
                            subtitle = "Tổng đài kỹ thuật: 1900 8866",
                            onClick = {
                                infoDialog = "Hỗ trợ Kỹ thuật CNTT" to "Tổng đài hỗ trợ sự cố EMR / Phần mềm 24/7: 1900 8866\nEmail Kỹ thuật: it-support@medcare.vn\nPhòng Máy chủ: Tầng 4, Tòa nhà Điều hành MedCare"
                            }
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

                // Realistic QR Code Dialog
                if (showQrDialog) {
                    AlertDialog(
                        onDismissRequest = { showQrDialog = false },
                        title = {
                            Text(
                                "Mã QR Bác sĩ Hành nghề",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center
                            )
                        },
                        text = {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    color = Color.White,
                                    shape = RoundedCornerShape(16.dp),
                                    shadowElevation = 2.dp,
                                    modifier = Modifier.padding(8.dp)
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier.padding(16.dp)
                                    ) {
                                        // Compose Canvas Realistic QR Matrix Code Drawing
                                        Canvas(modifier = Modifier.size(180.dp)) {
                                            val sizePx = size.width
                                            val gridSize = 21 // 21x21 QR Version 1 grid
                                            val cellSize = sizePx / gridSize

                                            // White background
                                            drawRect(color = Color.White, size = size)

                                            // Helper to draw QR finder pattern (top-left, top-right, bottom-left)
                                            fun drawFinderPattern(startX: Int, startY: Int) {
                                                // Outer 7x7 black square
                                                drawRect(
                                                    color = Color.Black,
                                                    topLeft = Offset(startX * cellSize, startY * cellSize),
                                                    size = Size(7 * cellSize, 7 * cellSize)
                                                )
                                                // Inner 5x5 white square
                                                drawRect(
                                                    color = Color.White,
                                                    topLeft = Offset((startX + 1) * cellSize, (startY + 1) * cellSize),
                                                    size = Size(5 * cellSize, 5 * cellSize)
                                                )
                                                // Center 3x3 black square
                                                drawRect(
                                                    color = Color.Black,
                                                    topLeft = Offset((startX + 2) * cellSize, (startY + 2) * cellSize),
                                                    size = Size(3 * cellSize, 3 * cellSize)
                                                )
                                            }

                                            drawFinderPattern(0, 0)
                                            drawFinderPattern(14, 0)
                                            drawFinderPattern(0, 14)

                                            // Draw pseudo-random realistic QR matrix pixels
                                            val hash = (doctor.licenseCode + doctor.fullName).hashCode()
                                            for (r in 0 until gridSize) {
                                                for (c in 0 until gridSize) {
                                                    // Skip finder pattern zones
                                                    if ((r < 8 && c < 8) || (r < 8 && c >= 13) || (r >= 13 && c < 8)) continue

                                                    val isBlack = ((r * 31 + c * 17 + hash) % 3) == 0
                                                    if (isBlack) {
                                                        drawRect(
                                                            color = Color.Black,
                                                            topLeft = Offset(c * cellSize, r * cellSize),
                                                            size = Size(cellSize, cellSize)
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(doctor.fullName, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF131B2E))
                                        Text("CCHN: ${doctor.licenseCode}", fontSize = 12.sp, color = Color(0xFF006194), fontWeight = FontWeight.SemiBold)
                                        Text("Khoa: ${doctor.specialty ?: "Nội tổng quát"}", fontSize = 12.sp, color = Color(0xFF3F4850))
                                    }
                                }
                                Text("Mã QR xác thực thông tin bác sĩ trên hệ thống y tế MedCare EMR.", fontSize = 11.sp, color = Color(0xFF707881), textAlign = TextAlign.Center)
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = { showQrDialog = false },
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006194))
                            ) {
                                Text("Đóng")
                            }
                        }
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
            title = { Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = { Text(body, fontSize = 13.sp, color = Color(0xFF3F4850)) },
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
