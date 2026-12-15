package com.example.medcare

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.medcare.ui.patient.PatientApp
import com.example.medcare.ui.theme.MedCareTheme
import org.junit.Rule
import org.junit.Test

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
        compose.onNodeWithText("Đóng").performClick()
        compose.onNodeWithText("Chưa có thông báo.").assertDoesNotExist()
    }
}
