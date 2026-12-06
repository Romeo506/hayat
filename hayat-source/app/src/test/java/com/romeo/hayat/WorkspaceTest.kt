package com.romeo.hayat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkspaceTest {

    @Test
    fun acceptsSimpleNames() {
        assertEquals("notes.txt", Workspace.safeName("notes.txt"))
        assertEquals("notes.txt", Workspace.safeName("notes"))
        assertEquals("my-file_1.md", Workspace.safeName("my-file_1.md"))
    }

    @Test
    fun rejectsUnsafeNames() {
        assertNull(Workspace.safeName("../secret"))
        assertNull(Workspace.safeName("a/b.txt"))
        assertNull(Workspace.safeName("a b.txt"))
        assertNull(Workspace.safeName(".hidden"))
        assertNull(Workspace.safeName(""))
        assertNull(Workspace.safeName("x..y"))
    }
}
