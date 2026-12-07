package com.example

import com.example.model.AdminConfig
import com.example.model.AppStudioConfig
import com.example.model.MemberAccessRecord
import com.example.viewmodel.StudioViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProAccessAndAdminTest {

    @Test
    fun onlyAllowedAdminEmailsAreRecognizedAsSuperAdmin() {
        assertTrue(AdminConfig.isSuperAdminEmail("kangbas9411@gmail.com"))
        assertTrue(AdminConfig.isSuperAdminEmail("KangBas9411@Gmail.com "))
        assertTrue(AdminConfig.isSuperAdminEmail("tomyabdy@gmail.com"))
        assertTrue(AdminConfig.isSuperAdminEmail("  TOMYABDY@GMAIL.COM"))

        assertFalse(AdminConfig.isSuperAdminEmail("user@gmail.com"))
        assertFalse(AdminConfig.isSuperAdminEmail(""))
        assertFalse(AdminConfig.isSuperAdminEmail(null))
    }

    @Test
    fun superAdminsAlwaysHaveAccessEvenIfDisabledRecordExists() {
        val cfg = AppStudioConfig(proGateEnabled = false)
        assertTrue(
            StudioViewModel.resolveHasProAccess(
                userEmail = "kangbas9411@gmail.com",
                appConfig = cfg,
                memberRecords = emptyList(),
            )
        )
        assertTrue(
            StudioViewModel.resolveHasProAccess(
                userEmail = "tomyabdy@gmail.com",
                appConfig = cfg,
                memberRecords = listOf(
                    MemberAccessRecord(
                        email = "tomyabdy@gmail.com",
                        proActive = false,
                        accountEnabled = false,
                    )
                ),
            )
        )
        assertFalse(
            StudioViewModel.resolveIsAccountDisabled(
                userEmail = "kangbas9411@gmail.com",
                memberRecords = listOf(
                    MemberAccessRecord(
                        email = "kangbas9411@gmail.com",
                        accountEnabled = false,
                    )
                ),
            )
        )
    }

    @Test
    fun enabledUsersHaveFreeAccessWhileDisabledUsersAreBlocked() {
        val cfg = AppStudioConfig(proGateEnabled = true)
        val freeMember = listOf(
            MemberAccessRecord(email = "user@gmail.com", proActive = false, accountEnabled = true)
        )
        assertTrue(StudioViewModel.resolveHasProAccess("user@gmail.com", cfg, freeMember))

        val disabledMember = listOf(
            MemberAccessRecord(email = "user@gmail.com", proActive = true, accountEnabled = false)
        )
        assertTrue(StudioViewModel.resolveIsAccountDisabled("user@gmail.com", disabledMember))
        assertFalse(StudioViewModel.resolveHasProAccess("user@gmail.com", cfg, disabledMember))
    }

    @Test
    fun longGptNarrationSplitsCleanlyPerCollagePanelWithoutCombining() {
        val gptNarration = """
            Malin Kundang hidup sederhana bersama ibunya di tepi pantai.
            Suatu hari ia berlayar merantau mencari nasib di negeri seberang.
            Bertahun kemudian ia pulang sebagai saudagar kaya raya di atas kapal megah.
            Namun kesombongannya membuatnya menolak mengakui sang ibu kandung.
        """.trimIndent()

        val panels = StudioViewModel.splitNarrationIntoPanelSegments(gptNarration, targetCount = 4)
        assertEquals(4, panels.size)
        assertTrue(panels[0].contains("tepi pantai"))
        assertFalse(panels[0].contains("saudagar kaya"))
        assertTrue(panels[1].contains("berlayar merantau"))
        assertTrue(panels[2].contains("saudagar kaya"))
        assertTrue(panels[3].contains("ibu kandung"))
    }
}
