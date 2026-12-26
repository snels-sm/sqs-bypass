package io.github.snelssm.sqsbypass

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileNamesTest {

    @Test
    fun stripsJsonSuffix() {
        assertEquals("VPS_ymq_x", ProfileNames.display("VPS_ymq_x.json"))
    }

    @Test
    fun stripsOnlyLastSuffix() {
        assertEquals("s3.json", ProfileNames.display("s3.json.json"))
    }

    @Test
    fun leavesNameWithoutSuffixIntact() {
        assertEquals("notes", ProfileNames.display("notes"))
    }
}
