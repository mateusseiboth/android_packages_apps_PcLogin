package org.lineageos.pclogin.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenReaderCarryTest {

    private fun user(id: Int, kind: UserKind = UserKind.FULL) =
        LoginUser(id = id, name = "user $id", kind = kind, creationTime = id.toLong(), isUsable = true)

    private val directory = FakeUserDirectory(
        users = mutableListOf(user(0, UserKind.SYSTEM), user(10), user(11)),
    )
    private val controller = LoginController(directory, NewUserNames("New user", "Guest")) { }

    /** A session takes the screen and the login screen comes back. */
    private fun endSession() {
        directory.currentUserId = 10
        controller.refresh()
        directory.currentUserId = 0
        controller.refresh()
    }

    @Test
    fun userWhoTurnedTheReaderOnAtLoginKeepsItAfterSigningIn() {
        controller.start()
        directory.readerOn += 0

        controller.choose(10)

        assertTrue(10 in directory.readerOn)
    }

    @Test
    fun anotherUserWhoSignsInLaterDoesNotGetTheReader() {
        controller.start()
        directory.readerOn += 0
        controller.choose(10)
        endSession()

        controller.choose(11)

        assertFalse(11 in directory.readerOn)
    }

    @Test
    fun userWhoTurnedTheReaderOffInTheirSessionDoesNotGetItBack() {
        controller.start()
        directory.readerOn += 0
        controller.choose(10)
        directory.readerOn -= 10
        endSession()

        controller.choose(10)

        assertFalse(10 in directory.readerOn)
    }

    @Test
    fun guestCreatedWhileTheReaderTalksGetsTheReader() {
        directory.readerOn += 0
        controller.start()

        controller.startGuest()

        assertTrue(100 in directory.readerOn)
    }
}
