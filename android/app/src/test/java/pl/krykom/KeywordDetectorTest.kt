package pl.krykom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.krykom.priority.KeywordDetector
import pl.krykom.proto.Priority
import java.io.File

class KeywordDetectorTest {
    private val detector = KeywordDetector(File("src/main/assets/keywords.txt").readText())

    @Test fun detectsInflectedPolishWithoutDiacritics() {
        assertTrue(detector.isUrgent("Jest RANNY sąsiad"))
        assertTrue(detector.isUrgent("dwie ranne osoby"))
        assertTrue(detector.isUrgent("Pożar na klatce"))
        assertTrue(detector.isUrgent("pozar na klatce"))
        assertTrue(detector.isUrgent("babcia nie oddycha!"))
        assertTrue(detector.isUrgent("potrzebna insulina"))
    }

    @Test fun detectsEnglishAndUkrainian() {
        assertTrue(detector.isUrgent("Someone is injured"))
        assertTrue(detector.isUrgent("Потрібна допомога"))
        assertTrue(detector.isUrgent("Пожежа в будинку"))
    }

    @Test fun ordinaryTextIsNormal() {
        assertFalse(detector.isUrgent("Rano idę do sklepu, kupić chleb?"))
        assertEquals(Priority.NORMAL, detector.priorityFor("Wszystko ok, do zobaczenia"))
        assertEquals(Priority.URGENT, detector.priorityFor("jest ranny"))
    }

    @Test fun highlightsRanges() {
        val text = "Sąsiad ranny, pożar"
        val hits = detector.find(text).map { text.substring(it.start, it.end) }
        assertEquals(listOf("ranny", "pożar"), hits)
    }
}
