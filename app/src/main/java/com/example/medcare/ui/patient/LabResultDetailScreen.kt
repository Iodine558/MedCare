package com.example.medcare.ui.patient

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.medcare.data.ClinicSchedule
import com.example.medcare.data.LabGuide
import com.example.medcare.data.LabOrderWithResult
import com.example.medcare.data.MediaVault
import com.example.medcare.ui.components.ImagingPreview
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareStatusBadge
import com.example.medcare.ui.components.MedCareSubScreenTopBar
import com.example.medcare.ui.theme.medCareColors

@Composable
internal fun LabResultDetailScreen(
    vault: MediaVault?,
    item: LabOrderWithResult,
    onBack: () -> Unit
) {
    val result = item.result
    val isReady = result != null && item.orderStatus != "DA_HUY"
    val isImaging = item.orderType == "CHAN_DOAN_HINH_ANH"
    val category = when (item.orderType) {
        "XET_NGHIEM" -> "Xét nghiệm"
        "CHAN_DOAN_HINH_ANH" -> "Chẩn đoán hình ảnh"
        else -> "Cận lâm sàng"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        MedCareSubScreenTopBar(
            title = if (result == null) "Chi tiết chỉ định" else "Chi tiết kết quả",
            subtitle = "KẾT QUẢ CẬN LÂM SÀNG",
            onBack = onBack,
            trailingIcon = Icons.Default.Description
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(bottom = 84.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isImaging) Icons.Default.Image else Icons.Default.Science,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = category.uppercase(),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                        Text(
                            text = item.description,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        MedCareStatusBadge(
                            text = labOrderStatus(item),
                            containerColor = if (isReady) {
                                MaterialTheme.medCareColors.successContainer
                            } else {
                                MaterialTheme.medCareColors.warningContainer
                            },
                            contentColor = if (isReady) {
                                MaterialTheme.medCareColors.onSuccessContainer
                            } else {
                                MaterialTheme.medCareColors.onWarningContainer
                            }
                        )
                    }
                }

                MedCareCard {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = if (result == null) "Nội dung kết quả" else "Kết quả",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (result == null) {
                            Text(
                                text = "Chưa có nội dung kết quả cho chỉ định này.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = result.value?.takeIf { it.isNotBlank() } ?: "Chưa được cung cấp",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            LabFlagText(item)
                            result.imageRef?.let { ImagingPreview(it, item.description, vault) }
                            result.unit?.takeIf { it.isNotBlank() }?.let {
                                DetailField(label = "Đơn vị", value = it)
                            }
                            HorizontalDivider()
                            DetailField(
                                label = "Khoảng tham chiếu",
                                value = result.referenceRange?.takeIf { it.isNotBlank() } ?: "Chưa được cung cấp"
                            )
                            labResultStatus(result.status)?.let {
                                DetailField(label = "Trạng thái do cơ sở ghi nhận", value = it)
                            }
                            LabGuide.explain(item.description)?.let { DetailField(label = "Chỉ số này là gì?", value = it) }
                        }
                    }
                }

                MedCareCard {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(
                            text = "Thông tin phiếu",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        DetailField("Mã chỉ định", item.orderCode)
                        DetailField("Bác sĩ chỉ định", item.doctorName)
                        if (result != null) {
                            DetailField("Mã kết quả", result.code)
                            DetailField(
                                "Thời gian trả kết quả",
                                result.time?.takeIf { it.isNotBlank() }?.let(ClinicSchedule::formatDateTime)
                                    ?: "Chưa được cung cấp"
                            )
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = MaterialTheme.shapes.medium
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text(
                            text = "Hãy trao đổi với bác sĩ để được giải thích kết quả và hướng dẫn tiếp theo.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailField(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value.ifBlank { "Chưa được cung cấp" },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
