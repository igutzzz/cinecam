package app.cinecam.record

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class RecordMathTest {
    @Test fun fullScaleIsZeroDb() = assertEquals(0f, AudioMeter.toDbfs(32767), 1e-4f)
    @Test fun halfScaleIsMinusSix() = assertEquals(-6.02f, AudioMeter.toDbfs(16384), 0.01f)
    @Test fun silenceIsFloor() = assertEquals(AudioMeter.FLOOR_DB, AudioMeter.toDbfs(0), 0f)
    @Test fun clipNameSortsByTime() = assertEquals("CINE_20261207_140530.mp4", Recorder.fileName(LocalDateTime.of(2026, 12, 7, 14, 5, 30)))

    @Test fun sameSecondGetsSuffix() {
        val t = LocalDateTime.of(2026, 12, 7, 14, 5, 30)
        val taken = setOf("CINE_20261207_140530.mp4", "CINE_20261207_140530_2.mp4")
        assertEquals("CINE_20261207_140530_3.mp4", Recorder.uniqueName(t) { it in taken })
    }
    @Test fun freeNameHasNoSuffix() =
        assertEquals("CINE_20261207_140530.mp4", Recorder.uniqueName(LocalDateTime.of(2026, 12, 7, 14, 5, 30)) { false })
}
