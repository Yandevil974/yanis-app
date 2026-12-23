package com.yanis.arc.briefing

import com.yanis.arc.control.CarLink
import com.yanis.arc.data.IdleLines.Event
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TripTest {
    private val zone = ZoneId.of("Indian/Reunion")
    private val day = java.time.LocalDate.of(2026, 12, 24)
    private fun ev(t: String, h: Int, d: Int = 24) = Event(t, LocalDateTime.of(2026, 12, d, h, 30).atZone(zone).toInstant().toEpochMilli())

    @Test fun remindsTheFlightOfTomorrow() {
        val t = Trip.text(listOf(ev("Dentiste", 8), ev("Vol Paris", 21)), day, zone)!!
        assertTrue(t.contains("Vol Paris, à 21 h 30")); assertTrue(t.contains("vers 18 h 30")); assertTrue(t.contains("compagnie"))
        assertTrue(Trip.text(listOf(ev("TGV Lyon", 9)), day, zone)!!.contains("billet"))
    }
    @Test fun nothingWithoutATrip() {
        assertNull(Trip.text(listOf(ev("Volley avec Paul", 18), ev("Vol Paris", 9, 26)), day, zone))
    }
    @Test fun recognizesTheCar() {
        assertTrue(CarLink.isCar("Ford Explorer", 1032, "")); assertTrue(CarLink.isCar("SYNC", 0, "")); assertTrue(CarLink.isCar("X", 1056, ""))
        assertFalse(CarLink.isCar("Galaxy Buds", 1028, "")); assertTrue(CarLink.isCar("Titine", 0, "titine")); assertFalse(CarLink.isCar("SYNC", 1056, "Titine"))
    }
}
