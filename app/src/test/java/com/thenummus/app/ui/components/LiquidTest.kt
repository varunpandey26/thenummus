package com.thenummus.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class LiquidTest {
    @Test fun `half full stands at the middle, and the ends stay put`() {
        assertEquals(0.5f, liquidDepth(0.5f), 0.001f)
        assertEquals(0f, liquidDepth(0f), 0f)
        assertEquals(1f, liquidDepth(1f), 0f)
        assertEquals(0f, liquidDepth(-0.3f), 0f)
    }

    @Test fun `a small share stands higher than its share, because the bottom of a circle is narrow`() {
        val depth = liquidDepth(0.1f)
        assertTrue("depth $depth", depth > 0.1f && depth < 0.25f)
        // And the levels mirror around half.
        assertEquals(1f - depth, liquidDepth(0.9f), 0.001f)
    }

    @Test fun `upright the surface is level, and on its side it leans a quarter turn`() {
        assertEquals(0f, tiltAngle(0f, 9.8f)!!, 0.0001f)
        assertEquals((PI / 2).toFloat(), tiltAngle(9.8f, 0f)!!, 0.0001f)
        assertNull("lying flat", tiltAngle(0.3f, 0.5f))
    }

    @Test fun `the surface swings past and then settles on the new lean`() {
        val s = Slosh()
        val target = 0.5f
        var overshot = false
        repeat(60 * 6) {
            s.step(1 / 60f, target, 0f)
            if (s.angle > target + 0.02f) overshot = true
        }
        assertTrue("swings past", overshot)
        assertEquals(target, s.angle, 0.01f)
    }

    @Test fun `waves rise after a shake and calm down again`() {
        val s = Slosh()
        repeat(10) { s.step(1 / 60f, 0f, 40f) }
        val stirred = s.energy
        assertTrue("stirred $stirred", stirred > 0.005f)
        repeat(60 * 5) { s.step(1 / 60f, 0f, 0f) }
        assertTrue("calm ${s.energy}", s.energy < stirred / 10)
    }

    @Test fun `turning past upside down leans the short way round`() {
        val s = Slosh()
        repeat(60 * 6) { s.step(1 / 60f, 3.0f, 0f) }
        repeat(60 * 6) { s.step(1 / 60f, -3.0f, 0f) }
        // -3.0 is 0.28 rad past 3.0 going forward; the surface should not spin back through zero.
        assertTrue("angle ${s.angle}", abs(s.angle - (2 * PI - 3.0).toFloat()) < 0.05f)
    }
}
