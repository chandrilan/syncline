package io.github.chandrilan.syncline.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate

class BackupsTest {
    private val today = LocalDate.of(2026, 12, 23)

    @Test
    fun `only folders that Syncline named itself expire, after 90 days`() {
        val old = listOf("2026-09-23_23-59-59", "conflict-2025-12-23_10-00-00-123")
        val kept = listOf(
            "2026-09-24_00-00-00", "2026-12-23_10-00-00", "2027-01-01_00-00-00", "conflict-2026-12-01_10-00-00-123",
            "2020-01-01", "2020-01-01_10-00-00 copy", "my 2020-01-01_10-00-00", "2020-13-45_10-00-00", "Fotos", "..", "",
        )
        assertEquals(old, Backups.expired(old + kept, today))
    }
}
