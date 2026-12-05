package com.example

import com.example.data.WhatsAppProofRouter
import com.example.model.AdminConfig
import com.example.model.AppStudioConfig
import com.example.model.MemberAccessRecord
import com.example.viewmodel.StudioViewModel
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
    fun superAdminsAlwaysHaveProEvenWhenGateOnOrMemberRecordsEmpty() {
        val strictConfig = AppStudioConfig(proGateEnabled = true)
        assertTrue(
            StudioViewModel.resolveHasProAccess(
                userEmail = "kangbas9411@gmail.com",
                appConfig = strictConfig,
                memberRecords = emptyList(),
            )
        )
        assertTrue(
            StudioViewModel.resolveHasProAccess(
                userEmail = "tomyabdy@gmail.com",
                appConfig = strictConfig,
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
    fun regularUsersNeedAdminProActivationAndActiveAccountState() {
        val strictConfig = AppStudioConfig(proGateEnabled = true)
        val freeMember = listOf(
            MemberAccessRecord(email = "user@gmail.com", proActive = false, accountEnabled = true)
        )
        assertFalse(StudioViewModel.resolveHasProAccess("user@gmail.com", strictConfig, freeMember))

        val proMember = listOf(
            MemberAccessRecord(email = "user@gmail.com", proActive = true, accountEnabled = true)
        )
        assertTrue(StudioViewModel.resolveHasProAccess("user@gmail.com", strictConfig, proMember))

        val disabledMember = listOf(
            MemberAccessRecord(email = "user@gmail.com", proActive = true, accountEnabled = false)
        )
        assertTrue(StudioViewModel.resolveIsAccountDisabled("user@gmail.com", disabledMember))
        assertFalse(StudioViewModel.resolveHasProAccess("user@gmail.com", strictConfig, disabledMember))
    }

    @Test
    fun whatsappProofMessageNeverExposesPhoneNumber() {
        val msg = WhatsAppProofRouter.buildProofMessageText(
            userEmail = "user@gmail.com",
            userName = "Budi",
            downloadTargetLabel = "Video MP4: Malin Kundang",
            proofNote = "Transfer Rp50.000",
        )
        assertFalse(msg.contains("085266709411"))
        assertFalse(msg.contains("6285266709411"))
        assertTrue(msg.contains("Transfer Rp50.000"))
    }
}
