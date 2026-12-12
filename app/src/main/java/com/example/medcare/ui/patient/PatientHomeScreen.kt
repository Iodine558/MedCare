package com.example.medcare.ui.patient

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.medcare.data.BookingActionResult
import com.example.medcare.data.BookingCheckInRepository
import com.example.medcare.data.PatientBookingItem
import kotlinx.coroutines.launch

@Composable
fun PatientHomeScreen(
    patientName: String,
    medicalRecordCode: String,
    patientId: Long = 1L,
    requestingAccountId: Long? = null,
    onProfileClick: () -> Unit = {},
    onNavigateToBooking: () -> Unit = {}
) {
    val context = LocalContext.current
    val repo = remember(context) { BookingCheckInRepository(context) }
    val scope = rememberCoroutineScope()

    var bookings by remember { mutableStateOf<List<PatientBookingItem>>(emptyList()) }
    var refreshTick by remember { mutableStateOf(0) }
    var showQrDialogFor by remember { mutableStateOf<PatientBookingItem?>(null) }
    var showSimulatedMapDialog by remember { mutableStateOf<PatientBookingItem?>(null) }
    var actionFeedback by remember { mutableStateOf<String?>(null) }
    var isProcessingCheckIn by remember { mutableStateOf(false) }

    var med1Checked by remember { mutableStateOf(false) }
    var med2Checked by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    LaunchedEffect(patientId, refreshTick) {
        bookings = repo.getPatientBookings(patientId, requestingAccountId)
    }

    val activeBooking = bookings.firstOrNull()

    // Dialog mã QR Check-in KAN-17
    if (showQrDialogFor != null) {
        val item = showQrDialogFor!!
        AlertDialog(
            onDismissRequest = { showQrDialogFor = null },
            icon = { Icon(Icons.Default.QrCode2, contentDescription = null, tint = Color(0xFF006194), modifier = Modifier.size(36.dp)) },
            title = { Text("Mã QR Check-in (KAN-17)", fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        color = Color(0xFFF2F3FF),
                        border = BorderStroke(1.dp, Color(0xFF006194)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Default.QrCode, contentDescription = "QR Check-in", tint = Color(0xFF131B2E), modifier = Modifier.size(96.dp))
                            Text(item.qrPayload, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF006194))
                        }
                    }
                    Text("Mã hẹn: ${item.appointmentCode} • ${item.timeRange}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    if (item.queueNumber != null) {
                        Text(
                            "Đã check-in! Số thứ tự: #${item.queueNumber} (Còn ${item.aheadCount} người phía trước tại ${item.roomName})",
                            fontSize = 12.sp,
                            color = Color(0xFF006A61),
                            fontWeight = FontWeight.Bold
                        )
                    } else {
                        Text(
                            "Quét mã tại kiosk hoặc bấm nút bên dưới để mô phỏng quét QR lấy số thứ tự hàng đợi.",
                            fontSize = 12.sp,
                            color = Color(0xFF3F4850)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isProcessingCheckIn,
                    onClick = {
                        isProcessingCheckIn = true
                        scope.launch {
                            val res = repo.checkInWithQr(item.appointmentId, patientId, requestingAccountId)
                            isProcessingCheckIn = false
                            when (res) {
                                is BookingActionResult.Success -> {
                                    actionFeedback = res.message
                                    showQrDialogFor = res.data
                                    refreshTick++
                                }
                                is BookingActionResult.Error -> {
                                    actionFeedback = res.message
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006194))
                ) {
                    Text(if (item.queueNumber != null) "Cập nhật hàng đợi" else "Xác nhận Check-in QR")
                }
            },
            dismissButton = {
                TextButton(onClick = { showQrDialogFor = null }) {
                    Text("Đóng")
                }
            }
        )
    }

    // Dialog Bản đồ chỉ đường (ghi rõ mô phỏng)
    if (showSimulatedMapDialog != null) {
        val item = showSimulatedMapDialog!!
        AlertDialog(
            onDismissRequest = { showSimulatedMapDialog = null },
            icon = { Icon(Icons.Default.Map, contentDescription = null, tint = Color(0xFF006194)) },
            title = { Text("Chỉ đường nội viện (Mô phỏng)", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        color = Color(0xFFFFF2D6),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Bản đồ định vị trong nhà hiện là giao diện mô phỏng do chưa tích hợp hệ thống dẫn đường thực tế của bệnh viện.",
                            fontSize = 12.sp,
                            color = Color(0xFF5D3A00),
                            modifier = Modifier.padding(8.dp)
                        )
                    }
                    Text("Điểm đến: ${item.roomName} • ${item.specialty}", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    Text("Lộ trình gợi ý: Sảnh chính Tầng 1 → Thang máy khu B → Tầng 2 → ${item.roomName}.", fontSize = 12.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = { showSimulatedMapDialog = null }) {
                    Text("Đã hiểu")
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFFAF8FF))
            .verticalScroll(scrollState)
            .padding(bottom = 24.dp)
    ) {
        // Top App Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF006194)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.LocalHospital, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text("MedCare", fontWeight = FontWeight.SemiBold, fontSize = 18.sp, color = Color(0xFF006194))
                    Text("BỆNH NHÂN", fontWeight = FontWeight.Bold, fontSize = 11.sp, color = Color(0xFF3F4850))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { refreshTick++ }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Làm mới lịch hẹn", tint = Color(0xFF3F4850))
                }
                Surface(
                    onClick = onProfileClick,
                    shape = CircleShape,
                    color = Color(0xFF006194),
                    contentColor = Color.White,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Person,
                            contentDescription = "Hồ sơ cá nhân",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (actionFeedback != null) {
                Surface(
                    color = Color(0xFFE0F8F4),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(actionFeedback!!, fontSize = 12.sp, color = Color(0xFF006A61), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        IconButton(onClick = { actionFeedback = null }, modifier = Modifier.size(20.dp)) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = Color(0xFF006A61), modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            // Patient Welcome Card
            Card(
                onClick = onProfileClick,
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(56.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFE2E2EC)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(32.dp), tint = Color(0xFF006194))
                            }
                            Box(
                                modifier = Modifier
                                    .size(14.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF006A61))
                                    .align(Alignment.BottomEnd)
                            )
                        }
                        Column {
                            Text("Xin chào,", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3F4850))
                            Text(patientName, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF131B2E))
                            Text("Mã BN: $medicalRecordCode", fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Color(0xFF006194))
                        }
                    }
                    Button(
                        onClick = { activeBooking?.let { showQrDialogFor = it } },
                        enabled = activeBooking != null,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEAEDFF)),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.QrCode, contentDescription = null, tint = Color(0xFF006194), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("QR Check-in", color = Color(0xFF006194), fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    }
                }
            }

            // Upcoming Appointment & KAN-17 Queue Banner
            if (activeBooking != null) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF006194)),
                    modifier = Modifier.fillMaxWidth()
                ) {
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(Color.White.copy(alpha = 0.15f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF89F5E7))
                                )
                                Text("${activeBooking.dateLabel} • ${activeBooking.timeRange}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                            Text("${activeBooking.roomName} • ${activeBooking.appointmentCode}", color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(activeBooking.specialty, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Text("${activeBooking.doctorName} • ${activeBooking.reason}", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                        }

                        // Trạng thái hàng đợi KAN-17
                        Surface(
                            color = Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = if (activeBooking.queueNumber != null)
                                            "Hàng đợi KAN-17: STT #${activeBooking.queueNumber}"
                                        else
                                            "Trạng thái: Chưa check-in tại quầy/QR",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    )
                                    Text(
                                        text = if (activeBooking.queueNumber != null)
                                            "Còn ${activeBooking.aheadCount} người phía trước"
                                        else
                                            "Bấm QR Check-in khi đến bệnh viện để nhận STT",
                                        color = Color.White.copy(alpha = 0.85f),
                                        fontSize = 11.sp
                                    )
                                }
                                Surface(
                                    color = if (activeBooking.queueNumber != null) Color(0xFF86F2E4) else Color(0xFFFFF2D6),
                                    shape = RoundedCornerShape(99.dp)
                                ) {
                                    Text(
                                        text = when (activeBooking.status) {
                                            "DA_CHECK_IN" -> "Đã Check-in"
                                            "DANG_KHAM" -> "Đang khám"
                                            else -> "Đã xác nhận"
                                        },
                                        color = Color(0xFF131B2E),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { showQrDialogFor = activeBooking },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, tint = Color(0xFF006194), modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    if (activeBooking.queueNumber != null) "Xem mã QR" else "Check-in QR",
                                    color = Color(0xFF006194),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                            }
                            Button(
                                onClick = { showSimulatedMapDialog = activeBooking },
                                colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.2f)),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Icons.Default.Directions, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Bản đồ (Mô phỏng)", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            }
                        }

                        // Nút Xác nhận / Hủy lịch
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        val res = repo.updateAppointmentStatus(
                                            appointmentId = activeBooking.appointmentId,
                                            patientId = patientId,
                                            newStatus = "DA_HUY",
                                            requestingAccountId = requestingAccountId
                                        )
                                        if (res is BookingActionResult.Success) {
                                            actionFeedback = res.message
                                            refreshTick++
                                        }
                                    }
                                }
                            ) {
                                Text("Hủy lịch hẹn này", color = Color(0xFFFFDAD6), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            } else {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFE2E7FF)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Bạn chưa có lịch khám sắp tới", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color(0xFF131B2E))
                            Text("Đặt lịch 5 bước để chọn bác sĩ và nhận mã QR check-in.", fontSize = 12.sp, color = Color(0xFF3F4850))
                        }
                        Button(
                            onClick = onNavigateToBooking,
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF006194)),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Đặt lịch ngay", fontSize = 12.sp)
                        }
                    }
                }
            }

            // Quick Utilities
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tiện ích nhanh", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF131B2E))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    QuickUtilityItem(icon = Icons.Default.Event, label = "Đặt lịch khám", color = Color(0xFF006194), bg = Color(0xFFEAEDFF))
                    QuickUtilityItem(icon = Icons.Default.Assignment, label = "Kết quả xét nghiệm", color = Color(0xFF006A61), bg = Color(0xFFE0F8F4))
                    QuickUtilityItem(icon = Icons.Default.Medication, label = "Đơn thuốc điện tử", color = Color(0xFF006194), bg = Color(0xFFEAEDFF))
                    QuickUtilityItem(icon = Icons.Default.VideoCall, label = "Tư vấn từ xa", color = Color(0xFF825100), bg = Color(0xFFFFF2D6))
                }
            }

            // Today's Medication Schedule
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
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.Medication, contentDescription = null, tint = Color(0xFF006194))
                            Text("Uống thuốc hôm nay", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = Color(0xFF131B2E))
                        }
                        Surface(
                            color = Color(0xFFE0F8F4),
                            shape = RoundedCornerShape(99.dp)
                        ) {
                            Text(
                                "2 cử còn lại",
                                color = Color(0xFF006A61),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Text("Kê bởi BS. CKI Nguyễn Văn Quang", fontSize = 12.sp, color = Color(0xFF3F4850))
                    Surface(
                        color = Color(0xFFF2F3FF),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(color = Color.White, shape = RoundedCornerShape(8.dp)) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text("13:00", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFF006194))
                                        Text("Trưa", fontSize = 10.sp, color = Color(0xFF3F4850))
                                    }
                                }
                                Column {
                                    Text("Azithromycin 500mg", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color(0xFF131B2E))
                                    Text("1 viên • Uống sau khi ăn 30 phút", fontSize = 12.sp, color = Color(0xFF3F4850))
                                }
                            }
                            Checkbox(checked = med1Checked, onCheckedChange = { med1Checked = it })
                        }
                    }
                    Surface(
                        color = Color(0xFFF2F3FF),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Surface(color = Color.White, shape = RoundedCornerShape(8.dp)) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text("18:00", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFF006194))
                                        Text("Tối", fontSize = 10.sp, color = Color(0xFF3F4850))
                                    }
                                }
                                Column {
                                    Text("Acetylcysteine 200mg", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = Color(0xFF131B2E))
                                    Text("1 gói • Hoà tan trong 100ml nước ấm", fontSize = 12.sp, color = Color(0xFF3F4850))
                                }
                            }
                            Checkbox(checked = med2Checked, onCheckedChange = { med2Checked = it })
                        }
                    }
                }
            }

            // Vital Signs Grid
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Chỉ số sinh hiệu", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF131B2E))
                    Text("Cập nhật sáng nay", fontSize = 12.sp, color = Color(0xFF3F4850))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    VitalCard(title = "Huyết áp", value = "135/85", unit = "mmHg", status = "Hơi cao nhẹ", statusColor = Color(0xFFBA1A1A), modifier = Modifier.weight(1f))
                    VitalCard(title = "Đường huyết đói", value = "5.4", unit = "mmol/L", status = "Bình thường", statusColor = Color(0xFF006A61), modifier = Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    VitalCard(title = "Nhịp tim", value = "78", unit = "bpm", status = "Ổn định", statusColor = Color(0xFF3F4850), modifier = Modifier.weight(1f))
                    VitalCard(title = "Cân nặng", value = "68.0", unit = "kg", status = "BMI 22.1", statusColor = Color(0xFF3F4850), modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun QuickUtilityItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, color: Color, bg: Color) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(80.dp)
    ) {
        Surface(
            color = bg,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.size(56.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, fontSize = 11.sp, color = Color(0xFF131B2E), maxLines = 2, fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun VitalCard(title: String, value: String, unit: String, status: String, statusColor: Color, modifier: Modifier = Modifier) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF2F3FF)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(title, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF3F4850))
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFF131B2E))
                Text(unit, fontSize = 11.sp, color = Color(0xFF3F4850), modifier = Modifier.padding(bottom = 3.dp))
            }
            Text(status, fontSize = 11.sp, color = statusColor, fontWeight = FontWeight.Medium)
        }
    }
}

@Preview(showBackground = true)
@Composable
fun PatientHomeScreenPreview() {
    PatientHomeScreen(
        patientName = "Nguyễn Minh An",
        medicalRecordCode = "MR-DEMO-001"
    )
}