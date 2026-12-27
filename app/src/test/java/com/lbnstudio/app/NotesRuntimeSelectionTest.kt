package com.lbnstudio.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class NotesRuntimeSelectionTest {
    @Test fun runtimeIdsAreStableAndUnknownValuesDefaultOnlyForLegacyPreference() {
        assertEquals(NotesRuntimeKind.LITERT_LM,NotesRuntimeKind.fromId("litertlm"))
        assertEquals(NotesRuntimeKind.LLAMA_CPP,NotesRuntimeKind.fromId("llama_cpp"))
        assertEquals(NotesRuntimeKind.LITERT_LM,NotesRuntimeKind.fromId(null))
        assertEquals(NotesRuntimeKind.LITERT_LM,NotesRuntimeKind.fromId("unknown"))
    }
    @Test fun frozenRuntimeIdentityRejectsUnknownValues() {
        assertEquals(NotesRuntimeKind.LLAMA_CPP,NotesRuntimeKind.fromFrozenId("llama_cpp"))
        assertThrows(IllegalStateException::class.java) { NotesRuntimeKind.fromFrozenId("unknown") }
        assertThrows(IllegalStateException::class.java) { NotesRuntimeKind.fromFrozenId(null) }
    }
    @Test fun frozenModelFingerprintMustMatchExactly() {
        validateFrozenRuntimeFingerprint("abc123","abc123")
        assertThrows(IllegalArgumentException::class.java) { validateFrozenRuntimeFingerprint("abc123","different") }
        assertThrows(IllegalArgumentException::class.java) { validateFrozenRuntimeFingerprint("","abc123") }
    }
}
