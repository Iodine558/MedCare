package com.example.medcare.ui.doctor


import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.medcare.data.*
import com.example.medcare.ui.components.*
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

private data class DoctorProfileData(
    val doctor: Doctor, val today: Int, val upcoming: Int, val rating: RatingSummary?, val reviews: List<DoctorReview>
)

@Composable
fun DoctorProfileScreen(
    accountId: Long = -1L,
    repository: MedCareRepository? = null,
    hasUnreadNotifications: Boolean = false,
    onProfileClick: () -> Unit = {},
    onNotificationClick: () -> Unit = {},
    onLogout: () -> Unit = {}
) {
    var uiState by remember(accountId) { mutableStateOf<UiState<DoctorProfileData>>(UiState.Loading) }
    var reloadKey by remember(accountId) { mutableIntStateOf(0) }
    var infoDialog by remember(accountId) { mutableStateOf<Pair<String, String>?>(null) }
    var showQrDialog by remember(accountId) { mutableStateOf(false) }
    var showLogoutDialog by remember(accountId) { mutableStateOf(false) }
    val context = LocalContext.current
    val reviewRepository = remember(repository) { repository?.let { ReviewRepository(context, it) } }
    var showAllReviews by remember(accountId) { mutableStateOf(false) }

    LaunchedEffect(accountId, reloadKey) {
        if (repository == null || accountId <= 0L) {
            uiState = UiState.Empty(title = "Chưa đăng nhập", message = "Đăng nhập tài khoản bác sĩ để xem hồ sơ.")
            return@LaunchedEffect
        }
        uiState = withContext(Dispatchers.IO) {
            runCatching {
                val doctor = repository.getDoctorByAccountId(accountId)
                if (doctor == null) {
                    UiState.Empty(
                        title = "Chưa có hồ sơ bác sĩ",
                        message = "Không tìm thấy thông tin hành nghề gắn với tài khoản này."
                    )
                } else {
                    val today = LocalDate.now().toString()
                    val active = repository.getAppointmentsForDoctor(accountId).map { it.appointment }
                        .filter { it.status in AppointmentStatus.active }
                    UiState.Success(
                        DoctorProfileData(
                            doctor,
                            today = active.count { it.time.startsWith(today) },
                            upcoming = active.count { it.time.take(10) > today },
                            rating = reviewRepository?.ratings()?.get(doctor.id),
                            reviews = reviewRepository?.getApproved(doctor.id).orEmpty()
                        )
                    )
                }
            }.getOrElse { UiState.Error(title = "Không thể tải hồ sơ bác sĩ", message = "Vui lòng thử lại sau.") }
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
            roleSubtitle = "BÁC SĨ",
            hasAlertNotifications = hasUnreadNotifications,
            showNotificationDot = false,
            onNotificationClick = onNotificationClick,
            onProfileClick = onProfileClick
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Text(
                "Hồ sơ bác sĩ",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() }
            )
            MedCareStateContent(
                state = uiState,
                loadingMessage = "Đang tải hồ sơ bác sĩ...",
                onRetry = { reloadKey++ }
            ) { data ->
                val doctor = data.doctor
                val room = ClinicSchedule.roomFor(doctor.id)
                MedCareCard(containerColor = MaterialTheme.colorScheme.primary) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(color = MaterialTheme.colorScheme.onPrimary, shape = CircleShape, modifier = Modifier.size(56.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Column {
                                Text(doctor.fullName, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "${doctor.specialty ?: "Đa khoa"}, $room",
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    "Mã CCHN ${doctor.licenseCode}",
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        MedCareTonalButton(
                            text = "Mã QR thông tin bác sĩ",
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
                            title = "Giờ khám và lịch hẹn",
                            subtitle = "Hôm nay còn ${data.today} lượt, sắp tới ${data.upcoming} lịch",
                            onClick = {
                                infoDialog = "Giờ khám và lịch hẹn" to
                                    "Nơi khám: $room\nSáng: 08:00 - 11:00\nChiều: 13:30 - 16:30\nTối: 17:30 - 21:30\nChủ nhật chỉ khám buổi sáng.\n\nMỗi khung 30 phút nhận tối đa ${ClinicSchedule.SLOT_CAPACITY} bệnh nhân. Hôm nay còn ${data.today} lượt đang mở, ${data.upcoming} lịch trong những ngày tới."
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.Default.NotificationsActive,
                            title = "Cài đặt thông báo",
                            subtitle = "Mở quyền thông báo của MedCare trên máy",
                            onClick = {
                                context.openNotificationSettings()                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.Default.Lock,
                            title = "Bảo mật tài khoản",
                            subtitle = "Mật khẩu, OTP và phiên đăng nhập",
                            onClick = {
                                infoDialog = "Bảo mật tài khoản" to
                                    "Tài khoản bác sĩ cần mã OTP mỗi lần đăng nhập và tự đăng xuất khi hết phiên.\n\nMọi lần tạo, sửa, xóa hồ sơ, đơn thuốc và lịch hẹn đều được ghi vào nhật ký. Muốn đổi mật khẩu, liên hệ quản trị viên."
                            }
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        MedCareMenuRow(
                            icon = Icons.AutoMirrored.Filled.Help,
                            title = "Quy trình khám trên MedCare",
                            subtitle = "Từ check-in tới hẹn tái khám",
                            onClick = {
                                infoDialog = "Quy trình khám trên MedCare" to
                                    "1. Bệnh nhân check-in bằng QR và nhận số.\n2. Bấm Gọi bệnh nhân tiếp theo trong tab Khám.\n3. Kiểm tra dị ứng, đo sinh hiệu, mở phiếu khám.\n4. Chỉ định cận lâm sàng và trả kết quả nếu cần.\n5. Kê đơn. Ứng dụng cảnh báo dị ứng và trùng nhóm thuốc.\n6. Hoàn tất khám. Bệnh nhân nhận chẩn đoán và dặn dò.\n7. Hẹn tái khám nếu cần."
                            }
                        )
                    }
                }

                MedCareSectionHeader(title = "Phản hồi của bệnh nhân")
                Text(data.rating.label(), style = MaterialTheme.typography.titleMedium)
                (if (showAllReviews) data.reviews else data.reviews.take(3)).forEach {
                    ReviewCard(it, it.patientName, reviewRepository?.media, showStatus = false)
                }
                if (data.reviews.size > 3 && !showAllReviews) {
                    MedCareTonalButton("Xem cả ${data.reviews.size} phản hồi", { showAllReviews = true }, Modifier.fillMaxWidth())
                }

                MedCareDangerButton("Đăng xuất", { showLogoutDialog = true }, Modifier.fillMaxWidth())

                if (showQrDialog) {
                    AlertDialog(
                        onDismissRequest = { showQrDialog = false },
                        title = { Text("Mã QR bác sĩ") },
                        text = {
                            val payload = "MedCare\n${doctor.fullName}\n${doctor.specialty ?: "Đa khoa"}\nCCHN: ${doctor.licenseCode}\n$room"
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val bitmap = remember(payload) { createQrBitmap(payload, 512) }
                                bitmap?.let {
                                    Image(it.asImageBitmap(), contentDescription = "Mã QR của ${doctor.fullName}", modifier = Modifier.size(220.dp))
                                }
                                Text(
                                    "Quét bằng máy ảnh để xem họ tên, chuyên khoa, mã CCHN và phòng khám.",
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center
                                )
                            }
                        },
                        confirmButton = { TextButton(onClick = { showQrDialog = false }) { Text("Đóng") } }
                    )
                }
            }
        }
    }

    infoDialog?.let { (title, content) ->
        AlertDialog(
            onDismissRequest = { infoDialog = null },
            title = { Text(title) },
            text = { Text(content, modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { infoDialog = null }) { Text("Đóng") } }
        )
    }
    MedCareLogoutDialog(
        visible = showLogoutDialog,
        roleDescription = "tài khoản bác sĩ",
        onDismiss = { showLogoutDialog = false },
        onConfirmLogout = {
            showLogoutDialog = false
            onLogout()
        }
    )
}

@Preview(showBackground = true)
@Composable
fun DoctorProfileScreenPreview() {
    MedCareTheme { DoctorProfileScreen() }
}
