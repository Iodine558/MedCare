package com.example.medcare

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Offset
import com.example.medcare.data.UserRole
import com.example.medcare.data.ApiException
import com.example.medcare.data.LabOrderWithResult
import com.example.medcare.data.LabResult
import com.example.medcare.ui.components.AdminDestination
import com.example.medcare.ui.components.DoctorDestination
import com.example.medcare.ui.components.MedCareModuleRegistry
import com.example.medcare.ui.components.PatientDestination
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.patient.isAiBubbleInDismissTarget
import com.example.medcare.ui.patient.LabResultsFilter
import com.example.medcare.ui.patient.filterLabOrders
import com.example.medcare.ui.patient.labOrderStatus
import com.example.medcare.ui.patient.labResultStatus
import com.example.medcare.ui.patient.loadLabResults
import com.example.medcare.ui.theme.DarkExtendedColors
import com.example.medcare.ui.theme.LightExtendedColors
import com.example.medcare.ui.theme.MedCareDarkColorScheme
import com.example.medcare.ui.theme.MedCareLightColorScheme
import com.example.medcare.ui.theme.MedCareWindowSizeClass
import com.example.medcare.ui.theme.calculateResponsiveTextScale
import com.example.medcare.ui.theme.createResponsiveTypography
import com.example.medcare.ui.theme.getMedCareWindowSizeClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class SharedUiAndNavigationTest {

    @Test
    fun labResults_distinguishesEmptyOfflineAndFailedLoads() {
        var reported: Exception? = null
        val noPatient = loadLabResults({ null }, { error("Unexpected query") }, { reported = it })
        val noOrders = loadLabResults({ 7L }, { emptyList() }, { reported = it })
        val offline = loadLabResults({ 7L }, { throw ApiException.OfflineException() }, { reported = it })
        assertTrue(noPatient is UiState.Empty)
        assertTrue(noOrders is UiState.Empty)
        assertTrue(offline is UiState.Error && offline.isOffline)
        assertTrue(reported is ApiException.OfflineException)

        val failed = loadLabResults({ 7L }, { throw IllegalStateException() }, { reported = it })
        assertTrue(failed is UiState.Error && !failed.isOffline)
        assertTrue(reported is IllegalStateException)
    }

    @Test
    fun labResults_rethrowsCancellation() {
        val cancellation = CancellationException("cancelled")
        try {
            loadLabResults({ throw cancellation }, { emptyList() }, { error("Must not report cancellation") })
            throw AssertionError("Cancellation must be propagated")
        } catch (e: CancellationException) {
            assertTrue(e === cancellation)
        }
    }

    @Test
    fun labResults_filtersOrdersAndDoesNotInventResultStatus() {
        val result = LabResult(1, "R1", 1, 7, "Some finding", null, null, "", null)
        val lab = LabOrderWithResult(1, "O1", "XET_NGHIEM", "Lab", "DA_CO_KET_QUA", "Doctor", result)
        val pending = LabOrderWithResult(2, "O2", "CHAN_DOAN_HINH_ANH", "Image", "CHO_KET_QUA", "Doctor", null)
        val cancelled = pending.copy(orderStatus = "DA_HUY")
        val orders = listOf(lab, pending)
        assertEquals(orders, filterLabOrders(orders, LabResultsFilter.ALL))
        assertEquals(listOf(lab), filterLabOrders(orders, LabResultsFilter.LAB))
        assertEquals(listOf(pending), filterLabOrders(orders, LabResultsFilter.IMAGING))
        assertEquals("Đã có kết quả", labOrderStatus(lab))
        assertEquals("Đang chờ kết quả", labOrderStatus(pending))
        assertEquals("Đã hủy", labOrderStatus(cancelled))
        assertEquals(null, labResultStatus(result.status))
        assertEquals("Tùy chỉnh", labResultStatus("Tùy chỉnh"))
    }

    @Test
    fun aiBubbleDismissTarget_acceptsDropsWithinRadiusOnly() {
        val target = Offset(180f, 600f)

        assertTrue(isAiBubbleInDismissTarget(target, target, 40f))
        assertTrue(isAiBubbleInDismissTarget(Offset(204f, 632f), target, 40f))
        assertTrue(!isAiBubbleInDismissTarget(Offset(221f, 600f), target, 40f))
        assertTrue(!isAiBubbleInDismissTarget(Offset(180f, 559f), target, 40f))
    }

    @Test
    fun windowSizeClass_classifiesSmallStandardMediumAndExpandedWidths() {
        assertEquals(MedCareWindowSizeClass.COMPACT_SMALL, getMedCareWindowSizeClass(320))
        assertEquals(MedCareWindowSizeClass.COMPACT_NORMAL, getMedCareWindowSizeClass(360))
        assertEquals(MedCareWindowSizeClass.COMPACT_NORMAL, getMedCareWindowSizeClass(412))
        assertEquals(MedCareWindowSizeClass.MEDIUM, getMedCareWindowSizeClass(600))
        assertEquals(MedCareWindowSizeClass.EXPANDED, getMedCareWindowSizeClass(840))
    }

    @Test
    fun responsiveTextScale_staysWithinSafeBoundsOnSmallAndLargeScreens() {
        assertEquals(0.90f, calculateResponsiveTextScale(300), 0.001f)
        assertEquals(1.0f, calculateResponsiveTextScale(360), 0.001f)
        assertEquals(1.0f, calculateResponsiveTextScale(412), 0.001f)
        assertEquals(1.08f, calculateResponsiveTextScale(700), 0.001f)
        assertEquals(1.15f, calculateResponsiveTextScale(900), 0.001f)

        val smallTypography = createResponsiveTypography(calculateResponsiveTextScale(320))
        assertTrue(smallTypography.bodyMedium.fontSize.value >= 12f)
        assertTrue(smallTypography.labelSmall.fontSize.value >= 9.5f)
    }

    @Test
    fun roleDestinations_areIsolatedAndHaveAccessibleLabels() {
        val patientRoutes = PatientDestination.entries.map { it.route }
        val doctorRoutes = DoctorDestination.entries.map { it.route }
        val adminRoutes = AdminDestination.entries.map { it.route }

        assertTrue(patientRoutes.all { it.startsWith("patient/") })
        assertTrue(doctorRoutes.all { it.startsWith("doctor/") })
        assertTrue(adminRoutes.all { it.startsWith("admin/") })

        val allRoutes = patientRoutes + doctorRoutes + adminRoutes
        assertEquals(allRoutes.size, allRoutes.toSet().size)

        val allDestinations = PatientDestination.entries + DoctorDestination.entries + AdminDestination.entries
        assertTrue(allDestinations.all {
            it.label.isNotBlank() && it.shortLabel.isNotBlank() && it.accessibilityLabel.isNotBlank()
        })
    }

    @Test
    fun moduleRegistry_tracksKan23Kan24AndKan25AcrossAllRoles() {
        val tickets = MedCareModuleRegistry.trackedModules.map { it.ticket }.toSet()
        val roles = MedCareModuleRegistry.trackedModules.map { it.role }.toSet()

        assertTrue("KAN-23" in tickets)
        assertTrue("KAN-24" in tickets)
        assertTrue("KAN-25" in tickets)
        assertEquals(setOf(UserRole.PATIENT, UserRole.DOCTOR, UserRole.ADMIN), roles)
    }

    @Test
    fun colorSchemes_meetWcagAaContrastForCorePairs() {
        val lightPairs = listOf(
            MedCareLightColorScheme.primary to MedCareLightColorScheme.onPrimary,
            MedCareLightColorScheme.primaryContainer to MedCareLightColorScheme.onPrimaryContainer,
            MedCareLightColorScheme.secondaryContainer to MedCareLightColorScheme.onSecondaryContainer,
            MedCareLightColorScheme.errorContainer to MedCareLightColorScheme.onErrorContainer,
            MedCareLightColorScheme.background to MedCareLightColorScheme.onBackground,
            MedCareLightColorScheme.surface to MedCareLightColorScheme.onSurface,
            MedCareLightColorScheme.surface to MedCareLightColorScheme.onSurfaceVariant,
            LightExtendedColors.successContainer to LightExtendedColors.onSuccessContainer,
            LightExtendedColors.warningContainer to LightExtendedColors.onWarningContainer,
            LightExtendedColors.infoContainer to LightExtendedColors.onInfoContainer
        )

        val darkPairs = listOf(
            MedCareDarkColorScheme.primary to MedCareDarkColorScheme.onPrimary,
            MedCareDarkColorScheme.primaryContainer to MedCareDarkColorScheme.onPrimaryContainer,
            MedCareDarkColorScheme.secondaryContainer to MedCareDarkColorScheme.onSecondaryContainer,
            MedCareDarkColorScheme.errorContainer to MedCareDarkColorScheme.onErrorContainer,
            MedCareDarkColorScheme.background to MedCareDarkColorScheme.onBackground,
            MedCareDarkColorScheme.surface to MedCareDarkColorScheme.onSurface,
            MedCareDarkColorScheme.surface to MedCareDarkColorScheme.onSurfaceVariant,
            DarkExtendedColors.successContainer to DarkExtendedColors.onSuccessContainer,
            DarkExtendedColors.warningContainer to DarkExtendedColors.onWarningContainer,
            DarkExtendedColors.infoContainer to DarkExtendedColors.onInfoContainer
        )

        (lightPairs + darkPairs).forEach { (bg, fg) ->
            val ratio = contrastRatio(bg, fg)
            assertTrue("Contrast ratio $ratio below WCAG AA 4.5 for $bg / $fg", ratio >= 4.5)
        }
    }

    @Test
    fun uiState_representsLoadingEmptyErrorAndSuccess() {
        val loading: UiState<String> = UiState.Loading
        val empty: UiState<String> = UiState.Empty("Trống", "Chưa có dữ liệu")
        val offlineError: UiState<String> = UiState.Error("Mất mạng", "Vui lòng thử lại", isOffline = true)
        val success: UiState<String> = UiState.Success("OK")

        assertTrue(loading is UiState.Loading)
        assertEquals("Trống", (empty as UiState.Empty).title)
        assertTrue((offlineError as UiState.Error).isOffline)
        assertEquals("OK", (success as UiState.Success).data)
    }

    private fun contrastRatio(first: Color, second: Color): Double {
        val l1 = relativeLuminance(first)
        val l2 = relativeLuminance(second)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    private fun relativeLuminance(color: Color): Double {
        fun linearize(channel: Float): Double {
            val c = channel.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * linearize(color.red) +
            0.7152 * linearize(color.green) +
            0.0722 * linearize(color.blue)
    }
}
