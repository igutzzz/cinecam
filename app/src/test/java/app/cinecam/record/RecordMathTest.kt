package app.cinecam.record

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime

class RecordMathTest {
    @Test fun fullScaleIsZeroDb() = assertEquals(0f, AudioMeter.toDbfs(32767), 1e-4f)
    @Test fun halfScaleIsMinusSix() = assertEquals(-6.02f, AudioMeter.toDbfs(16384), 0.01f)
    @Test fun silenceIsFloor() = assertEquals(AudioMeter.FLOOR_DB, AudioMeter.toDbfs(0), 0f)
    @Test fun clipNameSortsByTime() = assertEquals("CINE_20261207_140530.mp4", Recorder.fileName(LocalDateTime.of(2026, 12, 7, 14, 5, 30)))
}
