package com.thenummus.app.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilePhotoTest {

    @Test
    fun `photo links ask for a sharper size`() {
        assertEquals("https://lh3.googleusercontent.com/a/abc=s192-c", ProfilePhoto.sized("https://lh3.googleusercontent.com/a/abc=s64"))
        assertEquals("https://lh3.googleusercontent.com/a/abc=s192-c", ProfilePhoto.sized("https://lh3.googleusercontent.com/a/abc=s96-c"))
        assertEquals("https://example.com/me.png", ProfilePhoto.sized("https://example.com/me.png"))
    }
}
