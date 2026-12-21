package com.example.medcare

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import com.example.medcare.ui.patient.BookingDateRow
import com.example.medcare.ui.theme.MedCareTheme
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class BookingDateRowUiTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun datesCanBeScrolledForwardSelectedAndScrolledBack() {
        val today = LocalDate.of(2026, 12, 21)
        var selected by mutableStateOf(today)
        compose.setContent {
            MedCareTheme {
                Box(Modifier.width(180.dp)) {
                    BookingDateRow(today, selected) { selected = it }
                }
            }
        }

        compose.onNodeWithTag("booking-date-list").performScrollToIndex(10)
        compose.onNodeWithContentDescription("Ngày 2026-12-31").performClick().assertIsSelected()
        compose.onNodeWithTag("booking-date-list").performScrollToIndex(0)
        compose.onNodeWithContentDescription("Ngày 2026-12-21").assertIsDisplayed()
    }

    @Test
    fun selectionFromCalendarScrollsToDate() {
        val today = LocalDate.of(2026, 12, 21)
        var selected by mutableStateOf(today)
        compose.setContent {
            MedCareTheme {
                Box(Modifier.width(180.dp)) {
                    BookingDateRow(today, selected) { selected = it }
                }
            }
        }

        compose.runOnIdle { selected = today.plusDays(40) }
        compose.onNodeWithContentDescription("Ngày 2027-01-30").assertIsDisplayed().assertIsSelected()
    }
}
