// SPDX-License-Identifier: GPL-3.0-or-later
package app.nagisumi.core.media.data.repo

import org.junit.Assert.assertEquals
import org.junit.Test

class SongSearchPatternTest {
    @Test fun trimsAndMatchesSubstring() = assertEquals("%Still Water%", songSearchPattern("  Still Water "))
    @Test fun specialCharactersAreLiteral() = assertEquals("%!%!_!!%", songSearchPattern("%_!"))
}
