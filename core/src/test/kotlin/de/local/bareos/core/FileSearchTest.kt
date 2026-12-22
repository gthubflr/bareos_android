package de.local.bareos.core

import de.local.bareos.core.api.*
import kotlin.test.*

class FileSearchTest {
    @Test fun plainTextMeansContains() {
        val m = FileMatcher("report")
        assertTrue(m.matches("/home/a/Annual-Report.docx"))
        assertFalse(m.matches("/home/report/x.txt"))   // nur der Dateiname zaehlt
    }

    @Test fun wildcards() {
        assertTrue(FileMatcher("*.docx").matches("/a/b/x.DOCX"))
        assertFalse(FileMatcher("*.docx").matches("/a/b/x.docx.bak"))
        assertTrue(FileMatcher("f00?").matches("/srv/f001"))
        assertFalse(FileMatcher("f00?").matches("/srv/f0011"))
        assertTrue(FileMatcher("a.b").matches("/x/a.b"))
        assertFalse(FileMatcher("a.b").matches("/x/axb"))   // Punkt ist kein Platzhalter
    }

    @Test fun slashMatchesWholePath() {
        assertTrue(FileMatcher("/etc/*.conf").matches("/etc/foo.conf"))
        assertFalse(FileMatcher("/etc/*.conf").matches("/opt/etc/foo.conf2"))
        assertTrue(FileMatcher("*/etc/*").matches("/opt/etc/foo"))
    }

    @Test fun emptyMatchesAll() {
        assertTrue(FileMatcher("  ").isEmpty)
        assertTrue(FileMatcher("").matches("/x"))
    }

    @Test fun hitSplitsPath() {
        val h = FileHit("/etc/ssh/sshd_config", 7)
        assertEquals("sshd_config", h.name); assertEquals("/etc/ssh/", h.dir)
    }

    @Test fun parsesFileset() {
        val c = parseFileset("""
FileSet {
  Name = "SelfTest"
  Description = "ein Test"
  Include {
    Options {
      Signature = "XXH128"
      Wildcard = "*.tmp"
      Exclude = yes
    }
    File = "/usr/sbin"
    File = "/home/my dir"
    Plugin = "python:module=x"
  }
  Exclude {
    File = "/proc"
  }
}
""")
        assertEquals("ein Test", c.description)
        assertEquals(listOf("/usr/sbin", "/home/my dir", "python:module=x"), c.includedPaths.map { it.value })
        assertEquals(listOf("File", "File", "Plugin"), c.includedPaths.map { it.kind })
        assertEquals(listOf("/proc"), c.excludedPaths.map { it.value })
        assertEquals(listOf("Signature = \"XXH128\"", "Wildcard = \"*.tmp\"", "Exclude = yes"), c.includes[0].options[0].settings)
    }
}
