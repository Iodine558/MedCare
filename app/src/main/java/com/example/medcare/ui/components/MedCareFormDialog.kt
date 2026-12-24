package com.example.medcare.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.ProfileValidation
import com.example.medcare.ui.theme.medCareColors
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Khung nhập liệu dùng chung: tiêu đề và nút lưu luôn nhìn thấy, phần giữa cuộn được,
 * khóa nút khi đang lưu và giữ nguyên dữ liệu khi lỗi.
 */
@Composable
fun MedCareFormDialog(
    title: String,
    confirmText: String,
    isBusy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    subtitle: String? = null,
    error: String? = null,
    confirmEnabled: Boolean = true,
    isDestructive: Boolean = false,
    secondaryText: String? = null,
    onSecondary: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        // Chạm nhầm ra ngoài không được làm mất nội dung đang nhập.
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Box(Modifier.fillMaxSize().imePadding().padding(12.dp), contentAlignment = Alignment.Center) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()
                    .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.92f).dp)
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                            subtitle?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        IconButton(enabled = !isBusy, onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Đóng biểu mẫu")
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Column(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .animateContentSize()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        content = content
                    )
                    error?.let {
                        Text(
                            it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            enabled = !isBusy, onClick = if (secondaryText == null) onDismiss else onSecondary,
                            shape = MaterialTheme.shapes.medium, modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text(secondaryText ?: "Đóng", textAlign = TextAlign.Center) }
                        Button(
                            enabled = !isBusy && confirmEnabled, onClick = onConfirm, shape = MaterialTheme.shapes.medium,
                            colors = if (isDestructive) {
                                ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError)
                            } else ButtonDefaults.buttonColors(),
                            modifier = Modifier.weight(1.4f).heightIn(min = 48.dp)
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(Modifier.padding(end = 8.dp).size(18.dp), strokeWidth = 2.dp)
                                Text("Đang xử lý...")
                            } else Text(confirmText, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
    }
}

/** Nhóm các ô liên quan để biểu mẫu dài vẫn dễ đọc. */
@Composable
fun MedCareFormSection(title: String, hint: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = MaterialTheme.medCareColors.surfaceSubtle, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                hint?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            content()
        }
    }
}

/** Gợi ý chèn nhanh vào ô văn bản; chạm lần nữa để bỏ. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MedCareQuickPicks(options: List<String>, value: String, onValueChange: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val parts = value.split(";").map(String::trim).filter(String::isNotEmpty)
            MedCareFilterChip(
                title = option, selected = option in parts,
                onClick = { onValueChange((if (option in parts) parts - option else parts + option).joinToString("; ")) }
            )
        }
    }
}

@Composable
fun MedCareFormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    minLines: Int = 1,
    maxLength: Int = 2000,
    placeholder: String? = null,
    errorText: String? = null,
    suffix: String? = null,
    trailingIcon: @Composable (() -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(maxLength)) },
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        supportingText = errorText?.let { { Text(it) } },
        suffix = suffix?.let { { Text(it) } },
        trailingIcon = trailingIcon,
        isError = errorText != null,
        singleLine = minLines == 1,
        minLines = minLines,
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier.fillMaxWidth()
    )
}

/** Gõ ngày/tháng/năm hoặc chọn trên lịch. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedCareDateField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    errorText: String? = null,
    selectable: ClosedRange<LocalDate> = LocalDate.of(1900, 1, 1)..LocalDate.now()
) {
    var isPicking by remember { mutableStateOf(false) }
    MedCareFormField(
        label, value, onValueChange, modifier, maxLength = 10, placeholder = "18/04/1995", errorText = errorText,
        trailingIcon = {
            IconButton(onClick = { isPicking = true }) { Icon(Icons.Default.CalendarMonth, contentDescription = "Chọn $label trên lịch") }
        }
    )
    if (isPicking) {
        fun LocalDate.utcMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val current = ProfileValidation.toIsoDate(value)?.let { ClinicSchedule.parse(it)?.date }?.takeIf { it in selectable }
        val range = selectable.start.utcMillis()..selectable.endInclusive.utcMillis()
        val state = rememberDatePickerState(
            initialSelectedDateMillis = current?.utcMillis(),
            yearRange = selectable.start.year..selectable.endInclusive.year,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis in range
            }
        )
        DatePickerDialog(
            onDismissRequest = { isPicking = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedDateMillis != null,
                    onClick = {
                        state.selectedDateMillis?.let {
                            onValueChange(ClinicSchedule.formatDate(LocalDate.ofEpochDay(Math.floorDiv(it, 86_400_000L)).toString()))
                        }
                        isPicking = false
                    }
                ) { Text("Chọn") }
            },
            dismissButton = { TextButton(onClick = { isPicking = false }) { Text("Hủy") } }
        ) { DatePicker(state = state) }
    }
}
