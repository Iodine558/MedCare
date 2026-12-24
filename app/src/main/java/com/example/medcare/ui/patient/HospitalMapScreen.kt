package com.example.medcare.ui.patient

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.medcare.R
import com.example.medcare.data.HospitalMap
import com.example.medcare.data.HospitalPlace
import com.example.medcare.data.MapPoint
import com.example.medcare.ui.components.MedCareCard
import com.example.medcare.ui.components.MedCareFilterChip
import com.example.medcare.ui.components.MedCareSubScreenTopBar
import com.example.medcare.ui.components.ZoomableBox

// Màu trên ảnh sơ đồ cố định, nên không đổi theo giao diện sáng hay tối.
private val RouteColor = Color(0xFF0B57D0)
private val StartColor = Color(0xFF0B7A3B)
private val EndColor = Color(0xFFD01818)

@Composable
internal fun HospitalMapScreen(initialPlace: HospitalPlace?, onBack: () -> Unit) {
    var start by remember { mutableStateOf(HospitalMap.starts.first()) }
    var target by remember(initialPlace) { mutableStateOf(initialPlace ?: HospitalMap.places.first()) }
    val route = remember(start, target) { HospitalMap.route(start, target) }
    val progress = remember { Animatable(0f) }
    LaunchedEffect(route) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(900))
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        MedCareSubScreenTopBar(title = "Sơ đồ bệnh viện", onBack = onBack, subtitle = "Tìm đường tới khu cần khám")
        ZoomableBox(Modifier.fillMaxWidth().aspectRatio(HospitalMap.WIDTH / HospitalMap.HEIGHT)) {
            Image(
                painterResource(R.drawable.hospital_map),
                contentDescription = "Sơ đồ Bệnh viện Đa khoa MedCare, đường đi tới ${target.name}",
                contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize()
            )
            Canvas(Modifier.fillMaxSize()) {
                fun at(point: MapPoint) = Offset(point.x / HospitalMap.WIDTH * size.width, point.y / HospitalMap.HEIGHT * size.height)
                val full = Path().apply {
                    route.points.map(::at).forEachIndexed { index, point ->
                        if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
                    }
                }
                val measure = PathMeasure().apply { setPath(full, false) }
                val shown = Path()
                measure.getSegment(0f, measure.length * progress.value, shown, true)
                drawPath(shown, Color.White, style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawPath(shown, RouteColor, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                listOf(route.points.first() to StartColor, route.points.last() to EndColor).forEach { (point, color) ->
                    drawCircle(Color.White, 8.dp.toPx(), at(point))
                    drawCircle(color, 6.dp.toPx(), at(point))
                }
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Bạn đang ở", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HospitalMap.starts.forEach { MedCareFilterChip(it.name, start == it, { start = it }) }
            }
            Text("Muốn tới", style = MaterialTheme.typography.titleSmall)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HospitalMap.places.sortedByDescending { it == initialPlace }.forEach {
                    MedCareFilterChip(it.name, target == it, { target = it })
                }
            }
            MedCareCard {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(target.name, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "${target.floor}, ${target.building}", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (start == target) {
                        Text("Bạn đang ở đúng nơi này.", style = MaterialTheme.typography.bodyMedium)
                    } else route.steps.forEachIndexed { index, step ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("${index + 1}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                            Text(step, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            Text(
                "Chấm xanh lá là nơi bạn đứng, chấm đỏ là nơi cần tới. Chụm hai ngón hoặc chạm đúp để phóng to sơ đồ.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
