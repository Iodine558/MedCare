package com.example.medcare.ui.doctor

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.medcare.data.BookingSlot
import com.example.medcare.data.MedCareRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeParseException

internal data class AvailabilityInput(
    val startsAt: LocalDateTime,
    val endsAt: LocalDateTime,
    val capacity: Int
)

private fun parseAvailabilityDate(value: String): LocalDate? = try {
    LocalDate.parse(value.trim())
} catch (_: DateTimeParseException) {
    null
}

internal fun parseAvailabilityInput(
    date: String,
    start: String,
    end: String,
    capacity: String
): AvailabilityInput? {
    val parsedCapacity = capacity.trim().toIntOrNull()?.takeIf { it in 1..100 } ?: return null
    val parsedDate = parseAvailabilityDate(date) ?: return null
    return try {
        val startsAt = parsedDate.atTime(LocalTime.parse(start.trim()))
        val endsAt = parsedDate.atTime(LocalTime.parse(end.trim()))
        if (endsAt <= startsAt || startsAt.second != 0 || endsAt.second != 0 ||
            startsAt.nano != 0 || endsAt.nano != 0
        ) null else AvailabilityInput(startsAt, endsAt, parsedCapacity)
    } catch (_: DateTimeParseException) {
        null
    }
}

@Composable
fun DoctorAvailabilityDialog(
    accountId: Long,
    repository: MedCareRepository?,
    onDismiss: () -> Unit
) {
    var date by remember(accountId) { mutableStateOf(LocalDate.now().plusDays(1).toString()) }
    var start by remember(accountId) { mutableStateOf("08:00") }
    var end by remember(accountId) { mutableStateOf("08:30") }
    var capacity by remember(accountId) { mutableStateOf("1") }
    var slots by remember(accountId) { mutableStateOf<List<BookingSlot>>(emptyList()) }
    var loading by remember(accountId) { mutableStateOf(false) }
    var saving by remember(accountId) { mutableStateOf(false) }
    var error by remember(accountId) { mutableStateOf<String?>(null) }
    var message by remember(accountId) { mutableStateOf<String?>(null) }
    var reload by remember(accountId) { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val remote = repository?.isRemoteApiEnabled == true

    LaunchedEffect(accountId, repository, date, reload) {
        slots = emptyList()
        val api = repository ?: return@LaunchedEffect
        if (!api.isRemoteApiEnabled) return@LaunchedEffect
        error = null
        val parsedDate = parseAvailabilityDate(date) ?: return@LaunchedEffect
        loading = true
        try {
            slots = withContext(Dispatchers.IO) {
                val doctor = checkNotNull(api.getDoctorByAccountId(accountId)) {
                    "Không tìm thấy hồ sơ bác sĩ."
                }
                api.getAvailableBookingSlots(doctor.id, parsedDate.toString())
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Log.w("DoctorAvailability", "Unable to load availability", exception)
            error = exception.message ?: "Không thể tải giờ khám."
        } finally {
            loading = false
        }
    }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Công bố giờ khám") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!remote) {
                    Text("Cần đăng nhập trực tuyến để công bố giờ khám.")
                } else {
                    Text("Nhập giờ theo thời gian của phòng khám.")
                    OutlinedTextField(
                        value = date, onValueChange = { date = it; message = null },
                        label = { Text("Ngày khám (năm-tháng-ngày)") },
                        singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = start, onValueChange = { start = it },
                        label = { Text("Giờ bắt đầu (HH:mm)") },
                        singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = end, onValueChange = { end = it },
                        label = { Text("Giờ kết thúc (HH:mm)") },
                        singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = capacity, onValueChange = { capacity = it },
                        label = { Text("Số bệnh nhân (1–100)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, enabled = !saving, modifier = Modifier.fillMaxWidth()
                    )
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    Text("Giờ khám đã công bố", style = MaterialTheme.typography.titleSmall)
                    if (loading) {
                        Text("Đang tải...")
                    } else if (parseAvailabilityDate(date) == null) {
                        Text("Nhập ngày hợp lệ để xem giờ khám.")
                    } else if (error == null && slots.isEmpty()) {
                        Text("Chưa có giờ khám cho ngày này.")
                    } else if (error == null) {
                        slots.forEach { Text("${it.timeRange} • ${it.statusText}") }
                    }
                }
            }
        },
        confirmButton = {
            if (repository != null && repository.isRemoteApiEnabled) {
                Button(
                    enabled = !saving,
                    onClick = {
                        val input = parseAvailabilityInput(date, start, end, capacity)
                        if (input == null) {
                            error = "Kiểm tra ngày, giờ và số bệnh nhân (1–100). Giờ kết thúc phải sau giờ bắt đầu."
                        } else {
                            scope.launch {
                                saving = true
                                error = null
                                message = null
                                try {
                                    withContext(Dispatchers.IO) {
                                        repository.createDoctorAvailability(
                                            input.startsAt.toString(), input.endsAt.toString(), input.capacity
                                        )
                                    }
                                    message = "Đã công bố giờ khám."
                                    reload++
                                } catch (exception: CancellationException) {
                                    throw exception
                                } catch (exception: Exception) {
                                    Log.w("DoctorAvailability", "Unable to publish availability", exception)
                                    error = exception.message ?: "Không thể công bố giờ khám."
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    }
                ) { Text("Công bố") }
            }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Đóng") } }
    )
}
