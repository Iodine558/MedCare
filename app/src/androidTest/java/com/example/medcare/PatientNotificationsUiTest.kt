package com.example.medcare

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.test.platform.app.InstrumentationRegistry
import com.example.medcare.data.PatientUpdate
import com.example.medcare.data.PatientUpdateDestination
import com.example.medcare.data.PatientUpdatesReadStore
import com.example.medcare.ui.patient.PatientApp
import com.example.medcare.ui.patient.PatientNotificationsScreen
import com.example.medcare.ui.state.UiState
import com.example.medcare.ui.theme.MedCareTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class PatientNotificationsUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun resultScreenBellOpensAndClosesInbox() {
        compose.setContent {
            MedCareTheme { PatientApp() }
        }

        compose.onNodeWithContentDescription("Tab Kết quả cận lâm sàng").performClick()
        compose.onNodeWithContentDescription("Thông báo").performClick()
        compose.onNodeWithText("Chưa có thông báo.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Quay lại").performClick()
        compose.onNodeWithText("Chưa có thông báo.").assertDoesNotExist()
        compose.onNodeWithContentDescription("Tab Kết quả cận lâm sàng").assertIsDisplayed()
    }

    @Test
    fun homeBellOpensInbox() {
        compose.setContent { MedCareTheme { PatientApp() } }
        compose.onNodeWithContentDescription("Thông báo").performClick()
        compose.onNodeWithText("Chưa có thông báo.").assertIsDisplayed()
    }

    @Test
    fun updateDisplaysDetailsAndNavigates() {
        var destination: PatientUpdateDestination? = null
        compose.setContent {
            MedCareTheme {
                PatientNotificationsScreen(
                    state = UiState.Success(listOf(PatientUpdate(
                        "Lịch khám APT-1: Đã xác nhận", "2026-12-18 · Doctor",
                        "fingerprint", PatientUpdateDestination.APPOINTMENTS
                    ))),
                    onBack = {},
                    onRetry = {},
                    onClearAll = {},
                    onNavigate = { destination = it }
                )
            }
        }
        compose.onNodeWithText("Lịch khám APT-1: Đã xác nhận").assertIsDisplayed()
        compose.onNodeWithText("Xem lịch khám").performClick()
        compose.runOnIdle { assertEquals(PatientUpdateDestination.APPOINTMENTS, destination) }
    }

    @Test
    fun clearAllHidesItemsUntilTheyChange() {
        var updates by mutableStateOf(listOf(
            PatientUpdate("Lịch khám", "Chi tiết", "old", PatientUpdateDestination.APPOINTMENTS)
        ))
        var cleared by mutableStateOf(emptySet<String>())
        compose.setContent {
            MedCareTheme {
                PatientNotificationsScreen(
                    state = UiState.Success(updates.filter { it.fingerprint !in cleared }),
                    onBack = {},
                    onRetry = {},
                    onClearAll = { cleared = updates.map { it.fingerprint }.toSet() },
                    onNavigate = {}
                )
            }
        }
        compose.onNodeWithText("Xóa tất cả").performClick()
        compose.onNodeWithText("Chưa có thông báo.").assertIsDisplayed()
        compose.runOnIdle {
            updates = listOf(updates.single().copy(title = "Lịch khám đã cập nhật", fingerprint = "new"))
        }
        compose.onNodeWithText("Lịch khám đã cập nhật").assertIsDisplayed()
    }

    @Test
    fun readAndClearedStatePersistAndAreIsolatedByAccountAndSource() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val source = UUID.randomUUID().toString()
        val store = PatientUpdatesReadStore(context, source, 1)
        val update = PatientUpdate("Title", "Detail", "fingerprint", PatientUpdateDestination.RESULTS)
        store.markRead(listOf(update))
        store.clear(listOf(update))

        assertEquals(setOf("fingerprint"), PatientUpdatesReadStore(context, source, 1).readFingerprints())
        assertEquals(setOf("fingerprint"), PatientUpdatesReadStore(context, source, 1).clearedFingerprints())
        assertEquals(emptySet<String>(), PatientUpdatesReadStore(context, source, 2).readFingerprints())
        assertEquals(emptySet<String>(), PatientUpdatesReadStore(context, "$source-other", 1).readFingerprints())
        assertEquals(emptySet<String>(), PatientUpdatesReadStore(context, source, 2).clearedFingerprints())
        assertEquals(emptySet<String>(), PatientUpdatesReadStore(context, "$source-other", 1).clearedFingerprints())
        store.markRead(emptyList())
        store.clear(emptyList())
    }
}
