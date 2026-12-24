package com.example.medcare.ui.patient

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.example.medcare.data.FacilityDirectory
import com.example.medcare.data.GeoPoint
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCareFormField
import com.example.medcare.ui.components.MedCarePrimaryButton
import com.example.medcare.ui.components.MedCareSubScreenTopBar
import com.example.medcare.ui.components.MedCareTonalButton
import com.example.medcare.ui.components.openDirections
import java.io.IOException
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private val locationPermissions = arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)

/** Tìm bệnh viện gần nhất. Vị trí chỉ dùng trên máy để tính khoảng cách, không lưu và không gửi về máy chủ. */
@Composable
internal fun NearbyFacilitiesScreen(initialSpecialty: String, onBack: () -> Unit, onBookAtMedCare: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var specialty by remember { mutableStateOf(initialSpecialty) }
    var address by remember { mutableStateOf("") }
    var origin by remember { mutableStateOf<GeoPoint?>(null) }
    var originLabel by remember { mutableStateOf("") }
    var isLocating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun locate() {
        isLocating = true
        error = null
        scope.launch {
            val found = currentLocation(context)
            isLocating = false
            if (found == null) {
                error = "Không lấy được vị trí. Hãy bật GPS hoặc nhập quận, thành phố bên dưới."
            } else {
                origin = found
                originLabel = "vị trí hiện tại"
            }
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) locate()
        else error = "Bạn chưa cho phép dùng vị trí. Vẫn có thể nhập quận, thành phố bên dưới."
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        MedCareSubScreenTopBar(title = "Bệnh viện gần tôi", onBack = onBack, subtitle = "Theo vị trí và chuyên khoa")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MedCarePrimaryButton(
                text = "Dùng vị trí hiện tại", icon = Icons.Default.MyLocation, loading = isLocating, modifier = Modifier.fillMaxWidth(),
                onClick = { if (hasLocationPermission(context)) locate() else permission.launch(locationPermissions) }
            )
            MedCareFormField(
                "Hoặc nhập địa chỉ, quận, thành phố", address, { address = it }, maxLength = 200,
                placeholder = "Ví dụ: Quận 7, TP.HCM"
            )
            MedCareTonalButton(
                text = "Tìm quanh địa chỉ này", enabled = address.isNotBlank() && !isLocating, modifier = Modifier.fillMaxWidth(),
                onClick = {
                    isLocating = true
                    error = null
                    scope.launch {
                        val found = geocode(context, address)
                        isLocating = false
                        if (found == null) {
                            error = "Không tìm thấy địa chỉ này. Hãy nhập tên quận hoặc thành phố."
                        } else {
                            origin = found
                            originLabel = address.trim()
                        }
                    }
                }
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            Text("Chuyên khoa", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FacilityDirectory.specialties.sortedByDescending { it == initialSpecialty }.forEach {
                    MedCareFilterChip(it, specialty == it, { specialty = it })
                }
            }
            MedCareCard(containerColor = MaterialTheme.colorScheme.primaryContainer) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Bệnh viện Đa khoa MedCare", style = MaterialTheme.typography.titleMedium)
                    Text("Đặt lịch và lấy số ngay trong ứng dụng.", style = MaterialTheme.typography.bodyMedium)
                    MedCarePrimaryButton("Đặt lịch khám", onBookAtMedCare, Modifier.fillMaxWidth(), icon = Icons.Default.Event)
                }
            }
            origin?.let { from ->
                Text("Gần $originLabel nhất", style = MaterialTheme.typography.titleMedium)
                FacilityDirectory.nearest(from, specialty).forEach { item ->
                    MedCareCard {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(item.facility.name, style = MaterialTheme.typography.titleMedium)
                            Text(item.facility.address, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Cách khoảng ${String.format(Locale("vi", "VN"), "%.1f", item.kilometers)} km đường chim bay",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary
                            )
                            MedCareTonalButton(
                                text = "Chỉ đường", icon = Icons.Default.Directions, modifier = Modifier.fillMaxWidth(),
                                onClick = { context.openDirections("${item.facility.name}, ${item.facility.address}") }
                            )
                        }
                    }
                }
            }
            Text(
                "Danh sách gồm một số bệnh viện công lớn. Hãy gọi trước để hỏi giờ khám. Trường hợp cấp cứu, gọi 115.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun hasLocationPermission(context: Context) = locationPermissions.any {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

@SuppressLint("MissingPermission")
private suspend fun currentLocation(context: Context): GeoPoint? {
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    if (!hasLocationPermission(context) || !LocationManagerCompat.isLocationEnabled(manager)) return null
    val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
        .filter { (it != LocationManager.GPS_PROVIDER || hasFine) && manager.allProviders.contains(it) && manager.isProviderEnabled(it) }
    val recent = providers.mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }
        ?.takeIf { System.currentTimeMillis() - it.time < 10 * 60_000 }
    if (recent != null) return GeoPoint(recent.latitude, recent.longitude)
    providers.forEach { provider ->
        val fresh = withTimeoutOrNull(12_000) {
            suspendCancellableCoroutine { continuation ->
                LocationManagerCompat.getCurrentLocation(
                    manager, provider, null as androidx.core.os.CancellationSignal?, ContextCompat.getMainExecutor(context)
                ) { if (continuation.isActive) continuation.resume(it) }
            }
        }
        if (fresh != null) return GeoPoint(fresh.latitude, fresh.longitude)
    }
    return null
}

@Suppress("DEPRECATION")
private suspend fun geocode(context: Context, text: String): GeoPoint? = withContext(Dispatchers.IO) {
    val online = if (Geocoder.isPresent()) {
        try {
            Geocoder(context, Locale("vi", "VN")).getFromLocationName("$text, Việt Nam", 1)?.firstOrNull()
                ?.let { GeoPoint(it.latitude, it.longitude) }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    } else null
    online ?: FacilityDirectory.findPlace(text)
}
