package com.example.medcare.ui.admin

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.medcare.data.ApiException
import com.example.medcare.data.Charge
import com.example.medcare.data.ClinicLabels
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.MedCareRepository
import com.example.medcare.data.RevenueBucket
import com.example.medcare.data.RevenuePeriod
import com.example.medcare.data.RevenueReport
import com.example.medcare.data.RevenueRow
import com.example.medcare.ui.components.ActionNotice
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCareFormDialog
import com.example.medcare.ui.components.MedCareNotice
import com.example.medcare.ui.components.MedCareSectionHeader
import com.example.medcare.ui.components.MedCareStateContent
import com.example.medcare.ui.components.MedCareTonalButton
import com.example.medcare.ui.components.MedCareTopBar
import com.example.medcare.ui.state.UiState
import java.time.LocalDate
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.pow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Doanh thu tính theo ngày thu tiền; bảng và biểu đồ dùng cùng số liệu. */
@Composable
fun AdminRevenueScreen(
    accountId: Long, repository: MedCareRepository?, onNotificationClick: () -> Unit = {}, onProfileClick: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UiState<List<Charge>>>(UiState.Loading) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var period by remember { mutableStateOf(RevenuePeriod.MONTH) }
    var anchor by remember { mutableStateOf(LocalDate.now()) }
    var confirming by remember { mutableStateOf<Charge?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var dialogError by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<ActionNotice?>(null) }

    LaunchedEffect(accountId, reloadKey) {
        state = withContext(Dispatchers.IO) {
            runCatching { UiState.Success(repository?.getChargesForAdmin(accountId).orEmpty()) }
                .getOrElse { UiState.Error("Không tải được doanh thu", "Kiểm tra kết nối rồi thử lại.") }
        }
    }

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)
    ) {
        MedCareTopBar(
            roleSubtitle = "DOANH THU", showNotificationDot = false, onNotificationClick = onNotificationClick, onProfileClick = onProfileClick
        )
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RevenuePeriod.entries.forEach { MedCareFilterChip(it.label, period == it, { period = it }) }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { anchor = RevenueReport.shift(period, anchor, -1) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Kỳ trước")
                }
                Text(
                    RevenueReport.title(period, anchor), style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                )
                IconButton(
                    enabled = !RevenueReport.range(period, anchor).second.isAfter(LocalDate.now()),
                    onClick = { anchor = RevenueReport.shift(period, anchor, 1) }
                ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Kỳ sau") }
            }
            MedCareNotice(notice, onDismiss = { notice = null })
            MedCareStateContent(state, onRetry = { reloadKey++ }, loadingMessage = "Đang tải doanh thu...") { charges ->
                val rows = charges.filter { it.isPaid }.mapNotNull { charge ->
                    ClinicSchedule.parse(charge.paidAt?.take(10))?.date
                        ?.let { RevenueRow(it, charge.patientMinor.toLong(), charge.insuranceMinor.toLong()) }
                }
                val buckets = RevenueReport.buckets(period, anchor, rows)
                val unpaid = charges.filter { !it.isPaid }
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    RevenueTotals(buckets)
                    MedCareCard {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Bệnh nhân tự trả so với BHYT chi trả", style = MaterialTheme.typography.titleMedium)
                            RevenueLegend()
                            RevenueChart(buckets, "${period.label}${anchor}")
                        }
                    }
                    RevenueTable(buckets, period)
                    MedCareSectionHeader(title = "Khoản chưa thu (${unpaid.size})")
                    if (unpaid.isEmpty()) {
                        Text("Mọi khoản đã được thu.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    unpaid.forEach { charge ->
                        MedCareCard {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(charge.patientName ?: "Bệnh nhân", style = MaterialTheme.typography.titleMedium)
                                Text(charge.description, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Bệnh nhân trả ${ClinicLabels.money(charge.patientMinor)}, BHYT trả ${ClinicLabels.money(charge.insuranceMinor)}",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                MedCareTonalButton("Xác nhận đã thu", {
                                    dialogError = null
                                    confirming = charge
                                }, Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
        }
    }

    confirming?.let { charge ->
        MedCareFormDialog(
            title = "Xác nhận đã thu tiền?", subtitle = charge.patientName, confirmText = "Đã thu ${ClinicLabels.money(charge.patientMinor)}",
            isBusy = isBusy, error = dialogError, onDismiss = { confirming = null },
            onConfirm = {
                isBusy = true
                scope.launch {
                    val failure = withContext(Dispatchers.IO) {
                        try {
                            if (repository?.markChargePaid(accountId, charge.id) == true) null else "Khoản này vừa được xử lý. Hãy tải lại."
                        } catch (error: ApiException) {
                            error.message ?: "Không cập nhật được khoản thu."
                        }
                    }
                    isBusy = false
                    if (failure == null) {
                        confirming = null
                        notice = ActionNotice("Đã ghi nhận khoản thu ${charge.code}.")
                    } else dialogError = failure
                    reloadKey++
                }
            }
        ) {
            Text("${charge.description}, mã ${charge.code}.")
            Text("Khoản thu được ghi vào doanh thu hôm nay và không hoàn tác được trong ứng dụng.")
        }
    }
}

// Hai màu đã kiểm tra phân biệt được với người mù màu, giữ nguyên thứ tự ở mọi kỳ.
@Composable
private fun patientColor() = if (isSystemInDarkTheme()) Color(0xFF338CED) else Color(0xFF257DE0)

@Composable
private fun insuranceColor() = if (isSystemInDarkTheme()) Color(0xFFE76624) else Color(0xFFF47230)

private fun compactMoney(value: Long): String {
    fun short(number: Double) = String.format(Locale("vi", "VN"), "%.1f", number).removeSuffix(",0")
    return when {
        value >= 1_000_000_000 -> "${short(value / 1e9)} tỷ"
        value >= 1_000_000 -> "${short(value / 1e6)} tr"
        value >= 1_000 -> "${value / 1000}k"
        else -> "$value"
    }
}

@Composable
private fun RevenueTotals(buckets: List<RevenueBucket>) {
    val patient = buckets.sumOf { it.patientMinor }
    val insurance = buckets.sumOf { it.insuranceMinor }
    MedCareCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Tổng doanh thu", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(ClinicLabels.money(patient + insurance), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TotalPart("Bệnh nhân tự trả", patient, patient + insurance, patientColor(), Modifier.weight(1f))
                TotalPart("BHYT chi trả", insurance, patient + insurance, insuranceColor(), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TotalPart(label: String, value: Long, total: Long, color: Color, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        LegendKey(label, color)
        Text(ClinicLabels.money(value), style = MaterialTheme.typography.titleMedium)
        if (total > 0) Text("${value * 100 / total}% tổng thu", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LegendKey(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(10.dp).background(color, RoundedCornerShape(2.dp)))
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun RevenueLegend() {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        LegendKey("Bệnh nhân tự trả", patientColor())
        LegendKey("BHYT chi trả", insuranceColor())
    }
}

/** Mốc trên trục là số tròn gần nhất phía trên giá trị lớn nhất. */
private fun axisStep(max: Long): Long {
    val raw = max / 4.0
    val base = 10.0.pow(kotlin.math.floor(log10(raw)))
    return (listOf(1.0, 2.0, 2.5, 5.0, 10.0).first { it * base >= raw } * base).toLong().coerceAtLeast(1)
}

@Composable
private fun RevenueChart(buckets: List<RevenueBucket>, resetKey: String) {
    var selected by remember(resetKey) { mutableStateOf<Int?>(null) }
    val max = buckets.maxOfOrNull { maxOf(it.patientMinor, it.insuranceMinor) } ?: 0L
    if (max == 0L) {
        Text("Kỳ này chưa có khoản thu nào.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val step = axisStep(max)
    val ticks = ceil(max / step.toDouble()).toInt()
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val highlight = MaterialTheme.colorScheme.surfaceVariant
    val colors = patientColor() to insuranceColor()
    val summary = buckets.joinToString("; ") {
        "${it.label}: bệnh nhân ${ClinicLabels.money(it.patientMinor)}, BHYT ${ClinicLabels.money(it.insuranceMinor)}"
    }
    Text(
        selected?.let(buckets::getOrNull)?.let {
            "${it.label}: bệnh nhân ${ClinicLabels.money(it.patientMinor)}, BHYT ${ClinicLabels.money(it.insuranceMinor)}"
        } ?: "Chạm vào một cột để xem số tiền.",
        style = MaterialTheme.typography.bodySmall
    )
    Canvas(
        Modifier.fillMaxWidth().height(220.dp).semantics { contentDescription = "Biểu đồ doanh thu. $summary" }
            .pointerInput(resetKey, buckets.size) {
                detectTapGestures { tap ->
                    val left = 44.dp.toPx()
                    val index = ((tap.x - left) / ((size.width - left) / buckets.size)).toInt()
                    selected = index.takeIf { tap.x >= left && it in buckets.indices && it != selected }
                }
            }
    ) {
        val left = 44.dp.toPx()
        val bottom = size.height - 22.dp.toPx()
        val top = 8.dp.toPx()
        val slot = (size.width - left) / buckets.size
        selected?.let { drawRect(highlight, Offset(left + slot * it, top), Size(slot, bottom - top)) }
        fun yOf(value: Long) = bottom - (bottom - top) * value / (step * ticks).toFloat()
        (0..ticks).forEach { tick ->
            val y = yOf(step * tick)
            drawLine(gridColor, Offset(left, y), Offset(size.width, y), 1.dp.toPx())
            val text = measurer.measure(compactMoney(step * tick), labelStyle)
            drawText(text, topLeft = Offset(left - text.size.width - 6.dp.toPx(), y - text.size.height / 2f))
        }
        val gap = 2.dp.toPx()
        val barWidth = minOf(20.dp.toPx(), (slot * 0.7f - gap) / 2f)
        buckets.forEachIndexed { index, bucket ->
            val center = left + slot * (index + 0.5f)
            listOf(bucket.patientMinor to colors.first, bucket.insuranceMinor to colors.second).forEachIndexed { series, (value, color) ->
                if (value > 0) {
                    val x = if (series == 0) center - gap / 2 - barWidth else center + gap / 2
                    val y = yOf(value)
                    val radius = CornerRadius(minOf(4.dp.toPx(), bottom - y, barWidth / 2))
                    drawPath(Path().apply { addRoundRect(RoundRect(Rect(x, y, x + barWidth, bottom), topLeft = radius, topRight = radius)) }, color)
                }
            }
            val text = measurer.measure(bucket.label, labelStyle)
            if (text.size.width <= slot + 1 || index % 2 == 0) {
                drawText(text, topLeft = Offset(center - text.size.width / 2f, bottom + 5.dp.toPx()))
            }
        }
    }
}

@Composable
private fun RevenueTable(buckets: List<RevenueBucket>, period: RevenuePeriod) {
    MedCareCard {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TableLine(if (period == RevenuePeriod.MONTH) "Ngày" else "Tháng", "Tự trả", "BHYT", "Tổng", isHeader = true)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            buckets.forEach { TableLine(it.label, money(it.patientMinor), money(it.insuranceMinor), money(it.total)) }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            TableLine(
                "Cộng", money(buckets.sumOf { it.patientMinor }), money(buckets.sumOf { it.insuranceMinor }), money(buckets.sumOf { it.total }),
                isHeader = true
            )
        }
    }
}

private fun money(value: Long) = ClinicLabels.money(value).removeSuffix(" đ")

@Composable
private fun TableLine(label: String, patient: String, insurance: String, total: String, isHeader: Boolean = false) {
    val style = if (isHeader) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = style, modifier = Modifier.weight(0.7f))
        listOf(patient, insurance, total).forEach { Text(it, style = style, textAlign = TextAlign.End, modifier = Modifier.weight(1f)) }
    }
}
